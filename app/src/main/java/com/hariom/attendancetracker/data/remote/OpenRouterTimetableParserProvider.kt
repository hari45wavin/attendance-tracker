package com.hariom.attendancetracker.data.remote

/**
 * Automatic fallback timetable parser backed by OpenRouter (`nvidia/nemotron-3.5-super-vl:free`).
 */
class OpenRouterTimetableParserProvider(
    private val transport: TimetableHttpTransport = OkHttpTimetableTransport(),
    private val model: String = ParserProviderId.OPENROUTER.defaultModel
) : TimetableParserProvider {

    override val id: ParserProviderId = ParserProviderId.OPENROUTER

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
                        sanitizedMessage = "No OpenRouter API key configured.",
                        isRetryable = false
                    )
                )
            )
        }

        return try {
            var response = postOpenRouterRequest(
                image = image,
                apiKey = trimmedKey,
                includeJsonResponseFormat = true
            )

            // Section 5.2: Include response_format only if accepted; if rejected with 400,
            // retry once without response_format and rely on system prompt JSON + fence stripping.
            if (response.statusCode == 400) {
                response = postOpenRouterRequest(
                    image = image,
                    apiKey = trimmedKey,
                    includeJsonResponseFormat = false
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

    private suspend fun postOpenRouterRequest(
        image: PreparedImage,
        apiKey: String,
        includeJsonResponseFormat: Boolean
    ): TimetableHttpResponse {
        val requestBody = OpenAiCompatibleChatHelper.buildChatCompletionsRequest(
            model = model,
            image = image,
            includeJsonResponseFormat = includeJsonResponseFormat
        )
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
        const val ENDPOINT = "https://openrouter.ai/api/v1/chat/completions"
    }
}
