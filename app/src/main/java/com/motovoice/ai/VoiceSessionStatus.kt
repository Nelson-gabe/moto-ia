package com.motovoice.ai

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class VoiceSessionUiState(
    val isActive: Boolean = false,
    val message: String = "Asistente detenido",
    val phase: VoicePhase = VoicePhase.STOPPED,
    val downloadProgress: Float? = null,
)

enum class VoicePhase { STOPPED, AVAILABLE, LISTENING, PROCESSING, SPEAKING, ERROR }

object VoiceSessionStatus {
    private val mutableState = MutableStateFlow(VoiceSessionUiState())
    val state: StateFlow<VoiceSessionUiState> = mutableState.asStateFlow()

    fun started() {
        update(VoicePhase.AVAILABLE, "Motor de voz disponible")
    }

    fun update(phase: VoicePhase, message: String, downloadProgress: Float? = null) {
        mutableState.value = VoiceSessionUiState(
            isActive = phase != VoicePhase.STOPPED && phase != VoicePhase.ERROR,
            message = message,
            phase = phase,
            downloadProgress = downloadProgress,
        )
    }

    fun stopped(message: String = "Asistente detenido") {
        mutableState.value = VoiceSessionUiState(isActive = false, message = message, phase = VoicePhase.STOPPED)
    }
}
