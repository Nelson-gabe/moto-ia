package com.motovoice.ai

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.motoVoiceDataStore by preferencesDataStore(name = "motovoice_settings")
private const val DEFAULT_WAKE_PHRASE_ONE = "Hola Moto"
private const val DEFAULT_WAKE_PHRASE_TWO = "Oye Moto"

data class ContactAlias(
    val nickname: String,
    val contactName: String,
    val contactId: Long? = null,
    val phoneNumber: String? = null,
)

data class AssistantSettings(
    val safeMode: Boolean = true,
    val pauseForDirections: Boolean = true,
    val aliases: List<ContactAlias> = emptyList(),
    val wakePhraseOne: String = DEFAULT_WAKE_PHRASE_ONE,
    val wakePhraseTwo: String = DEFAULT_WAKE_PHRASE_TWO,
)

class SettingsRepository(context: Context) {
    private val dataStore = context.applicationContext.motoVoiceDataStore

    val settings: Flow<AssistantSettings> = dataStore.data.map { preferences ->
        AssistantSettings(
            safeMode = preferences[SAFE_MODE] ?: true,
            pauseForDirections = preferences[PAUSE_FOR_DIRECTIONS] ?: true,
            aliases = decodeAliases(preferences[ALIASES]),
            wakePhraseOne = preferences[WAKE_PHRASE_ONE]?.trim()?.takeIf { it.isNotEmpty() } ?: DEFAULT_WAKE_PHRASE_ONE,
            wakePhraseTwo = preferences[WAKE_PHRASE_TWO]?.trim()?.takeIf { it.isNotEmpty() } ?: DEFAULT_WAKE_PHRASE_TWO,
        )
    }

    suspend fun setSafeMode(enabled: Boolean) {
        dataStore.edit { it[SAFE_MODE] = enabled }
    }

    suspend fun setPauseForDirections(enabled: Boolean) {
        dataStore.edit { it[PAUSE_FOR_DIRECTIONS] = enabled }
    }

    suspend fun saveWakePhrases(first: String, second: String) {
        val cleanFirst = first.trim()
        val cleanSecond = second.trim()
        if (cleanFirst.isBlank() || cleanSecond.isBlank() || cleanFirst.equals(cleanSecond, ignoreCase = true)) return
        dataStore.edit { preferences ->
            preferences[WAKE_PHRASE_ONE] = cleanFirst
            preferences[WAKE_PHRASE_TWO] = cleanSecond
        }
    }

    suspend fun saveAlias(nickname: String, contact: ResolvedContact) {
        val cleanNickname = nickname.trim()
        val cleanContact = contact.displayName.trim()
        if (cleanNickname.isBlank() || cleanContact.isBlank() || contact.id <= 0L || contact.phoneNumber.isBlank()) return

        dataStore.edit { preferences ->
            val current = decodeAliases(preferences[ALIASES])
            val updated = current.filterNot { it.nickname.equals(cleanNickname, ignoreCase = true) } +
                ContactAlias(cleanNickname, cleanContact, contact.id, contact.phoneNumber)
            preferences[ALIASES] = encodeAliases(updated)
        }
    }

    suspend fun removeAlias(nickname: String) {
        dataStore.edit { preferences ->
            val updated = decodeAliases(preferences[ALIASES]).filterNot {
                it.nickname.equals(nickname, ignoreCase = true)
            }
            preferences[ALIASES] = encodeAliases(updated)
        }
    }

    private fun decodeAliases(serialized: String?): List<ContactAlias> = runCatching {
        val array = JSONArray(serialized ?: "[]")
        buildList {
            for (index in 0 until array.length()) {
                val item = array.getJSONObject(index)
                val nickname = item.optString("nickname").trim()
                val contactName = item.optString("contactName").trim()
                val contactId = item.optLong("contactId").takeIf { it > 0L }
                val phoneNumber = item.optString("phoneNumber").trim().takeIf { it.isNotEmpty() }
                if (nickname.isNotEmpty() && contactName.isNotEmpty()) {
                    add(ContactAlias(nickname, contactName, contactId, phoneNumber))
                }
            }
        }
    }.getOrDefault(emptyList())

    private fun encodeAliases(aliases: List<ContactAlias>): String = JSONArray().apply {
        aliases.sortedBy { it.nickname.lowercase() }.forEach { alias ->
                put(JSONObject().put("nickname", alias.nickname)
                    .put("contactName", alias.contactName)
                    .put("contactId", alias.contactId)
                    .put("phoneNumber", alias.phoneNumber))
        }
    }.toString()

    private companion object {
        val SAFE_MODE = booleanPreferencesKey("safe_mode")
        val PAUSE_FOR_DIRECTIONS = booleanPreferencesKey("pause_for_directions")
        val ALIASES = stringPreferencesKey("contact_aliases")
        val WAKE_PHRASE_ONE = stringPreferencesKey("wake_phrase_one")
        val WAKE_PHRASE_TWO = stringPreferencesKey("wake_phrase_two")
    }
}
