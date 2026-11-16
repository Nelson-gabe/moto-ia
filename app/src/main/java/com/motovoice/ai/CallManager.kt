package com.motovoice.ai

import android.content.Intent
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.net.Uri
import android.telecom.TelecomManager
import androidx.core.content.ContextCompat

object CallManager {
    /** Public Android dialer handoff; the user makes the final call action in the dialer. */
    fun createDialerIntent(phoneNumber: String): Intent = Intent(
        Intent.ACTION_DIAL,
        Uri.fromParts("tel", phoneNumber, null),
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun placeConfirmedCall(context: Context, phoneNumber: String): Boolean {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) return false
        if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) return false
        return runCatching {
            val telecom = context.getSystemService(TelecomManager::class.java) ?: return false
            telecom.placeCall(Uri.fromParts("tel", phoneNumber, null), Bundle.EMPTY)
            true
        }.getOrDefault(false)
    }
}
