package com.motovoice.ai

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import android.net.Uri
import androidx.core.content.ContextCompat
import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ResolvedContact(
    val id: Long,
    val displayName: String,
    val phoneNumber: String,
)

sealed interface ContactLookupResult {
    data class Unique(val contact: ResolvedContact) : ContactLookupResult
    data class Multiple(val contacts: List<ResolvedContact>) : ContactLookupResult
    data object NotFound : ContactLookupResult
    data object PermissionRequired : ContactLookupResult
}

object ContactsManager {
    /** Lists phone numbers for a local contact picker. The address book remains on device. */
    fun listPhoneContacts(context: Context): List<ResolvedContact> {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return emptyList()
        }
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
        )
        return runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " COLLATE NOCASE ASC",
            )?.use { cursor ->
                buildList {
                    val idColumn = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                    val nameColumn = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                    val numberColumn = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)
                    val seen = mutableSetOf<String>()
                    while (cursor.moveToNext() && size < MAX_PICKER_CONTACTS) {
                        val id = cursor.getLong(idColumn)
                        val name = cursor.getString(nameColumn).orEmpty().trim()
                        val number = cursor.getString(numberColumn).orEmpty().trim()
                        if (id > 0L && name.isNotEmpty() && number.isNotEmpty() && seen.add("$id|$number")) {
                            add(ResolvedContact(id, name, number))
                        }
                    }
                }
            }.orEmpty()
        }.getOrNull().orEmpty()
    }

    /** Searches only on demand and keeps the phone's address book on device. */
    fun resolve(context: Context, spokenName: String, aliases: List<ContactAlias> = emptyList()): ContactLookupResult {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return ContactLookupResult.PermissionRequired
        }
        val alias = aliases.firstOrNull { normalize(it.nickname) == normalize(spokenName) }
        if (alias?.contactId != null && alias.phoneNumber != null) {
            val selected = resolveSelected(context, alias.contactId, alias.phoneNumber)
            if (selected !is ContactLookupResult.NotFound) return selected
        }
        val target = alias?.contactName ?: spokenName
        val uri = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_FILTER_URI, Uri.encode(target))
        val projection = arrayOf(
            ContactsContract.Contacts._ID,
            ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
            ContactsContract.Contacts.HAS_PHONE_NUMBER,
        )
        val matches = runCatching {
            context.contentResolver.query(uri, projection, null, null, ContactsContract.Contacts.DISPLAY_NAME_PRIMARY + " COLLATE NOCASE ASC")?.use { cursor ->
                buildList {
                    val idColumn = cursor.getColumnIndexOrThrow(ContactsContract.Contacts._ID)
                    val nameColumn = cursor.getColumnIndexOrThrow(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY)
                    val hasPhoneColumn = cursor.getColumnIndexOrThrow(ContactsContract.Contacts.HAS_PHONE_NUMBER)
                    while (cursor.moveToNext() && size < MAX_MATCHES) {
                        if (cursor.getInt(hasPhoneColumn) == 0) continue
                        val id = cursor.getLong(idColumn)
                        val name = cursor.getString(nameColumn).orEmpty()
                        val phone = firstPhone(context, id) ?: continue
                        add(ResolvedContact(id, name, phone))
                    }
                }
            }.orEmpty()
        }.getOrDefault(emptyList())

        val normalizedTarget = normalize(target)
        var exact = matches.filter { normalize(it.displayName) == normalizedTarget }
        // Android's contact filter can fail on emoji and punctuation. If it returned
        // nothing, compare normalized names locally (the address book stays on-device).
        if (exact.isEmpty() && matches.isEmpty() && normalizedTarget.isNotBlank()) {
            exact = listPhoneContacts(context).filter { normalize(it.displayName) == normalizedTarget }
        }
        val ranked = (if (exact.isNotEmpty()) exact else matches).distinctBy { it.id }
        return when (ranked.size) {
            0 -> ContactLookupResult.NotFound
            1 -> ContactLookupResult.Unique(ranked.first())
            else -> ContactLookupResult.Multiple(ranked.take(MAX_MATCHES))
        }
    }

    private fun resolveSelected(context: Context, contactId: Long, savedNumber: String): ContactLookupResult {
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
        )
        val selection = "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?"
        val currentNumbers = runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                selection,
                arrayOf(contactId.toString()),
                null,
            )?.use { cursor ->
                buildList {
                    while (cursor.moveToNext()) add(
                        ResolvedContact(contactId, cursor.getString(0).orEmpty(), cursor.getString(1).orEmpty()),
                    )
                }
            }
        }.getOrNull().orEmpty()
        val savedDigits = savedNumber.filter(Char::isDigit)
        val exactSavedNumber = currentNumbers.firstOrNull { it.phoneNumber.filter(Char::isDigit) == savedDigits }
        val suffixMatches = currentNumbers.filter {
            val currentDigits = it.phoneNumber.filter(Char::isDigit)
            savedDigits.length >= 7 && currentDigits.length >= 7 &&
                (savedDigits.endsWith(currentDigits) || currentDigits.endsWith(savedDigits))
        }
        val selected = exactSavedNumber ?: suffixMatches.singleOrNull() ?: currentNumbers.singleOrNull()
        return selected?.let(ContactLookupResult::Unique) ?: ContactLookupResult.NotFound
    }

    private fun firstPhone(context: Context, contactId: Long): String? {
        val projection = arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER)
        val selection = "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?"
        return runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                selection,
                arrayOf(contactId.toString()),
                null,
            )?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0)?.trim()?.takeIf(String::isNotEmpty) else null }
        }.getOrNull()
    }

    private fun normalize(value: String): String = Normalizer.normalize(value.trim().lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .replace(Regex("[^\\p{L}\\p{N}]"), "")

    private const val MAX_MATCHES = 8
    private const val MAX_PICKER_CONTACTS = 2_000
}

object ContactPermissionRequest {
    private val mutableState = MutableStateFlow(ContactPermissionPrompt())
    val state = mutableState.asStateFlow()
    fun request(callPermissionNeeded: Boolean = false) { mutableState.value = ContactPermissionPrompt(true, callPermissionNeeded) }
    fun consume() { mutableState.value = ContactPermissionPrompt() }
}

data class ContactPermissionPrompt(val active: Boolean = false, val callPermissionNeeded: Boolean = false)
