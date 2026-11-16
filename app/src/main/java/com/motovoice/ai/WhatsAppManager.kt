package com.motovoice.ai

import android.net.Uri
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

enum class WhatsAppDraftStage { IDLE, AWAITING_MESSAGE, AWAITING_CONFIRMATION, AWAITING_REVISION, AWAITING_RECIPIENT, READY_TO_OPEN }

data class WhatsAppDraft(val recipient: ResolvedContact? = null, val message: String = "", val stage: WhatsAppDraftStage = WhatsAppDraftStage.IDLE)

class WhatsAppManager {
    var draft: WhatsAppDraft = WhatsAppDraft()
        private set

    fun begin(contact: ResolvedContact) {
        draft = WhatsAppDraft(recipient = contact, stage = WhatsAppDraftStage.AWAITING_MESSAGE)
    }

    fun acceptMessage(message: String) {
        val recipient = draft.recipient ?: return
        draft = WhatsAppDraft(recipient, message.trim(), WhatsAppDraftStage.AWAITING_CONFIRMATION)
    }

    fun requestRevision() {
        if (draft.recipient != null) draft = draft.copy(stage = WhatsAppDraftStage.AWAITING_REVISION)
    }

    fun requestRecipientRevision() {
        if (draft.recipient != null) draft = draft.copy(stage = WhatsAppDraftStage.AWAITING_RECIPIENT)
    }

    fun replaceRecipient(contact: ResolvedContact) {
        if (draft.message.isNotBlank()) draft = draft.copy(recipient = contact, stage = WhatsAppDraftStage.AWAITING_CONFIRMATION)
    }

    fun markReady(): String? {
        val recipient = draft.recipient ?: return null
        if (draft.message.isBlank()) return null
        val digits = internationalDigits(recipient.phoneNumber) ?: return null
        val encodedMessage = URLEncoder.encode(draft.message, StandardCharsets.UTF_8.name())
        val uri = Uri.parse("https://wa.me/$digits?text=$encodedMessage")
        draft = draft.copy(stage = WhatsAppDraftStage.READY_TO_OPEN)
        return uri.toString()
    }

    fun cancel() { draft = WhatsAppDraft() }

    companion object {
        /** Accept only explicitly international numbers; country codes are never guessed. */
        fun internationalDigits(raw: String): String? {
            val trimmed = raw.trim()
            val hasInternationalPrefix = trimmed.startsWith("+") || trimmed.startsWith("00")
            if (!hasInternationalPrefix) return null
            val digits = trimmed.filter(Char::isDigit).let { if (trimmed.startsWith("00")) it.drop(2) else it }
            return digits.takeIf { it.length in 8..15 && it.firstOrNull() != '0' }
        }
    }
}
