package com.hariom.attendancetracker.data.remote

import java.io.IOException
import java.net.SocketTimeoutException
import java.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Shared OpenAI-compatible Chat Completions request/response helper used by Groq and OpenRouter.
 */
internal object OpenAiCompatibleChatHelper {

    private val json = Json { ignoreUnknownKeys = true }

    fun buildChatCompletionsRequest(
        model: String,
        image: PreparedImage,
        includeJsonResponseFormat: Boolean,
        extraFields: JsonObjectBuilder.() -> Unit = {}
    ): String {
        val base64Image = Base64.getEncoder().encodeToString(image.bytes)
        val dataUrl = "data:${image.mimeType};base64,$base64Image"

        val root = buildJsonObject {
            put("model", model)
            put("temperature", 0.2)
            if (includeJsonResponseFormat) {
                put("response_format", buildJsonObject {
                    put("type", "json_object")
                })
            }
            extraFields()
            put("messages", buildJsonArray {
                add(buildJsonObject {
                    put("role", "system")
                    put("content", TimetableExtractionParser.SYSTEM_PROMPT)
                })
                add(buildJsonObject {
                    put("role", "user")
                    put("content", buildJsonArray {
                        add(buildJsonObject {
                            put("type", "text")
                            put("text", TimetableExtractionParser.USER_PROMPT)
                        })
                        add(buildJsonObject {
                            put("type", "image_url")
                            put("image_url", buildJsonObject {
                                put("url", dataUrl)
                            })
                        })
                    })
                })
            })
        }
        return root.toString()
    }

    fun extractChoiceMessageContent(rawResponseBody: String): String {
        val root: JsonObject = json.parseToJsonElement(rawResponseBody).jsonObject
        val choices = root["choices"]?.jsonArray
            ?: throw IOException("Chat completion response is missing 'choices'.")
        val firstChoice = choices.firstOrNull()?.jsonObject
            ?: throw IOException("Chat completion response returned empty 'choices'.")
        val message = firstChoice["message"]?.jsonObject
            ?: throw IOException("Chat completion choice is missing 'message'.")
        val contentElement = message["content"]
            ?: throw IOException("Chat completion message is missing 'content'.")

        val text = runCatching { contentElement.jsonPrimitive.contentOrNull }.getOrNull()
            ?: runCatching {
                contentElement.jsonArray
                    .mapNotNull { part ->
                        part.jsonObject["text"]?.jsonPrimitive?.contentOrNull
                    }
                    .joinToString("\n")
                    .takeIf { it.isNotBlank() }
            }.getOrNull()

        return text?.takeIf { it.isNotBlank() }
            ?: throw IOException("Chat completion message content was empty.")
    }

    fun isRetryableHttpCode(code: Int): Boolean =
        code == 408 || code == 429 || code in listOf(500, 502, 503, 504)

    fun mapHttpFailure(
        provider: ParserProviderId,
        model: String,
        response: TimetableHttpResponse,
        apiKey: String
    ): ProviderAttemptError = ProviderAttemptError(
        provider = provider,
        model = model,
        httpCode = response.statusCode,
        errorType = "HTTP_${response.statusCode}",
        sanitizedMessage = TimetableExtractionParser.sanitizeErrorMessage(
            rawBody = response.body,
            fallbackMessage = "HTTP ${response.statusCode} error from ${provider.displayName}.",
            secretToRedact = apiKey
        ),
        retryAfterMillis = TimetableExtractionParser.parseRetryAfterMillis(response.retryAfterHeader),
        isRetryable = isRetryableHttpCode(response.statusCode)
    )

    fun mapExceptionFailure(
        provider: ParserProviderId,
        model: String,
        error: Throwable,
        apiKey: String
    ): ProviderAttemptError {
        if (error is CancellationException) throw error
        val isTransientNetwork = error is SocketTimeoutException || error is IOException
        return ProviderAttemptError(
            provider = provider,
            model = model,
            httpCode = null,
            errorType = error::class.simpleName ?: "Exception",
            sanitizedMessage = TimetableExtractionParser.sanitizeErrorMessage(
                rawBody = null,
                fallbackMessage = error.message ?: (error::class.simpleName ?: "Request failed"),
                secretToRedact = apiKey
            ),
            retryAfterMillis = null,
            isRetryable = isTransientNetwork
        )
    }
}
