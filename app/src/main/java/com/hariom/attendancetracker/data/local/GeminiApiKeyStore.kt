package com.hariom.attendancetracker.data.local

import android.content.Context
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Persisted Gemini API key entry stored locally on the device.
 */
@Serializable
data class SavedGeminiApiKey(
    val id: String,
    val label: String,
    val key: String
)

/**
 * Snapshot of all saved Gemini API keys and the currently selected primary key ID.
 */
@Serializable
data class StoredGeminiKeys(
    val keys: List<SavedGeminiApiKey> = emptyList(),
    val activeKeyId: String? = null
) {
    val activeKey: SavedGeminiApiKey?
        get() = keys.firstOrNull { it.id == activeKeyId } ?: keys.firstOrNull()

    /**
     * Returns keys ordered with the active key first followed by remaining fallback keys.
     */
    fun orderedForAttempt(): List<SavedGeminiApiKey> {
        val primary = activeKey ?: return emptyList()
        return listOf(primary) + keys.filterNot { it.id == primary.id }
    }
}

/**
 * Persistence contract for locally stored Gemini API keys.
 */
interface ApiKeyStore {
    fun load(): StoredGeminiKeys
    fun save(stored: StoredGeminiKeys)
}

/**
 * In-memory [ApiKeyStore] implementation for JVM unit tests and default fallbacks.
 */
class InMemoryApiKeyStore(
    initialStored: StoredGeminiKeys = StoredGeminiKeys()
) : ApiKeyStore {
    private var current: StoredGeminiKeys = initialStored

    override fun load(): StoredGeminiKeys = current

    override fun save(stored: StoredGeminiKeys) {
        current = stored
    }
}

/**
 * SharedPreferences-backed [ApiKeyStore] that stores pasted Gemini API keys locally as JSON
 * so users do not need to re-enter keys across app launches.
 */
class SharedPrefsApiKeyStore(
    context: Context,
    private val defaultSeedKey: String = "",
    private val json: Json = Json { ignoreUnknownKeys = true }
) : ApiKeyStore {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun load(): StoredGeminiKeys {
        val rawJson = prefs.getString(KEY_STORED_KEYS_JSON, null)
        if (!rawJson.isNullOrBlank()) {
            val decoded = runCatching {
                json.decodeFromString<StoredGeminiKeys>(rawJson)
            }.getOrNull()
            if (decoded != null) {
                val cleanedKeys = decoded.keys.filter { it.key.isNotBlank() }
                if (cleanedKeys.isNotEmpty()) {
                    val resolvedActive = cleanedKeys.firstOrNull { it.id == decoded.activeKeyId }?.id
                        ?: cleanedKeys.first().id
                    return StoredGeminiKeys(keys = cleanedKeys, activeKeyId = resolvedActive)
                }
            }
        }

        val seedTokens = parseGeminiApiKeys(defaultSeedKey)
        if (seedTokens.isEmpty()) {
            return StoredGeminiKeys()
        }

        val seededEntries = seedTokens.mapIndexed { index, token ->
            SavedGeminiApiKey(
                id = UUID.randomUUID().toString(),
                label = if (seedTokens.size == 1) "Default Key" else "Default Key ${index + 1}",
                key = token
            )
        }
        val seeded = StoredGeminiKeys(
            keys = seededEntries,
            activeKeyId = seededEntries.first().id
        )
        save(seeded)
        return seeded
    }

    override fun save(stored: StoredGeminiKeys) {
        val serialized = json.encodeToString(stored)
        prefs.edit().putString(KEY_STORED_KEYS_JSON, serialized).apply()
    }

    companion object {
        private const val PREFS_NAME = "gemini_api_key_prefs"
        private const val KEY_STORED_KEYS_JSON = "stored_gemini_keys_json"
    }
}

/**
 * Splits pasted text into distinct trimmed API keys, accepting newline, comma, semicolon,
 * or whitespace separators.
 */
fun parseGeminiApiKeys(rawInput: String): List<String> =
    rawInput
        .split(Regex("[,;\\s]+"))
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()

/**
 * Formats a Gemini API key for safe display in the UI without exposing the full secret.
 */
fun maskGeminiApiKey(key: String): String {
    val trimmed = key.trim()
    return when {
        trimmed.length > 10 -> "${trimmed.take(6)}••••${trimmed.takeLast(4)}"
        trimmed.length > 4 -> "••••${trimmed.takeLast(4)}"
        trimmed.isNotEmpty() -> "••••"
        else -> ""
    }
}
