package com.motovoice.ai

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.text.Normalizer
import java.util.Locale

class WhatsAppAccessibilityService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var requestId = 0
    private var sendWakeLock: PowerManager.WakeLock? = null
    private var userPresentReceiver: BroadcastReceiver? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        active = this
        registerUserPresentReceiver()
        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(PENDING, false)) openAndSend(prefs.getString(URL, "").orEmpty())
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.packageName?.toString() == WHATSAPP_PACKAGE) trySend(requestId)
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        userPresentReceiver?.let { runCatching { unregisterReceiver(it) } }
        userPresentReceiver = null
        releaseSendWakeLock()
        if (active === this) active = null
        super.onDestroy()
    }

    private fun openAndSend(url: String): Boolean {
        if (url.isBlank()) return false
        val id = ++requestId
        if (isDeviceLocked()) {
            VoiceCaptureService.onWhatsAppAutoSendResult(sent = false, requiresUnlock = true)
            return true
        }
        return runCatching {
            wakeScreenForSend()
            if (getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true) {
                startActivity(
                    Intent(this, KeyguardDismissActivity::class.java)
                        .putExtra(KeyguardDismissActivity.EXTRA_URL, url)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION),
                )
            } else {
                openWhatsApp(url)
            }
            handler.postDelayed({ trySend(id) }, 700)
            handler.postDelayed({ trySend(id) }, 1500)
            handler.postDelayed({
                if (id == requestId) finish(id, false, requiresUnlock = isDeviceLocked())
            }, SEND_TIMEOUT)
            true
        }.getOrElse {
            releaseSendWakeLock()
            false
        }
    }

    private fun trySend(id: Int) {
        if (id != requestId) return
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        if (!prefs.getBoolean(PENDING, false)) return
        if (isDeviceLocked()) {
            finish(id, false, requiresUnlock = true)
            return
        }
        val root = rootInActiveWindow ?: return
        if (root.packageName?.toString() != WHATSAPP_PACKAGE) return
        val wantedName = normalize(prefs.getString(NAME, "").orEmpty())
        val wantedText = prefs.getString(MESSAGE, "").orEmpty().trim()
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        collect(root, nodes)
        val headerMatches = nodes.any { node ->
            node.className?.toString()?.contains("EditText", true) != true &&
                listOf(node.text?.toString(), node.contentDescription?.toString()).filterNotNull().any { label ->
                    val value = normalize(label)
                    value == wantedName || (node.viewIdResourceName?.contains("title", true) == true && value.contains(wantedName))
                }
        }
        val exactDraftVisible = nodes.any {
            (it.isEditable || it.className?.toString()?.contains("EditText", true) == true) &&
                it.text?.toString()?.trim() == wantedText
        }
        if (!headerMatches || !exactDraftVisible) return
        val send = nodes.firstOrNull { it.isClickable && it.viewIdResourceName?.contains("send", true) == true }
            ?: nodes.firstOrNull { it.isClickable && normalize(it.contentDescription?.toString().orEmpty()) in setOf("send", "enviar") }
        if (send?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) finish(id, true)
    }

    private fun collect(node: AccessibilityNodeInfo, nodes: MutableList<AccessibilityNodeInfo>) {
        nodes += node
        for (i in 0 until node.childCount) node.getChild(i)?.let { collect(it, nodes) }
    }

    private fun finish(id: Int, success: Boolean, requiresUnlock: Boolean = false) {
        if (id != requestId) return
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        if (!prefs.getBoolean(PENDING, false)) return
        releaseSendWakeLock()
        if (requiresUnlock) {
            VoiceCaptureService.onWhatsAppAutoSendResult(sent = false, requiresUnlock = true)
            return
        }
        prefs.edit().putBoolean(PENDING, false).apply()
        VoiceCaptureService.onWhatsAppAutoSendResult(sent = success)
    }

    private fun isDeviceLocked(): Boolean {
        val keyguard = getSystemService(KeyguardManager::class.java) ?: return false
        return keyguard.isDeviceLocked
    }

    internal fun onKeyguardDismissFailed() {
        finish(requestId, false, requiresUnlock = true)
    }

    internal fun openWhatsApp(url: String) {
        launchWhatsApp(this, url)
    }

    private fun launchWhatsApp(context: Context, url: String) {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))
                .setPackage(WHATSAPP_PACKAGE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    @Suppress("DEPRECATION")
    private fun wakeScreenForSend() {
        val power = getSystemService(PowerManager::class.java) ?: return
        releaseSendWakeLock()
        sendWakeLock = power.newWakeLock(
            PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE,
            "$packageName:WhatsAppSend",
        ).apply { acquire(SEND_TIMEOUT + WAKE_LOCK_GRACE_PERIOD) }
    }

    private fun releaseSendWakeLock() {
        sendWakeLock?.let { wakeLock ->
            if (wakeLock.isHeld) runCatching { wakeLock.release() }
        }
        sendWakeLock = null
    }

    private fun registerUserPresentReceiver() {
        if (userPresentReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                if (intent?.action == Intent.ACTION_USER_PRESENT && prefs.getBoolean(PENDING, false)) {
                    openAndSend(prefs.getString(URL, "").orEmpty())
                }
            }
        }
        val filter = IntentFilter(Intent.ACTION_USER_PRESENT)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(receiver, filter)
        }
        userPresentReceiver = receiver
    }

    private fun normalize(value: String): String = Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "").replace(Regex("[^\\p{L}\\p{N}]"), "")

    companion object {
        private const val PREFS = "whatsapp_auto_send"
        private const val PENDING = "pending"
        private const val URL = "url"
        private const val NAME = "name"
        private const val MESSAGE = "message"
        private const val SEND_TIMEOUT = 12000L
        private const val WAKE_LOCK_GRACE_PERIOD = 5000L
        private const val WHATSAPP_PACKAGE = "com.whatsapp"
        @Volatile private var active: WhatsAppAccessibilityService? = null

        fun isEnabled(context: Context): Boolean {
            val manager = context.getSystemService(android.view.accessibility.AccessibilityManager::class.java) ?: return false
            val expected = ComponentName(context, WhatsAppAccessibilityService::class.java)
            return manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                .any { ComponentName.unflattenFromString(it.id) == expected }
        }

        fun request(context: Context, uri: String, name: String, message: String): Boolean {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(URL, uri).putString(NAME, name).putString(MESSAGE, message).putBoolean(PENDING, true).apply()
            return active?.openAndSend(uri) ?: false
        }

        fun openSettings(context: Context) {
            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }

        internal fun reportKeyguardDismissFailure() {
            active?.onKeyguardDismissFailed()
        }

        internal fun launchWhatsApp(context: Context, url: String) {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))
                    .setPackage(WHATSAPP_PACKAGE)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
}
