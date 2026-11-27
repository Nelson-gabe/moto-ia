package com.motovoice.ai

import android.app.Activity
import android.app.KeyguardManager
import android.os.Bundle
import android.view.WindowManager

/** Requests Android to dismiss only a lock screen that is already in a trusted/unlocked state. */
class KeyguardDismissActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        window.addFlags(
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
        )

        val url = intent.getStringExtra(EXTRA_URL).orEmpty()
        if (url.isBlank()) {
            finish()
            return
        }

        val keyguard = getSystemService(KeyguardManager::class.java)
        if (keyguard == null || !keyguard.isKeyguardLocked) {
            continueToWhatsApp(url)
            return
        }

        keyguard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() = continueToWhatsApp(url)

            override fun onDismissCancelled() = failAndClose()

            override fun onDismissError() = failAndClose()
        })
    }

    private fun continueToWhatsApp(url: String) {
        runCatching { WhatsAppAccessibilityService.launchWhatsApp(this, url) }
            .onFailure { failAndClose() }
        if (!isFinishing) finish()
    }

    private fun failAndClose() {
        WhatsAppAccessibilityService.reportKeyguardDismissFailure()
        if (!isFinishing) finish()
    }

    companion object {
        const val EXTRA_URL = "com.motovoice.ai.extra.WHATSAPP_URL"
    }
}
