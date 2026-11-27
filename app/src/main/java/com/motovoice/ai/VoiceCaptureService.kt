package com.motovoice.ai

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.net.Uri
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.content.ActivityNotFoundException
import android.os.Bundle
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.IBinder
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class VoiceCaptureService : Service(), TextToSpeech.OnInitListener {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var recognizerReady = false
    private var wakeInitializationStarted = false
    private var commandModeActive = false
    private var wakeWordEngine: VoskWakeWordEngine? = null
    private var recognitionLanguage = "es-CO"
    private var triedStandardSpanishFallback = false
    private var started = false
    private var retries = 0
    private var pendingContactCommand: String? = null
    private var pendingContactMode: ContactMode? = null
    private var awaitingContactTargetMode: ContactMode? = null
    private var contactPermissionActionVisible = false
    private var callPermissionGranted = false
    private var callStateMonitorAvailable = false
    private var waitingForCallReturn = false
    private var explicitlyCancelingWhatsApp = false
    private var sawCallActiveState = false
    private var phoneCallStateMonitor: PhoneCallStateMonitor? = null
    private var pendingContactChoices: List<ResolvedContact> = emptyList()
    private var pendingContactIntent: String? = null
    private var pendingDialNumber: String? = null
    private var callContactAfterConfirmation: ResolvedContact? = null
    private val whatsAppManager = WhatsAppManager()
    private var pendingWhatsAppUri: String? = null
    private var intentClassifier: IntentClassifier? = null

    override fun onCreate() {
        super.onCreate()
        activeService = this
        createNotificationChannel()
        intentClassifier = runCatching { IntentClassifier(this) }.getOrNull()
        tts = TextToSpeech(this, this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> stopSession()
            ACTION_START -> startSession()
            ACTION_CONTACT_PERMISSION_RESULT -> onContactPermissionResult(
                intent.getBooleanExtra(EXTRA_PERMISSION_GRANTED, false),
                intent.getBooleanExtra(EXTRA_CALL_PERMISSION_GRANTED, false),
            )
            else -> stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    private fun startSession() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            VoiceSessionStatus.stopped("Permiso requerido · asistente detenido")
            stopSelf()
            return
        }

        val notification = buildNotification()
        callPermissionGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        try {
            val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else {
                0
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType)
            started = true
            VoiceSessionStatus.started()
            startPhoneCallStateMonitor()
            initializeRecognizer()
        } catch (_: SecurityException) {
            VoiceSessionStatus.stopped("Android no permitió iniciar el micrófono")
            stopSelf()
        } catch (_: RuntimeException) {
            VoiceSessionStatus.stopped("No se pudo iniciar el servicio de voz")
            stopSelf()
        }
    }

    private fun startPhoneCallStateMonitor() {
        phoneCallStateMonitor?.stop()
        val monitor = PhoneCallStateMonitor(this, ::onPhoneCallStateChanged)
        callStateMonitorAvailable = monitor.start()
        phoneCallStateMonitor = monitor.takeIf { callStateMonitorAvailable }
    }

    private fun onPhoneCallStateChanged(state: Int) {
        if (!started || !waitingForCallReturn) return
        if (state != android.telephony.TelephonyManager.CALL_STATE_IDLE) {
            sawCallActiveState = true
            VoiceSessionStatus.update(VoicePhase.AVAILABLE, "Llamada en curso · MotoVoice se reactivará al terminar")
        } else if (sawCallActiveState) {
            resumeAfterPhoneCall()
        }
    }

    private fun suspendVoiceForPhoneCall() {
        waitingForCallReturn = true
        sawCallActiveState = false
        commandModeActive = false
        wakeWordEngine?.stop()
        wakeWordEngine = null
        recognizer?.cancel()
        VoiceSessionStatus.update(VoicePhase.AVAILABLE, "Llamada en curso · MotoVoice se reactivará al terminar")
        updateNotification()
    }

    private fun resumeAfterPhoneCall() {
        if (!waitingForCallReturn) return
        waitingForCallReturn = false
        sawCallActiveState = false
        mainHandler.postDelayed({
            if (!started) return@postDelayed
            commandModeActive = false
            retries = 0
            VoiceSessionStatus.update(VoicePhase.LISTENING, "Llamada finalizada · esperando frase de activación")
            startWakeWordDetection()
        }, PHONE_CALL_RESUME_DELAY_MS)
    }

    private fun stopPhoneCallStateMonitor() {
        phoneCallStateMonitor?.stop()
        phoneCallStateMonitor = null
        callStateMonitorAvailable = false
        waitingForCallReturn = false
        sawCallActiveState = false
    }

    override fun onInit(result: Int) {
        if (result != TextToSpeech.SUCCESS) {
            failVoice("Voz hablada no disponible en este teléfono")
            return
        }
        val languageStatus = tts?.setLanguage(Locale("es", "CO")) ?: TextToSpeech.LANG_NOT_SUPPORTED
        if (languageStatus == TextToSpeech.LANG_MISSING_DATA || languageStatus == TextToSpeech.LANG_NOT_SUPPORTED) {
            failVoice("Falta instalar la voz en español del sistema")
            return
        }
        ttsReady = true
        readyIfPossible()
    }

    private fun initializeRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            failVoice("Reconocimiento de voz no disponible")
            return
        }
        try {
            // The on-device factory can exist while Spanish packs are missing; use the system
            // recognizer and let Android choose its available path. Offline is only a preference.
            recognizer = SpeechRecognizer.createSpeechRecognizer(this)
                .also { it.setRecognitionListener(recognitionListener) }
            recognizerReady = true
            readyIfPossible()
        } catch (_: RuntimeException) {
            failVoice("No se pudo iniciar el reconocimiento")
        }
    }

    private fun readyIfPossible() {
        if (!started) return
        if (recognizerReady && ttsReady && !wakeInitializationStarted) {
            wakeInitializationStarted = true
            startWakeWordDetection()
        } else if (recognizerReady && !ttsReady) {
            VoiceSessionStatus.update(VoicePhase.AVAILABLE, "Reconocimiento disponible · preparando voz")
        }
    }

    private fun startWakeWordDetection() {
        if (!started || waitingForCallReturn || wakeWordEngine != null) return
        serviceScope.launch {
            val settings = runCatching { SettingsRepository(this@VoiceCaptureService).settings.first() }.getOrNull()
            if (settings == null) {
                withContext(Dispatchers.Main) { failVoice("No pude leer las frases de activación") }
                return@launch
            }
            withContext(Dispatchers.Main) {
                if (!started || commandModeActive) return@withContext
                val engine = VoskWakeWordEngine(
                    context = this@VoiceCaptureService,
                    phrases = listOf(settings.wakePhraseOne, settings.wakePhraseTwo),
                    onWake = {
                        wakeWordEngine?.stop()
                        wakeWordEngine = null
                        commandModeActive = true
                        retries = 0
                        startListening()
                    },
                    onStatus = { message -> VoiceSessionStatus.update(VoicePhase.LISTENING, message) },
                    onDownloadProgress = { downloadedBytes, totalBytes ->
                        val downloadedMb = downloadedBytes / (1024f * 1024f)
                        val progress = totalBytes?.let { (downloadedBytes.toFloat() / it).coerceIn(0f, 1f) } ?: -1f
                        val message = if (totalBytes != null) {
                            val totalMb = totalBytes / (1024f * 1024f)
                            val percent = (progress * 100).toInt()
                            "Descargando paquete español · %.1f / %.1f MB · %d%%".format(Locale.ROOT, downloadedMb, totalMb, percent)
                        } else {
                            "Descargando paquete español · %.1f MB".format(Locale.ROOT, downloadedMb)
                        }
                        VoiceSessionStatus.update(VoicePhase.LISTENING, message, progress)
                    },
                    onError = { message -> failVoice("$message. Revisa la conexión y vuelve a iniciar") },
                )
                wakeWordEngine = engine
                engine.start()
            }
        }
    }

    private fun resumeAfterResponse() {
        if (!started) return
        val conversationPending = SecurityManager.isAwaitingConfirmation ||
            pendingContactChoices.isNotEmpty() || awaitingContactTargetMode != null ||
            pendingContactMode != null || contactPermissionActionVisible || pendingContactCommand != null ||
            whatsAppManager.draft.stage in setOf(
                WhatsAppDraftStage.AWAITING_MESSAGE,
                WhatsAppDraftStage.AWAITING_CONFIRMATION,
                WhatsAppDraftStage.AWAITING_REVISION,
                WhatsAppDraftStage.AWAITING_RECIPIENT,
                WhatsAppDraftStage.AWAITING_RECIPIENT_CONFIRMATION,
            )
        if (conversationPending) {
            commandModeActive = true
            startListening()
        } else {
            commandModeActive = false
            startWakeWordDetection()
        }
    }

    private val recognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            if (!started || waitingForCallReturn) return
            retries = 0
            VoiceSessionStatus.update(
                VoicePhase.LISTENING,
                when {
                    SecurityManager.isAwaitingConfirmation && whatsAppManager.draft.stage == WhatsAppDraftStage.AWAITING_CONFIRMATION ->
                        "Confirma el mensaje · di sí, cambiar o cancelar"
                    SecurityManager.isAwaitingConfirmation && whatsAppManager.draft.stage == WhatsAppDraftStage.AWAITING_RECIPIENT_CONFIRMATION ->
                        "Confirma el contacto · di sí o no"
                    SecurityManager.isAwaitingConfirmation -> "Confirma la llamada · di sí o cancelar"
                    whatsAppManager.draft.stage == WhatsAppDraftStage.AWAITING_MESSAGE -> "Dicta el mensaje de WhatsApp"
                    whatsAppManager.draft.stage == WhatsAppDraftStage.AWAITING_REVISION -> "Dicta el mensaje corregido"
                    else -> "Escuchando un comando"
                },
            )
        }
        override fun onBeginningOfSpeech() {
            if (started && !waitingForCallReturn) VoiceSessionStatus.update(VoicePhase.LISTENING, "Escuchando")
        }
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() {
            if (started && !waitingForCallReturn) VoiceSessionStatus.update(VoicePhase.PROCESSING, "Procesando voz")
        }
        override fun onError(error: Int) {
            if (!started || waitingForCallReturn) return
            if ((error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED || error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE) &&
                recognitionLanguage == "es-CO" && !triedStandardSpanishFallback
            ) {
                triedStandardSpanishFallback = true
                recognitionLanguage = "es-ES"
                speak("No encuentro el paquete de español colombiano. Probaré español estándar")
                return
            }
            if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                retries++
                if (retries <= MAX_RETRIES) mainHandler.postDelayed({ startListening() }, RETRY_DELAY_MS)
                else {
                    retries = 0
                    commandModeActive = false
                    VoiceSessionStatus.update(VoicePhase.LISTENING, "Sin comando · esperando frase de activación")
                    startWakeWordDetection()
                }
            } else {
                failVoice(recognitionErrorMessage(error))
            }
        }
        override fun onResults(results: Bundle?) {
            if (!started || waitingForCallReturn) return
            val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()
            if (spoken.isNullOrBlank()) {
                if (SecurityManager.isAwaitingConfirmation) SecurityManager.handleUtterance("", 0f)
                else speak("No entendí. Intenta de nuevo")
            } else if (isCancellation(spoken)) {
                val confirmationWasPending = SecurityManager.isAwaitingConfirmation
                val wasWhatsAppFlow = whatsAppManager.draft.stage != WhatsAppDraftStage.IDLE
                explicitlyCancelingWhatsApp = wasWhatsAppFlow
                SecurityManager.cancel()
                explicitlyCancelingWhatsApp = false
                whatsAppManager.cancel()
                pendingContactChoices = emptyList()
                pendingContactIntent = null
                pendingContactCommand = null
                pendingContactMode = null
                awaitingContactTargetMode = null
                contactPermissionActionVisible = false
                pendingDialNumber = null
                pendingWhatsAppUri = null
                updateNotification()
                if (wasWhatsAppFlow) speak("Mensaje cancelado")
                else if (!confirmationWasPending) speak("Acción cancelada")
            } else if (whatsAppManager.draft.stage == WhatsAppDraftStage.AWAITING_CONFIRMATION && isRecipientRevision(spoken)) {
                SecurityManager.dismiss()
                whatsAppManager.requestRecipientRevision()
                speak("¿A quién quieres enviar el mensaje?")
            } else if (whatsAppManager.draft.stage == WhatsAppDraftStage.AWAITING_CONFIRMATION && isRevisionRequest(spoken)) {
                SecurityManager.dismiss()
                whatsAppManager.requestRevision()
                speak("¿Qué mensaje quieres enviar en su lugar?")
            } else if (SecurityManager.isAwaitingConfirmation) {
                val wasWhatsAppConfirmation = whatsAppManager.draft.stage != WhatsAppDraftStage.IDLE
                val confidence = results.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)?.firstOrNull()
                when (SecurityManager.handleUtterance(spoken, confidence)) {
                    ConfirmationResult.CONFIRMED -> when {
                        callContactAfterConfirmation != null -> {
                            val contact = callContactAfterConfirmation!!
                            callContactAfterConfirmation = null
                            speak("Llamando a ${contact.displayName}") {
                                    suspendVoiceForPhoneCall()
                                    if (!CallManager.placeConfirmedCall(this@VoiceCaptureService, contact.phoneNumber)) {
                                        waitingForCallReturn = false
                                        updateNotification()
                                    pendingDialNumber = contact.phoneNumber
                                    updateNotification()
                                    speak("No pude iniciar la llamada. Toca Abrir marcador")
                                }
                            }
                        }
                        pendingWhatsAppUri != null -> Unit
                        wasWhatsAppConfirmation -> Unit
                        else -> speak("Confirmado. Abre el marcador desde la notificación y toca llamar")
                    }
                    ConfirmationResult.CANCELLED, ConfirmationResult.AMBIGUOUS -> Unit
                    else -> speak("No hay una acción pendiente")
                }
            } else if (pendingContactChoices.isNotEmpty()) {
                selectContact(spoken)
            } else if (whatsAppManager.draft.stage == WhatsAppDraftStage.AWAITING_MESSAGE ||
                whatsAppManager.draft.stage == WhatsAppDraftStage.AWAITING_REVISION) {
                whatsAppManager.acceptMessage(spoken)
                confirmWhatsAppDraft()
            } else if (whatsAppManager.draft.stage == WhatsAppDraftStage.AWAITING_RECIPIENT) {
                resolveWhatsAppRecipient(spoken)
            } else if (awaitingContactTargetMode != null) {
                val mode = awaitingContactTargetMode!!
                awaitingContactTargetMode = null
                startContactLookup(spoken, mode)
            } else {
                handleNewCommand(spoken)
            }
        }
        override fun onPartialResults(partialResults: Bundle?) = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun handleNewCommand(utterance: String) {
        // Explicit WhatsApp requests may include both the recipient and dictated message
        // in one sentence; route them to the deterministic parser before intent scoring.
        if (utterance.contains("whatsapp", ignoreCase = true)) {
            beginContactFlow(utterance, ContactMode.WHATSAPP)
            return
        }
        handleBasicMusicAlias(utterance)?.let { response ->
            speak(response)
            return
        }
        // Prefer the existing deterministic handler for commands it already recognizes;
        // a confident but mistaken RNN label must not override an exact basic music command.
        MusicManager.handle(this, utterance)?.let { response ->
            speak(response)
            return
        }
        val classifier = intentClassifier
        val prediction = classifier?.predict(utterance)
        if (classifier == null || prediction == null || prediction.confidence < classifier.confidenceThreshold) {
            // Keep legacy exact-phrase commands available if model loading or confidence fails.
            if (isContactCommand(utterance)) {
                beginContactFlow(utterance, if (isCallCommand(utterance)) ContactMode.CALL else ContactMode.WHATSAPP)
                return
            }
            speak(MusicManager.handle(this, utterance) ?: "No entendí el comando. Repite o di cancelar")
            return
        }

        when (prediction.label) {
            "CALL_CONTACT" -> beginContactFlow(utterance, ContactMode.CALL)
            "SEND_WHATSAPP" -> beginContactFlow(utterance, ContactMode.WHATSAPP)
            "PLAY_MUSIC", "PAUSE_MUSIC", "NEXT_SONG", "PREVIOUS_SONG", "VOLUME_UP", "VOLUME_DOWN" ->
                speak(MusicManager.handleIntent(this, prediction.label) ?: "No pude controlar el reproductor")
            "TIME" -> {
                val time = java.text.SimpleDateFormat("h:mm a", Locale("es", "CO")).format(java.util.Date())
                speak("Son las $time")
            }
            "BATTERY" -> {
                val battery = registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                val level = battery?.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val scale = battery?.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, -1) ?: -1
                if (level >= 0 && scale > 0) speak("La batería está al ${(level * 100) / scale} por ciento")
                else speak("No pude consultar la batería")
            }
            "NAVIGATION" -> speak("La navegación todavía no está disponible")
            "CANCEL" -> speak("No hay una acción pendiente para cancelar")
            "UNKNOWN" -> speak("Ese comando todavía no está disponible. Repite o di cancelar")
            else -> speak("No entendí el comando. Repite o di cancelar")
        }
    }

    /** Route short, unambiguous media verbs before ML so a wrong confident label cannot reverse them. */
    private fun handleBasicMusicAlias(utterance: String): String? {
        val tokens = normalizeContactName(utterance).split(' ').filter(String::isNotBlank).toSet()
        val media = tokens.any { it in setOf("musica", "cancion", "canciones", "pista", "pistas", "reproduccion", "reproductor", "audio") }
        if (!media) return null
        val intent = when {
            tokens.any { it in setOf("pausa", "pausar", "deten", "detener", "para", "parar", "suspende", "suspender", "interrumpe", "interrumpir") } -> "PAUSE_MUSIC"
            tokens.any { it in setOf("anterior", "previa", "previo", "atras", "retrocede", "retroceder") } -> "PREVIOUS_SONG"
            tokens.any { it in setOf("siguiente", "proxima", "proximo", "avanza", "avanzar", "salta", "saltar") } -> "NEXT_SONG"
            tokens.any { it in setOf("reproduce", "reproducir", "pon", "poner", "inicia", "iniciar", "arranca", "arrancar", "empieza", "empezar", "play") } -> "PLAY_MUSIC"
            else -> return null
        }
        return MusicManager.handleIntent(this, intent)
    }

    private fun beginContactFlow(utterance: String, mode: ContactMode) {
        if (mode == ContactMode.WHATSAPP) {
            whatsAppManager.cancel()
            pendingWhatsAppUri = null
            awaitingContactTargetMode = ContactMode.WHATSAPP
            speak("¿A quién quieres enviar el mensaje por WhatsApp? Di el nombre del contacto")
            return
        }
        val target = extractContactTarget(utterance, mode)
        if (target.isNullOrBlank() || target in setOf("un contacto", "alguien", "contacto")) {
            awaitingContactTargetMode = mode
            speak(if (mode == ContactMode.CALL) "¿A quién quieres llamar?" else "¿A quién quieres enviar el WhatsApp?")
            return
        }
        startContactLookup(target, mode)
    }

    private fun startContactLookup(target: String, mode: ContactMode) {
        val normalizedTarget = target.trim().trimEnd('.', ',', '!', '?')
        if (normalizedTarget.isBlank()) {
            awaitingContactTargetMode = mode
            speak(if (mode == ContactMode.CALL) "¿A quién quieres llamar?" else "¿A quién quieres enviar el WhatsApp?")
            return
        }
        val command = if (mode == ContactMode.CALL) "llama a $normalizedTarget" else "envía un WhatsApp a $normalizedTarget"
        pendingContactMode = mode
        val needsContactPermission = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED
        if (!needsContactPermission) {
            resolveContactCommand(command, mode)
        } else {
            pendingContactCommand = command
            pendingDialNumber = null
            pendingWhatsAppUri = null
            contactPermissionActionVisible = true
            updateNotification()
            speak("Falta permiso de contactos. Toca Permitir contactos en la notificación; después retomaré la solicitud")
        }
    }

    private fun extractContactTarget(utterance: String, mode: ContactMode): String? {
        val pattern = if (mode == ContactMode.CALL) {
            Regex("\\b(?:a|con)\\s+(.+)$", RegexOption.IGNORE_CASE)
        } else {
            Regex("\\b(?:a|para|con)\\s+(.+)$", RegexOption.IGNORE_CASE)
        }
        val target = pattern.find(utterance)?.groupValues?.getOrNull(1)
            // Natural requests often end with the channel (“a mamá por WhatsApp”).
            // That phrase is not part of the contact's name.
            ?.replace(Regex("\\s+(?:por|en)\\s+whatsapp$", RegexOption.IGNORE_CASE), "")
            ?.replace(Regex("\\s+(por favor|porfa)$", RegexOption.IGNORE_CASE), "")
            ?.trim()?.trimEnd('.', ',', '!', '?')
        return target?.takeIf { it.isNotBlank() }
    }

    private fun startListening() {
        if (waitingForCallReturn) return
        if (!commandModeActive) {
            startWakeWordDetection()
            return
        }
        if (!started || !recognizerReady || !ttsReady || recognizer == null) return
        try {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, recognitionLanguage)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, recognitionLanguage)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                // Let the system use its network recognizer when an offline language pack
                // is missing. The offline-only request made Spanish fail on many devices.
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false)
            }
            recognizer?.startListening(intent)
        } catch (_: ActivityNotFoundException) {
            failVoice("No hay un servicio de reconocimiento compatible")
        } catch (_: RuntimeException) {
            failVoice("No se pudo escuchar el comando")
        }
    }

    private fun speak(text: String, afterDone: (() -> Unit)? = null) {
        if (!started) return
        val engine = tts
        if (!ttsReady || engine == null) {
            VoiceSessionStatus.update(VoicePhase.AVAILABLE, "Motor disponible · respuestas habladas no listas")
            if (afterDone != null) afterDone() else resumeAfterResponse()
            return
        }
        VoiceSessionStatus.update(VoicePhase.SPEAKING, "Respondiendo")
        engine.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) {
                mainHandler.post {
                    if (started) {
                        if (afterDone != null) afterDone() else resumeAfterResponse()
                    }
                }
            }
            @Deprecated("Deprecated by Android")
            override fun onError(utteranceId: String?) {
                mainHandler.post {
                    if (started) {
                        if (afterDone != null) afterDone() else resumeAfterResponse()
                    }
                }
            }
        })
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, UTTERANCE_ID)
    }

    private fun recognitionErrorMessage(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Permiso de micrófono requerido"
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "No hay paquete de español disponible. Conéctate a Internet o instala el reconocimiento de voz en español en Android"
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Sin conexión al reconocimiento. Conéctate a Internet o instala el paquete español offline"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Motor de voz ocupado"
        else -> "Reconocimiento de voz detenido por Android"
    }

    private fun failVoice(message: String) {
        if (!started) {
            VoiceSessionStatus.stopped(message)
            return
        }
        started = false
        stopPhoneCallStateMonitor()
        wakeWordEngine?.stop()
        wakeWordEngine = null
        SecurityManager.dismiss()
        whatsAppManager.cancel()
        pendingContactCommand = null
        pendingContactMode = null
        awaitingContactTargetMode = null
        pendingContactChoices = emptyList()
        pendingContactIntent = null
        pendingDialNumber = null
        pendingWhatsAppUri = null
        VoiceSessionStatus.update(VoicePhase.ERROR, message)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildErrorNotification(message))
        stopSelf()
    }

    private fun stopSession() {
        started = false
        stopPhoneCallStateMonitor()
        mainHandler.removeCallbacksAndMessages(null)
        wakeWordEngine?.stop()
        wakeWordEngine = null
        recognizer?.cancel()
        recognizer?.destroy()
        recognizer = null
        tts?.stop()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        VoiceSessionStatus.stopped()
        stopSelf()
    }

    private fun buildErrorNotification(message: String) = NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(android.R.drawable.ic_dialog_alert)
        .setContentTitle("MotoVoice AI pausado")
        .setContentText(message)
        .setCategory(NotificationCompat.CATEGORY_ERROR)
        .setAutoCancel(true)
        .setOnlyAlertOnce(true)
        .setContentIntent(
            PendingIntent.getActivity(
                this,
                REQUEST_OPEN_APP,
                Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
        )
        .addAction(
            android.R.drawable.ic_menu_view,
            "Abrir MotoVoice",
            PendingIntent.getActivity(
                this,
                REQUEST_OPEN_APP,
                Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
        )
        .build()

    private fun buildNotification() = NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(android.R.drawable.ic_btn_speak_now)
        .setContentTitle("MotoVoice AI activo")
        .setContentText(when {
            waitingForCallReturn -> "Llamada en curso · volveré a escuchar al terminar"
            pendingWhatsAppUri != null -> "Borrador listo · toca para revisar en WhatsApp"
            pendingDialNumber != null -> "Llamada confirmada · abre el marcador para continuar"
            contactPermissionActionVisible -> "Toca Permitir contactos para continuar"
            else -> "Modo conducción activo · toca para detener"
        })
        .setCategory(NotificationCompat.CATEGORY_SERVICE)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setContentIntent(
            PendingIntent.getActivity(
                this,
                REQUEST_OPEN_APP,
                Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
        )
        .addAction(
            android.R.drawable.ic_media_pause,
            "Detener",
            PendingIntent.getService(
                this,
                REQUEST_STOP_SERVICE,
                Intent(this, VoiceCaptureService::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
        )
        .apply {
            if (contactPermissionActionVisible) {
                addAction(
                    android.R.drawable.ic_menu_info_details,
                    "Permitir contactos",
                    PendingIntent.getActivity(
                        this@VoiceCaptureService,
                        REQUEST_CONTACTS_PERMISSION,
                        Intent(this@VoiceCaptureService, MainActivity::class.java)
                            .setAction(MainActivity.ACTION_REQUEST_CONTACTS)
                            .putExtra(MainActivity.EXTRA_REQUEST_CALL_PERMISSION, false)
                            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    ),
                )
            }
            pendingDialNumber?.let { phone ->
                addAction(
                    android.R.drawable.ic_menu_call,
                    "Abrir marcador",
                    PendingIntent.getActivity(
                        this@VoiceCaptureService,
                        REQUEST_OPEN_DIALER,
                        CallManager.createDialerIntent(phone),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    ),
                )
            }
            pendingWhatsAppUri?.let { url ->
                addAction(
                    android.R.drawable.ic_menu_send,
                    "Continuar en WhatsApp",
                    PendingIntent.getActivity(
                        this@VoiceCaptureService,
                        REQUEST_OPEN_WHATSAPP,
                        Intent(Intent.ACTION_VIEW, Uri.parse(url)),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    ),
                )
            }
        }
        .build()

    private fun updateNotification() {
        if (started) getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification())
    }

    private fun isContactCommand(utterance: String): Boolean {
        val normalized = utterance.lowercase()
        return normalized.startsWith("llama ") || normalized.startsWith("llama a ") ||
            normalized.contains("whatsapp")
    }

    private fun isCallCommand(utterance: String): Boolean = utterance.trim().lowercase(Locale.ROOT).startsWith("llama")

    private fun isCancellation(utterance: String): Boolean = utterance.trim().lowercase(Locale.ROOT) in
        setOf("cancelar", "cancela", "cancélalo", "cancelalo", "detener", "olvídalo", "olvidalo")

    private fun isRevisionRequest(utterance: String): Boolean {
        val value = utterance.lowercase(Locale.ROOT)
        return value.contains("cambia") || value.contains("cambiar") || value.contains("modifica") || value.contains("corrige")
    }

    private fun isRecipientRevision(utterance: String): Boolean {
        val value = utterance.lowercase(Locale.ROOT)
        return (value.contains("cambia") || value.contains("cambiar") || value.contains("corrige") || value.contains("modifica")) &&
            (value.contains("destinatario") || value.contains("contacto"))
    }

    private fun confirmWhatsAppDraft() {
        val draft = whatsAppManager.draft
        val recipient = draft.recipient ?: return
        // Start the confirmation timer only after the entire dictated message has been read
        // back. Long messages can take more than the confirmation timeout to speak.
        speak("Enviarás a ${recipient.displayName}: ${draft.message}. ¿Confirmas? Di sí para confirmar, cambiar o cancelar") {
            SecurityManager.requestConfirmation(
                "WhatsApp para ${recipient.displayName}",
                onConfirmed = {
                    pendingWhatsAppUri = whatsAppManager.markReady()
                    if (pendingWhatsAppUri != null) {
                        updateNotification()
                        val url = pendingWhatsAppUri!!
                        val message = draft.message
                        speak("Confirmado") {
                            val launched = WhatsAppAccessibilityService.request(
                                this@VoiceCaptureService, url, recipient.displayName, message,
                            )
                            if (!launched) {
                                val prefs = getSharedPreferences("motovoice_permissions", MODE_PRIVATE)
                                if (!prefs.getBoolean("whatsapp_accessibility_intro_seen", false)) {
                                    prefs.edit().putBoolean("whatsapp_accessibility_intro_seen", true).apply()
                                    speak("Activa una vez el envío por voz en accesibilidad") {
                                        WhatsAppAccessibilityService.openSettings(this@VoiceCaptureService)
                                    }
                                }
                            }
                        }
                    }
                    else {
                        whatsAppManager.cancel()
                        speak("No pude preparar el borrador. Revisa que el contacto tenga número internacional con código de país")
                    }
                },
                onFinished = { outcome ->
                    if (outcome != ConfirmationResult.CONFIRMED) whatsAppManager.cancel()
                    if (outcome == ConfirmationResult.TIMED_OUT) speak("Tiempo agotado. No preparé el mensaje")
                    else if (outcome == ConfirmationResult.AMBIGUOUS) speak("No confirmé. No preparé el mensaje")
                    else if (outcome == ConfirmationResult.CANCELLED) speak("Mensaje cancelado")
                },
            )
            commandModeActive = true
            startListening()
        }
    }

    private fun confirmWhatsAppRecipient() {
        val recipient = whatsAppManager.draft.recipient ?: return
        SecurityManager.requestConfirmation(
            "Destinatario WhatsApp ${recipient.displayName}",
            onConfirmed = {
                whatsAppManager.confirmRecipient()
                speak("Perfecto. ¿Qué mensaje quieres enviarle a ${recipient.displayName}?")
            },
            onFinished = { outcome ->
                when (outcome) {
                    ConfirmationResult.CANCELLED -> {
                        whatsAppManager.cancel()
                        if (!explicitlyCancelingWhatsApp) {
                            awaitingContactTargetMode = ContactMode.WHATSAPP
                            speak("No confirmé ese destinatario. Di el nombre correcto del contacto")
                        }
                    }
                    ConfirmationResult.AMBIGUOUS -> confirmWhatsAppRecipient()
                    ConfirmationResult.TIMED_OUT -> {
                        whatsAppManager.cancel()
                        speak("No confirmé el contacto. Inicia de nuevo para enviar el mensaje")
                    }
                    else -> Unit
                }
            },
        )
        speak("Encontré a ${recipient.displayName}. ¿Es el contacto correcto? Di sí para continuar o no para elegir otro")
    }

    private fun onContactPermissionResult(granted: Boolean, callPermission: Boolean) {
        contactPermissionActionVisible = false
        callPermissionGranted = callPermission || ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        updateNotification()
        val command = pendingContactCommand
        val mode = pendingContactMode
        pendingContactCommand = null
        if (!granted || command == null) {
            pendingContactChoices = emptyList()
            pendingContactIntent = null
            pendingContactMode = null
            speak("Sin permiso no puedo consultar contactos")
            return
        }
        if (command.startsWith(WHATSAPP_RECIPIENT_PERMISSION_PREFIX)) {
            pendingContactMode = null
            resolveWhatsAppRecipient(command.removePrefix(WHATSAPP_RECIPIENT_PERMISSION_PREFIX))
        } else {
            resolveContactCommand(command, mode ?: if (isCallCommand(command)) ContactMode.CALL else ContactMode.WHATSAPP)
        }
    }

    private fun resolveContactCommand(command: String, mode: ContactMode) {
        pendingContactMode = mode
        val target = extractContactTarget(command, mode).orEmpty()
        if (target.isBlank()) {
            awaitingContactTargetMode = mode
            speak(if (mode == ContactMode.CALL) "¿A quién quieres llamar?" else "¿A quién quieres enviar el WhatsApp?")
            return
        }
        serviceScope.launch {
            val aliases = runCatching { SettingsRepository(this@VoiceCaptureService).settings.first().aliases }.getOrDefault(emptyList())
            val result = withContext(Dispatchers.Main) { ContactsManager.resolve(this@VoiceCaptureService, target, aliases) }
            when (result) {
                is ContactLookupResult.Unique -> {
                    pendingContactMode = null
                    handleResolvedContact(result.contact, mode)
                }
                is ContactLookupResult.Multiple -> {
                    pendingContactChoices = result.contacts
                    pendingContactIntent = command
                    val options = result.contacts.take(3).joinToString(separator = "; ") { contact ->
                        "${contact.displayName}, termina en ${contact.phoneNumber.filter(Char::isDigit).takeLast(4)}"
                    }
                    speak("Hay varios contactos: $options. Di el nombre y los últimos cuatro números")
                }
                ContactLookupResult.NotFound -> {
                    pendingContactMode = null
                    pendingContactChoices = emptyList()
                    pendingContactIntent = null
                    if (mode == ContactMode.WHATSAPP) {
                        awaitingContactTargetMode = ContactMode.WHATSAPP
                        speak("No encontré ese contacto. Di otra vez el nombre, tal como aparece en Contactos, o di cancelar")
                    } else speak("No encontré ese contacto o cambió su número. Revisa el apodo y vuelve a seleccionar la persona")
                }
                ContactLookupResult.PermissionRequired -> {
                    pendingContactMode = null
                    pendingContactCommand = command
                    contactPermissionActionVisible = true
                    updateNotification()
                    speak("Falta permiso de contactos. Toca Permitir contactos en la notificación y vuelve a intentarlo")
                }
            }
        }
    }

    private fun selectContact(utterance: String) {
        val normalized = utterance.trim().lowercase(Locale.ROOT)
        val digits = utterance.filter(Char::isDigit)
        val matches = if (digits.length >= 4) {
            pendingContactChoices.filter { it.phoneNumber.filter(Char::isDigit).endsWith(digits.takeLast(4)) }
        } else {
            pendingContactChoices.filter { normalizeContactName(it.displayName) == normalizeContactName(normalized) }
        }
        when (matches.size) {
            1 -> {
                pendingContactChoices = emptyList()
                val command = pendingContactIntent
                pendingContactIntent = null
                val mode = pendingContactMode
                pendingContactMode = null
                if (command == WHATSAPP_RECIPIENT_REVISION) {
                    whatsAppManager.replaceRecipient(matches.first())
                    confirmWhatsAppDraft()
                } else if (command != null) handleResolvedContact(matches.first(), mode ?: if (isCallCommand(command)) ContactMode.CALL else ContactMode.WHATSAPP)
                else speak("Seleccionaste a ${matches.first().displayName}")
            }
            else -> speak("No pude distinguir el contacto. Di el nombre y los últimos cuatro números")
        }
    }

    private fun resolveWhatsAppRecipient(spokenName: String) {
        val target = spokenName.trim()
        if (target.isBlank()) {
            speak("Dime el nombre del contacto")
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            pendingContactCommand = WHATSAPP_RECIPIENT_PERMISSION_PREFIX + target
            contactPermissionActionVisible = true
            updateNotification()
            speak("Para cambiar el destinatario, toca Permitir contactos en la notificación")
            return
        }
        serviceScope.launch {
            val aliases = runCatching { SettingsRepository(this@VoiceCaptureService).settings.first().aliases }.getOrDefault(emptyList())
            val result = withContext(Dispatchers.Main) { ContactsManager.resolve(this@VoiceCaptureService, target, aliases) }
            when (result) {
                is ContactLookupResult.Unique -> {
                    whatsAppManager.replaceRecipient(result.contact)
                    confirmWhatsAppDraft()
                }
                is ContactLookupResult.Multiple -> {
                    pendingContactChoices = result.contacts
                    pendingContactIntent = WHATSAPP_RECIPIENT_REVISION
                    val options = result.contacts.take(3).joinToString(separator = "; ") { contact ->
                        "${contact.displayName}, termina en ${contact.phoneNumber.filter(Char::isDigit).takeLast(4)}"
                    }
                    speak("Hay varios contactos: $options. Di el nombre y los últimos cuatro números")
                }
                ContactLookupResult.NotFound -> speak("No encontré ese contacto. Intenta otro nombre o di cancelar")
                ContactLookupResult.PermissionRequired -> speak("Falta permiso de contactos. Di cancelar y vuelve a intentarlo")
            }
        }
    }

    private fun handleResolvedContact(contact: ResolvedContact, mode: ContactMode) {
        if (mode == ContactMode.WHATSAPP) {
            val internationalNumber = WhatsAppManager.toInternationalNumber(this, contact.phoneNumber)
            if (internationalNumber == null) {
                speak("No pude identificar el país del número de ${contact.displayName}. Revisa el país de tu teléfono o el número en Contactos")
            } else {
                pendingDialNumber = null
                whatsAppManager.begin(contact.copy(phoneNumber = internationalNumber))
                confirmWhatsAppRecipient()
            }
        } else {
            pendingWhatsAppUri = null
            pendingDialNumber = null
            VoiceSessionStatus.update(VoicePhase.AVAILABLE, "Contacto: ${contact.displayName} · esperando confirmación")
            SecurityManager.requestConfirmation(
                "Llamada a ${contact.displayName}",
                onConfirmed = {
                    // Refresh the runtime permission at confirmation time because the user may
                    // have granted it in Android Settings while the voice service stayed alive.
                    callPermissionGranted = ContextCompat.checkSelfPermission(
                        this@VoiceCaptureService,
                        Manifest.permission.CALL_PHONE,
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!callPermissionGranted) {
                        pendingDialNumber = null
                        updateNotification()
                        speak("Android no permite llamar: activa el permiso Teléfono en Ajustes y vuelve a decir la llamada")
                    } else if (callStateMonitorAvailable) {
                        callContactAfterConfirmation = contact
                    } else {
                        pendingDialNumber = contact.phoneNumber
                        updateNotification()
                    }
                },
                onFinished = { outcome ->
                    if (outcome == ConfirmationResult.TIMED_OUT) speak("Tiempo agotado. No hice la llamada")
                    else if (outcome == ConfirmationResult.CANCELLED) speak("Llamada cancelada")
                    else if (outcome == ConfirmationResult.AMBIGUOUS) speak("No confirmé. No hice la llamada")
                },
            )
            speak("Encontré a ${contact.displayName}. ¿Confirmas la llamada? Di sí para confirmar o cancelar")
        }
    }

    private fun normalizeContactName(value: String): String = java.text.Normalizer
        .normalize(value.lowercase(Locale.ROOT), java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .replace(Regex("\\s+"), " ")

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Sesión de conducción",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Muestra y permite detener la sesión activa de MotoVoice AI"
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        val wasRunning = started
        started = false
        stopPhoneCallStateMonitor()
        mainHandler.removeCallbacksAndMessages(null)
        recognizer?.cancel()
        wakeWordEngine?.stop()
        wakeWordEngine = null
        recognizer?.destroy()
        recognizer = null
        tts?.stop()
        tts?.shutdown()
        tts = null
        intentClassifier?.close()
        intentClassifier = null
        if (activeService === this) activeService = null
        serviceScope.cancel()
        if (wasRunning) VoiceSessionStatus.stopped()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        @Volatile private var activeService: VoiceCaptureService? = null

        fun onWhatsAppAutoSendResult(sent: Boolean, requiresUnlock: Boolean = false) {
            activeService?.let { service ->
                service.mainHandler.post {
                    if (sent) {
                        service.pendingWhatsAppUri = null
                        service.whatsAppManager.cancel()
                        service.updateNotification()
                        service.speak("Mensaje enviado por WhatsApp")
                    } else {
                        service.updateNotification()
                        if (requiresUnlock) {
                            service.speak("Android bloqueó WhatsApp. Configura Extender desbloqueo con tu intercomunicador antes de conducir")
                        } else {
                            service.speak("No pude confirmar el envío. Revisa WhatsApp antes de repetir el mensaje")
                        }
                    }
                }
            }
        }

        const val ACTION_START = "com.motovoice.ai.action.START_VOICE"
        const val ACTION_STOP = "com.motovoice.ai.action.STOP_VOICE"
        private const val CHANNEL_ID = "driving_voice_session"
        private const val NOTIFICATION_ID = 1001
        private const val REQUEST_OPEN_APP = 1002
        private const val REQUEST_STOP_SERVICE = 1003
        private const val REQUEST_CONTACTS_PERMISSION = 1004
        private const val REQUEST_OPEN_DIALER = 1005
        private const val REQUEST_OPEN_WHATSAPP = 1006
        private const val UTTERANCE_ID = "motovoice-response"
        private const val MAX_RETRIES = 3
        private const val RETRY_DELAY_MS = 800L
        private const val PHONE_CALL_RESUME_DELAY_MS = 1_200L
        const val ACTION_CONTACT_PERMISSION_RESULT = "com.motovoice.ai.action.CONTACT_PERMISSION_RESULT"
        const val EXTRA_PERMISSION_GRANTED = "permission_granted"
        const val EXTRA_CALL_PERMISSION_GRANTED = "call_permission_granted"
        private const val WHATSAPP_RECIPIENT_REVISION = "__whatsapp_recipient_revision__"
        private const val WHATSAPP_RECIPIENT_PERMISSION_PREFIX = "__whatsapp_recipient_permission__:"
    }
}

private enum class ContactMode { CALL, WHATSAPP }
