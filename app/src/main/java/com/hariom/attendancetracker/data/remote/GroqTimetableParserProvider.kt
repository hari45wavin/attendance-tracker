package com.hariom.attendancetracker.data.remote

import kotlinx.serialization.json.put

/**
 * Primary timetable parser backed by Groq's OpenAI-compatible vision endpoint (`qwen/qwen3.8-27b`).
 */
class GroqTimetableParserProvider(
    private val transport: TimetableHttpTransport = OkHttpTimetableTransport(),
    private val model: String = ParserProviderId.GROQ.defaultModel
) : TimetableParserProvider {

    override val id: ParserProviderId = ParserProviderId.GROQ

    override suspend fun parseTimetable(image: PreparedImage, apiKey: String): ParserOutcome {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isEmpty()) {
            return ParserOutcome.Failure(
                listOf(
                    ProviderAttemptError(
                        provider = id,
                        model = model,
                        httpCode = null,
                        errorType = "MissingApiKey",
                        sanitizedMessage = "No Groq API key configured.",
                        isRetryable = false
                    )
                )
            )
        }

        return try {
            var response = postGroqRequest(
                image = image,
                apiKey = trimmedKey,
                useReasoningFormatFallback = false
            )

            // Section 5.1: If server returns HTTP 400 specifically rejecting `reasoning_effort`,
            // retry once with `reasoning_effort` removed and `reasoning_format: "hidden"` added.
            if (response.statusCode == 400 && response.body.contains("reasoning_effort", ignoreCase = true)) {
                response = postGroqRequest(
                    image = image,
                    apiKey = trimmedKey,
                    useReasoningFormatFallback = true
                )
            }

            if (response.statusCode !in 200..299) {
                return ParserOutcome.Failure(
                    listOf(OpenAiCompatibleChatHelper.mapHttpFailure(id, model, response, trimmedKey))
                )
            }

            val rawContent = OpenAiCompatibleChatHelper.extractChoiceMessageContent(response.body)
            val slots = TimetableExtractionParser.parseModelJson(rawContent)
            ParserOutcome.Success(
                slots = slots,
                providerUsed = id,
                modelUsed = model
            )
        } catch (e: Exception) {
            ParserOutcome.Failure(
                listOf(OpenAiCompatibleChatHelper.mapExceptionFailure(id, model, e, trimmedKey))
            )
        }
    }

    private suspend fun postGroqRequest(
        image: PreparedImage,
        apiKey: String,
        useReasoningFormatFallback: Boolean
    ): TimetableHttpResponse {
        val requestBody = OpenAiCompatibleChatHelper.buildChatCompletionsRequest(
            model = model,
            image = image,
            includeJsonResponseFormat = true
        ) {
            if (useReasoningFormatFallback) {
                put("reasoning_format", "hidden")
            } else {
                put("reasoning_effort", "none")
            }
        }

        return transport.postJson(
            url = ENDPOINT,
            headers = mapOf(
                "Authorization" to "Bearer $apiKey",
                "Content-Type" to "application/json"
            ),
            body = requestBody
        )
    }

    companion object {
        const val ENDPOINT = "https://api.groq.com/openai/v1/chat/completions"
    }
}
