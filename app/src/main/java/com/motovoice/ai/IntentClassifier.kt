package com.motovoice.ai

import android.content.Context
import org.json.JSONObject
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.Normalizer
import java.util.Locale

data class IntentPrediction(val label: String, val confidence: Float)

/** Runs the trained text intent model locally on the recognized utterance. */
class IntentClassifier(context: Context) : AutoCloseable {
    private val labels: List<String>
    private val tokenIds: Map<String, Int>
    private val sequenceLength: Int
    val confidenceThreshold: Float
    private val interpreter: Interpreter

    init {
        val metadata = context.assets.open(METADATA_ASSET).bufferedReader(Charsets.UTF_8).use { it.readText() }
            .let(::JSONObject)
        labels = metadata.getJSONArray("labels").let { array ->
            List(array.length()) { index -> array.getString(index) }
        }
        tokenIds = metadata.getJSONArray("vocabulary").let { array ->
            buildMap {
                for (index in 0 until array.length()) put(array.getString(index), index)
            }
        }
        sequenceLength = metadata.getInt("max_sequence_length")
        confidenceThreshold = metadata.optDouble("confidence_threshold", 0.70).toFloat()

        val modelBytes = context.assets.open(MODEL_ASSET).use { it.readBytes() }
        val modelBuffer = ByteBuffer.allocateDirect(modelBytes.size).order(ByteOrder.nativeOrder())
        modelBuffer.put(modelBytes)
        modelBuffer.rewind()
        interpreter = Interpreter(modelBuffer)
    }

    @Synchronized
    fun predict(utterance: String): IntentPrediction? = runCatching {
        val normalized = normalize(utterance)
        if (normalized.isBlank()) return null
        val tokens = normalized.split(' ').take(sequenceLength)
        val input = Array(1) { IntArray(sequenceLength) }
        tokens.forEachIndexed { index, token -> input[0][index] = tokenIds[token] ?: UNKNOWN_TOKEN_ID }
        val output = Array(1) { FloatArray(labels.size) }
        interpreter.run(input, output)
        val bestIndex = output[0].indices.maxByOrNull { output[0][it] } ?: return null
        IntentPrediction(labels[bestIndex], output[0][bestIndex])
    }.getOrNull()

    @Synchronized
    override fun close() = interpreter.close()

    private fun normalize(value: String): String {
        val withoutMarks = Normalizer.normalize(value.lowercase(Locale.ROOT).trim(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
        return withoutMarks.replace(Regex("[^\\p{L}\\p{N}_\\s]"), " ")
            .replace(Regex("\\s+"), " ").trim()
    }

    companion object {
        private const val MODEL_ASSET = "motovoice_intent_lstm.tflite"
        private const val METADATA_ASSET = "intent_metadata.json"
        private const val UNKNOWN_TOKEN_ID = 1
    }
}
