package com.hariom.attendancetracker.data.local

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.hariom.attendancetracker.data.remote.ParserProviderId
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Persisted provider selection and API key configuration.
 */
@Serializable
data class ProviderSettingsConfig(
    val primaryProvider: ParserProviderId = ParserProviderId.GROQ,
    val groqApiKey: String = "",
    val openRouterApiKey: String = "",
    val geminiApiKey: String = ""
) {
    fun apiKeyFor(provider: ParserProviderId): String = when (provider) {
        ParserProviderId.GROQ -> groqApiKey.trim()
        ParserProviderId.OPENROUTER -> openRouterApiKey.trim()
        ParserProviderId.GEMINI -> geminiApiKey.trim()
    }
}

/**
 * Persistence contract for locally stored provider selection and API keys.
 */
interface ProviderConfigStore {
    fun load(): ProviderSettingsConfig
    fun save(config: ProviderSettingsConfig)
}

/**
 * In-memory [ProviderConfigStore] for JVM unit tests.
 */
class InMemoryProviderConfigStore(
    initial: ProviderSettingsConfig = ProviderSettingsConfig()
) : ProviderConfigStore {
    private var current: ProviderSettingsConfig = initial

    override fun load(): ProviderSettingsConfig = current

    override fun save(config: ProviderSettingsConfig) {
        current = config
    }
}

/**
 * Android Keystore (AES-256-GCM) backed [ProviderConfigStore] that encrypts all API keys
 * before persisting them to private [android.content.SharedPreferences].
 */
class EncryptedProviderConfigStore(
    context: Context,
    private val json: Json = Json { ignoreUnknownKeys = true }
) : ProviderConfigStore {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun load(): ProviderSettingsConfig {
        val encryptedPayload = prefs.getString(KEY_ENCRYPTED_CONFIG, null)
        if (!encryptedPayload.isNullOrBlank()) {
            val decrypted = runCatching { decrypt(encryptedPayload) }.getOrNull()
            if (!decrypted.isNullOrBlank()) {
                val decoded = runCatching {
                    json.decodeFromString<ProviderSettingsConfig>(decrypted)
                }.getOrNull()
                if (decoded != null) {
                    return decoded
                }
            }
        }

        // One-time migration from legacy plaintext Gemini key prefs, if present.
        val migratedGeminiKey = migrateLegacyGeminiKey()
        if (migratedGeminiKey.isNotEmpty()) {
            val migrated = ProviderSettingsConfig(
                primaryProvider = ParserProviderId.GROQ,
                geminiApiKey = migratedGeminiKey
            )
            save(migrated)
            return migrated
        }

        return ProviderSettingsConfig()
    }

    override fun save(config: ProviderSettingsConfig) {
        val sanitized = config.copy(
            groqApiKey = config.groqApiKey.trim(),
            openRouterApiKey = config.openRouterApiKey.trim(),
            geminiApiKey = config.geminiApiKey.trim()
        )
        val rawJson = json.encodeToString(sanitized)
        val encrypted = encrypt(rawJson)
        prefs.edit().putString(KEY_ENCRYPTED_CONFIG, encrypted).apply()
    }

    private fun migrateLegacyGeminiKey(): String {
        val legacyPrefs = appContext.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE)
        val legacyJson = legacyPrefs.getString(LEGACY_KEY_STORED_JSON, null) ?: return ""
        val extracted = runCatching {
            val legacy = json.decodeFromString<LegacyStoredGeminiKeys>(legacyJson)
            legacy.keys.firstOrNull { it.id == legacy.activeKeyId }?.key?.trim()
                ?: legacy.keys.firstOrNull()?.key?.trim().orEmpty()
        }.getOrDefault("")
        legacyPrefs.edit().clear().apply()
        return extracted
    }

    @Serializable
    private data class LegacySavedGeminiApiKey(
        val id: String = "",
        val label: String = "",
        val key: String = ""
    )

    @Serializable
    private data class LegacyStoredGeminiKeys(
        val keys: List<LegacySavedGeminiApiKey> = emptyList(),
        val activeKeyId: String? = null
    )

    private fun getOrCreateAesKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existingKey = (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
        if (existingKey != null) {
            return existingKey
        }
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun encrypt(plainText: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateAesKey())
        val iv = cipher.iv
        val cipherText = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val ivEncoded = Base64.encodeToString(iv, Base64.NO_WRAP)
        val dataEncoded = Base64.encodeToString(cipherText, Base64.NO_WRAP)
        return "$ivEncoded:$dataEncoded"
    }

    private fun decrypt(payload: String): String {
        val parts = payload.split(':')
        require(parts.size == 2) { "Malformed encrypted payload." }
        val iv = Base64.decode(parts[0], Base64.NO_WRAP)
        val cipherText = Base64.decode(parts[1], Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateAesKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        return String(cipher.doFinal(cipherText), Charsets.UTF_8)
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "attendance_tracker_provider_keys_aes_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128

        private const val PREFS_NAME = "provider_config_encrypted_prefs"
        private const val KEY_ENCRYPTED_CONFIG = "encrypted_provider_config"

        private const val LEGACY_PREFS_NAME = "gemini_api_key_prefs"
        private const val LEGACY_KEY_STORED_JSON = "stored_gemini_keys_json"
    }
}

/**
 * Formats an API key for safe display in the UI without exposing the full secret.
 */
fun maskApiKey(key: String): String {
    val trimmed = key.trim()
    return when {
        trimmed.length > 10 -> "${trimmed.take(6)}••••${trimmed.takeLast(4)}"
        trimmed.length > 4 -> "••••${trimmed.takeLast(4)}"
        trimmed.isNotEmpty() -> "••••"
        else -> ""
    }
}
