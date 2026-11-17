package com.motovoice.ai

import android.content.Context
import android.media.AudioManager
import android.media.session.PlaybackState
import android.media.session.MediaSessionManager
import android.view.KeyEvent
import android.os.SystemClock

object MusicManager {
    /** Executes a classified media intent while retaining the existing system capability checks. */
    fun handleIntent(context: Context, intent: String): String? {
        val audio = context.getSystemService(AudioManager::class.java) ?: return null
        return when (intent) {
            "PLAY_MUSIC" -> {
                sendMediaKey(audio, KeyEvent.KEYCODE_MEDIA_PLAY)
                "Envié la orden de reproducir al reproductor"
            }
            "PAUSE_MUSIC" -> sendIfPlaying(context, audio, KeyEvent.KEYCODE_MEDIA_PAUSE, "No detecto música activa para pausar")
            "NEXT_SONG" -> sendIfPlaying(context, audio, KeyEvent.KEYCODE_MEDIA_NEXT, "No detecto un reproductor activo")
            "PREVIOUS_SONG" -> sendIfPlaying(context, audio, KeyEvent.KEYCODE_MEDIA_PREVIOUS, "No detecto un reproductor activo")
            "VOLUME_UP" -> {
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0)
                "Subí el volumen"
            }
            "VOLUME_DOWN" -> {
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, 0)
                "Bajé el volumen"
            }
            else -> null
        }
    }

    /** Returns a short spoken response when the utterance is a supported music command. */
    fun handle(context: Context, utterance: String): String? {
        val command = utterance.lowercase().trim()
            .replace(Regex("[¿?¡!,.;:]"), "")
            .replace(Regex("\\s+"), " ")
        val audio = context.getSystemService(AudioManager::class.java) ?: return null
        return when {
            command in setOf("reproduce música", "pon música", "pon musica", "reproduce musica", "reanuda música", "reanuda musica") -> {
                sendMediaKey(audio, KeyEvent.KEYCODE_MEDIA_PLAY)
                "Envié la orden de reproducir al reproductor"
            }
            command in setOf("pausa la música", "pausa música", "pausa la musica", "pausa musica", "detén la música", "deten la musica") ->
                sendIfPlaying(context, audio, KeyEvent.KEYCODE_MEDIA_PAUSE, "No detecto música activa para pausar")
            command in setOf("siguiente canción", "siguiente cancion", "salta canción", "salta cancion") ->
                sendIfPlaying(context, audio, KeyEvent.KEYCODE_MEDIA_NEXT, "No detecto un reproductor activo")
            command in setOf("canción anterior", "cancion anterior", "anterior canción", "anterior cancion") ->
                sendIfPlaying(context, audio, KeyEvent.KEYCODE_MEDIA_PREVIOUS, "No detecto un reproductor activo")
            command in setOf("sube el volumen", "sube volumen", "más volumen", "mas volumen") -> {
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0)
                "Subí el volumen"
            }
            command in setOf("baja el volumen", "baja volumen", "menos volumen") -> {
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, 0)
                "Bajé el volumen"
            }
            command.contains("playlist") || command.contains("música relajante") || command.contains("musica relajante") ->
                "No puedo elegir playlists todavía. Pide reproducir música"
            else -> null
        }
    }

    private fun sendIfPlaying(context: Context, audio: AudioManager, keyCode: Int, noSession: String): String {
        val playbackActive = runCatching {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                audio.activePlaybackConfigurations.any { it.audioAttributes.usage == android.media.AudioAttributes.USAGE_MEDIA }
            } else audio.isMusicActive
        }.getOrDefault(false)
        if (!playbackActive) return noSession
        sendMediaKey(audio, keyCode)
        return "Envié la orden al reproductor"
    }

    private fun sendMediaKey(audio: AudioManager, keyCode: Int) {
        val downTime = SystemClock.uptimeMillis()
        audio.dispatchMediaKeyEvent(KeyEvent(downTime, downTime, KeyEvent.ACTION_DOWN, keyCode, 0))
        audio.dispatchMediaKeyEvent(KeyEvent(SystemClock.uptimeMillis(), downTime, KeyEvent.ACTION_UP, keyCode, 0))
    }
}
