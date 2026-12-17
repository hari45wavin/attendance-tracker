package com.hariom.attendancetracker.data.remote

import kotlinx.serialization.Serializable

/**
 * Supported timetable vision extraction providers.
 */
@Serializable
enum class ParserProviderId(
    val displayName: String,
    val defaultModel: String
) {
    GROQ("Groq", "qwen/qwen3.8-27b"),
    OPENROUTER("OpenRouter", "nvidia/nemotron-3.5-super-vl:free"),
    GEMINI("Gemini", "gemini-3.8-flash")
}

/**
 * Preprocessed image payload ready for multimodal vision API upload.
 */
data class PreparedImage(
    val bytes: ByteArray,
    val mimeType: String,
    val width: Int,
    val height: Int
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PreparedImage) return false
        return mimeType == other.mimeType &&
            width == other.width &&
            height == other.height &&
            bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int {
        var result = bytes.contentHashCode()
        result = 31 * result + mimeType.hashCode()
        result = 31 * result + width
        result = 31 * result + height
        return result
    }
}

/**
 * Diagnostic details recorded when a provider attempt fails.
 */
data class ProviderAttemptError(
    val provider: ParserProviderId,
    val model: String,
    val httpCode: Int?,
    val errorType: String,
    val sanitizedMessage: String,
    val retryAfterMillis: Long? = null,
    val isRetryable: Boolean = false
)

/**
 * Outcome returned by [TimetableParserProvider] and [TimetableParserCoordinator].
 */
sealed interface ParserOutcome {
    data class Success(
        val slots: List<ParsedClassSlot>,
        val providerUsed: ParserProviderId,
        val modelUsed: String
    ) : ParserOutcome

    data class Failure(
        val attempts: List<ProviderAttemptError>
    ) : ParserOutcome
}

/**
 * Provider-agnostic contract for parsing a preprocessed timetable image.
 */
interface TimetableParserProvider {
    val id: ParserProviderId
    suspend fun parseTimetable(image: PreparedImage, apiKey: String): ParserOutcome
}
