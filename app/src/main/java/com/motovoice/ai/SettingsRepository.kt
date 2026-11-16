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

data class ContactAlias(val nickname: String, val contactName: String)

data class AssistantSettings(
    val safeMode: Boolean = true,
    val pauseForDirections: Boolean = true,
    val aliases: List<ContactAlias> = emptyList(),
)

class SettingsRepository(context: Context) {
    private val dataStore = context.applicationContext.motoVoiceDataStore

    val settings: Flow<AssistantSettings> = dataStore.data.map { preferences ->
        AssistantSettings(
            safeMode = preferences[SAFE_MODE] ?: true,
            pauseForDirections = preferences[PAUSE_FOR_DIRECTIONS] ?: true,
            aliases = decodeAliases(preferences[ALIASES]),
        )
    }

    suspend fun setSafeMode(enabled: Boolean) {
        dataStore.edit { it[SAFE_MODE] = enabled }
    }

    suspend fun setPauseForDirections(enabled: Boolean) {
        dataStore.edit { it[PAUSE_FOR_DIRECTIONS] = enabled }
    }

    suspend fun saveAlias(nickname: String, contactName: String) {
        val cleanNickname = nickname.trim()
        val cleanContact = contactName.trim()
        if (cleanNickname.isBlank() || cleanContact.isBlank()) return

        dataStore.edit { preferences ->
            val current = decodeAliases(preferences[ALIASES])
            val updated = current.filterNot { it.nickname.equals(cleanNickname, ignoreCase = true) } +
                ContactAlias(cleanNickname, cleanContact)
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
                if (nickname.isNotEmpty() && contactName.isNotEmpty()) {
                    add(ContactAlias(nickname, contactName))
                }
            }
        }
    }.getOrDefault(emptyList())

    private fun encodeAliases(aliases: List<ContactAlias>): String = JSONArray().apply {
        aliases.sortedBy { it.nickname.lowercase() }.forEach { alias ->
            put(JSONObject().put("nickname", alias.nickname).put("contactName", alias.contactName))
        }
    }.toString()

    private companion object {
        val SAFE_MODE = booleanPreferencesKey("safe_mode")
        val PAUSE_FOR_DIRECTIONS = booleanPreferencesKey("pause_for_directions")
        val ALIASES = stringPreferencesKey("contact_aliases")
    }
}
