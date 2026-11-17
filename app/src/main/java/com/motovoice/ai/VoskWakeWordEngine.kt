package com.motovoice.ai

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors
import java.util.zip.ZipInputStream

/** Local, grammar-limited wake phrase listener. It uses AudioRecord directly and does not
 * invoke Android SpeechRecognizer while waiting, avoiding its repeated audio-focus requests. */
internal class VoskWakeWordEngine(
    context: Context,
    private val phrases: List<String>,
    private val onWake: () -> Unit,
    private val onStatus: (String) -> Unit,
    private val onError: (String) -> Unit,
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    @Volatile private var stopped = false
    @Volatile private var model: Model? = null
    @Volatile private var recognizer: Recognizer? = null
    @Volatile private var speechService: SpeechService? = null
    @Volatile private var wakeListener: RecognitionListener? = null

    fun start() {
        onStatus("Preparando activación local…")
        io.execute {
            try {
                val modelPath = ensureModel()
                if (stopped) return@execute
                val loadedModel = Model(modelPath.absolutePath)
                model = loadedModel
                val grammarPhrases = phrases
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .flatMap { phrase -> listOf(phrase.lowercase(Locale.ROOT), normalize(phrase)) }
                    .distinct()
                val grammar = JSONArray(grammarPhrases + "[unk]").toString()
                val wakeRecognizer = Recognizer(loadedModel, SAMPLE_RATE, grammar)
                recognizer = wakeRecognizer
                val listener = object : RecognitionListener {
                    override fun onPartialResult(hypothesis: String?) {
                        val partial = readHypothesis(hypothesis, "partial")
                        if (partial.isNotBlank() && !stopped) mainHandler.post {
                            if (!stopped) onStatus("Escucha local activa · detectando ‘$partial’")
                        }
                    }
                    override fun onResult(hypothesis: String?) = detect(hypothesis)
                    override fun onFinalResult(hypothesis: String?) = detect(hypothesis)
                    override fun onError(exception: Exception?) {
                        if (!stopped) mainHandler.post { onError("Error del detector local: ${exception?.message ?: "desconocido"}") }
                    }
                    override fun onTimeout() {
                        if (!stopped) mainHandler.post { startMicrophone(wakeRecognizer) }
                    }
                    private fun detect(json: String?) {
                        if (stopped || json.isNullOrBlank()) return
                        val hypothesis = readHypothesis(json, "text")
                        val normalized = normalize(hypothesis)
                        if (phrases.any { phrase ->
                                val target = normalize(phrase)
                                target.isNotBlank() && (normalized == target || normalized.contains(target))
                            }
                        ) {
                            mainHandler.post {
                                if (!stopped) {
                                    stopMicrophone()
                                    onWake()
                                }
                            }
                        }
                    }
                }
                wakeListener = listener
                mainHandler.post {
                    if (!stopped) {
                        onStatus("Esperando: ${phrases.joinToString(" / ")}")
                        startMicrophone(wakeRecognizer, listener)
                    }
                }
            } catch (failure: Exception) {
                if (!stopped) mainHandler.post {
                    onError("No pude preparar la activación local: ${failure.message ?: "error desconocido"}")
                }
            }
        }
    }

    private fun startMicrophone(target: Recognizer, listener: RecognitionListener? = wakeListener) {
        if (stopped) return
        try {
            if (speechService == null) speechService = SpeechService(target, SAMPLE_RATE)
            speechService?.startListening(listener ?: return)
        } catch (failure: Exception) {
            onError("No pude abrir el micrófono local: ${failure.message ?: "error desconocido"}")
        }
    }

    private fun ensureModel(): File {
        val modelDirectory = File(appContext.filesDir, MODEL_DIRECTORY)
        if (File(modelDirectory, "conf/model.conf").exists()) return modelDirectory

        val zipFile = File(appContext.cacheDir, "$MODEL_DIRECTORY.zip.part")
        val temporaryDirectory = File(appContext.filesDir, "$MODEL_DIRECTORY.tmp")
        zipFile.delete()
        deleteRecursively(temporaryDirectory)
        onStatus("Descargando modelo español local (39 MB)…")
        val connection = URL(MODEL_URL).openConnection().apply {
            connectTimeout = 15_000
            readTimeout = 60_000
        }
        connection.getInputStream().use { input ->
            FileOutputStream(zipFile).use { output -> input.copyTo(output) }
        }
        temporaryDirectory.mkdirs()
        ZipInputStream(BufferedInputStream(zipFile.inputStream())).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val destination = File(temporaryDirectory, entry.name).canonicalFile
                require(destination.toPath().startsWith(temporaryDirectory.canonicalFile.toPath())) {
                    "El archivo del modelo contiene una ruta no válida"
                }
                if (entry.isDirectory) destination.mkdirs()
                else {
                    destination.parentFile?.mkdirs()
                    FileOutputStream(destination).use { output -> zip.copyTo(output) }
                }
                zip.closeEntry()
            }
        }
        zipFile.delete()
        val extractedRoot = File(temporaryDirectory, MODEL_DIRECTORY)
        require(File(extractedRoot, "conf/model.conf").exists()) { "El modelo descargado está incompleto" }
        deleteRecursively(modelDirectory)
        check(extractedRoot.renameTo(modelDirectory)) { "No pude instalar el modelo local" }
        deleteRecursively(temporaryDirectory)
        return modelDirectory
    }

    private fun stopMicrophone() {
        speechService?.stop()
        speechService?.shutdown()
        speechService = null
    }

    fun stop() {
        stopped = true
        mainHandler.removeCallbacksAndMessages(null)
        stopMicrophone()
        runCatching { recognizer?.close() }
        recognizer = null
        runCatching { model?.close() }
        model = null
        io.shutdownNow()
    }

    private fun normalize(value: String): String = java.text.Normalizer
        .normalize(value.lowercase(Locale.ROOT), java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .replace(Regex("[^a-z0-9 ]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    private fun readHypothesis(json: String?, preferredKey: String): String {
        if (json.isNullOrBlank()) return ""
        return runCatching {
            val value = JSONObject(json)
            value.optString(preferredKey).ifBlank {
                value.optString(if (preferredKey == "partial") "text" else "partial")
            }
        }.getOrDefault("")
    }

    private fun deleteRecursively(file: File) {
        if (file.isDirectory) file.listFiles()?.forEach(::deleteRecursively)
        file.delete()
    }

    companion object {
        private const val MODEL_DIRECTORY = "vosk-model-small-es-0.42"
        private const val MODEL_URL = "https://alphacephei.com/vosk/models/vosk-model-small-es-0.42.zip"
        private const val SAMPLE_RATE = 16_000.0f
    }
}
