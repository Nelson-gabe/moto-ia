package com.motovoice.ai

import android.os.Handler
import android.os.Looper

/** Holds a single sensitive action until an explicit, timely verbal confirmation arrives. */
object SecurityManager {
    private val handler = Handler(Looper.getMainLooper())
    private var pendingDescription: String? = null
    private var onConfirmed: (() -> Unit)? = null
    private var onFinished: ((ConfirmationResult) -> Unit)? = null
    private var timeout: Runnable? = null

    val isAwaitingConfirmation: Boolean get() = pendingDescription != null

    fun requestConfirmation(
        description: String,
        onConfirmed: () -> Unit,
        onFinished: (ConfirmationResult) -> Unit = {},
    ) {
        clear()
        pendingDescription = description
        this.onConfirmed = onConfirmed
        this.onFinished = onFinished
        timeout = Runnable {
            if (pendingDescription != null) {
                val callback = this.onFinished
                clear()
                callback?.invoke(ConfirmationResult.TIMED_OUT)
            }
        }.also { handler.postDelayed(it, CONFIRMATION_TIMEOUT_MS) }
    }

    fun handleUtterance(text: String, confidence: Float?): ConfirmationResult {
        if (!isAwaitingConfirmation) return ConfirmationResult.NO_PENDING_ACTION
        if (confidence != null && confidence < MIN_CONFIRMATION_CONFIDENCE) {
            finish(ConfirmationResult.AMBIGUOUS)
            return ConfirmationResult.AMBIGUOUS
        }
        val normalized = text.trim().lowercase()
            .replace(Regex("[¿?¡!,.;:]"), "")
            .replace(Regex("\\s+"), " ")
        return when (normalized) {
            "sí", "si", "sí enviar", "si enviar", "confirmo", "confirmar", "adelante", "hazlo" -> {
                val action = onConfirmed
                clear()
                action?.invoke()
                ConfirmationResult.CONFIRMED
            }
            "no", "no enviar", "cancelar", "cancela", "olvídalo", "olvidalo", "detener" -> {
                finish(ConfirmationResult.CANCELLED)
                ConfirmationResult.CANCELLED
            }
            else -> {
                finish(ConfirmationResult.AMBIGUOUS)
                ConfirmationResult.AMBIGUOUS
            }
        }
    }

    fun cancel() {
        if (isAwaitingConfirmation) finish(ConfirmationResult.CANCELLED)
    }

    fun dismiss() {
        clear()
    }

    private fun finish(result: ConfirmationResult) {
        val callback = onFinished
        clear()
        callback?.invoke(result)
    }

    private fun clear() {
        timeout?.let(handler::removeCallbacks)
        timeout = null
        pendingDescription = null
        onConfirmed = null
        onFinished = null
    }

    private const val MIN_CONFIRMATION_CONFIDENCE = 0.65f
    private const val CONFIRMATION_TIMEOUT_MS = 15_000L
}

enum class ConfirmationResult { CONFIRMED, CANCELLED, TIMED_OUT, AMBIGUOUS, NO_PENDING_ACTION }
