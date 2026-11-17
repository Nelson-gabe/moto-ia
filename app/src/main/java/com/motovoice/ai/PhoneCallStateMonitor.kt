package com.motovoice.ai

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat

/** Reports only idle/ringing/off-hook transitions; it never reads numbers or call history. */
internal class PhoneCallStateMonitor(
    context: Context,
    private val onStateChanged: (Int) -> Unit,
) {
    private val appContext = context.applicationContext
    private var manager: TelephonyManager? = null
    private var callback: TelephonyCallback? = null
    private var legacyListener: PhoneStateListener? = null

    @Suppress("MissingPermission")
    fun start(): Boolean {
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) return false
        val telephony = appContext.getSystemService(TelephonyManager::class.java) ?: return false
        return runCatching {
            manager = telephony
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val callCallback = CallStateCallback(onStateChanged)
                callback = callCallback
                telephony.registerTelephonyCallback(appContext.mainExecutor, callCallback)
            } else {
                val listener = object : PhoneStateListener() {
                    @Deprecated("Deprecated by Android")
                    override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                        onStateChanged(state)
                    }
                }
                legacyListener = listener
                @Suppress("DEPRECATION")
                telephony.listen(listener, PhoneStateListener.LISTEN_CALL_STATE)
            }
            true
        }.getOrElse {
            stop()
            false
        }
    }

    @Suppress("MissingPermission", "DEPRECATION")
    fun stop() {
        val telephony = manager
        callback?.let { callCallback ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching { telephony?.unregisterTelephonyCallback(callCallback) }
            }
        }
        legacyListener?.let { listener -> runCatching { telephony?.listen(listener, PhoneStateListener.LISTEN_NONE) } }
        callback = null
        legacyListener = null
        manager = null
    }

    private class CallStateCallback(
        private val onStateChanged: (Int) -> Unit,
    ) : TelephonyCallback(), TelephonyCallback.CallStateListener {
        override fun onCallStateChanged(state: Int) = onStateChanged(state)
    }
}
