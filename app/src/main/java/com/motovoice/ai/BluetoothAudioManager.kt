package com.motovoice.ai

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AudioRouteState(
    val input: String = "Micrófono del teléfono",
    val output: String = "Altavoz del teléfono",
    val bluetoothConnected: Boolean = false,
    val bluetoothHasInput: Boolean = false,
)

object BluetoothAudioManager {
    private val mutableState = MutableStateFlow(AudioRouteState())
    val state = mutableState.asStateFlow()
    private var audioManager: AudioManager? = null
    private var callback: AudioDeviceCallback? = null

    fun start(context: Context) {
        if (callback != null) return
        val manager = context.applicationContext.getSystemService(AudioManager::class.java) ?: return
        audioManager = manager
        callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = refresh()
            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = refresh()
        }.also { manager.registerAudioDeviceCallback(it, Handler(Looper.getMainLooper())) }
        refresh()
    }

    fun stop() {
        callback?.let { audioManager?.unregisterAudioDeviceCallback(it) }
        callback = null
        audioManager = null
    }

    private fun refresh() {
        val manager = audioManager ?: return
        val inputs = runCatching { manager.getDevices(AudioManager.GET_DEVICES_INPUTS).toList() }.getOrDefault(emptyList())
        val outputs = runCatching { manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList() }.getOrDefault(emptyList())
        val bluetoothInputs = inputs.filter { it.type.isBluetoothAudio() }
        val bluetoothOutputs = outputs.filter { it.type.isBluetoothAudio() }
        mutableState.value = AudioRouteState(
            input = bluetoothInputs.firstOrNull()?.label("Micrófono Bluetooth") ?: "Micrófono del teléfono",
            output = bluetoothOutputs.firstOrNull()?.label("Audio Bluetooth") ?: outputs.firstOrNull()?.label("Altavoz del teléfono") ?: "Salida no disponible",
            bluetoothConnected = bluetoothInputs.isNotEmpty() || bluetoothOutputs.isNotEmpty(),
            bluetoothHasInput = bluetoothInputs.isNotEmpty(),
        )
    }

    private fun Int.isBluetoothAudio(): Boolean = this == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
        this == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
        (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && (this == AudioDeviceInfo.TYPE_BLE_HEADSET || this == AudioDeviceInfo.TYPE_BLE_SPEAKER))

    private fun AudioDeviceInfo.label(fallback: String): String = productName.toString().takeIf { it.isNotBlank() } ?: fallback
}
