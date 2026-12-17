package com.hariom.attendancetracker.data.remote

import java.io.IOException
import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Optional Gemini Vision provider kept selectable behind [TimetableParserProvider].
 * Not used as default or automatic fallback unless explicitly selected by the user.
 */
class GeminiTimetableParserProvider(
    private val transport: TimetableHttpTransport = OkHttpTimetableTransport(),
    private val model: String = ParserProviderId.GEMINI.defaultModel,
    private val json: Json = Json { ignoreUnknownKeys = true }
) : TimetableParserProvider {

    override val id: ParserProviderId = ParserProviderId.GEMINI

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
                        sanitizedMessage = "No Gemini API key configured.",
                        isRetryable = false
                    )
                )
            )
        }

        return try {
            val requestBody = buildRequestPayload(image)
            val response = transport.postJson(
                url = INTERACTIONS_ENDPOINT,
                headers = mapOf(
                    "x-goog-api-key" to trimmedKey,
                    "Content-Type" to "application/json",
                    "Api-Revision" to API_REVISION
                ),
                body = requestBody.toString()
            )

            if (response.statusCode !in 200..299) {
                return ParserOutcome.Failure(
                    listOf(OpenAiCompatibleChatHelper.mapHttpFailure(id, model, response, trimmedKey))
                )
            }

            val outputJsonText = extractOutputText(response.body)
            val slots = TimetableExtractionParser.parseModelJson(outputJsonText)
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

    internal fun buildRequestPayload(image: PreparedImage): JsonObject {
        val encodedData = Base64.getEncoder().encodeToString(image.bytes)
        val inputPartType = if (image.mimeType.equals("application/pdf", ignoreCase = true)) {
            "document"
        } else {
            "image"
        }
        return buildJsonObject {
            put("model", model)
            put("input", buildJsonArray {
                add(buildJsonObject {
                    put("type", "text")
                    put("text", TimetableExtractionParser.SYSTEM_PROMPT)
                })
                add(buildJsonObject {
                    put("type", inputPartType)
                    put("data", encodedData)
                    put("mime_type", image.mimeType)
                })
            })
            put("response_format", buildJsonObject {
                put("type", "text")
                put("mime_type", "application/json")
                put("schema", buildTimetableJsonSchema())
            })
        }
    }

    private fun buildTimetableJsonSchema(): JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("classes", buildJsonObject {
                put("type", "array")
                put("items", buildJsonObject {
                    put("type", "object")
                    put("properties", buildJsonObject {
                        put("subjectName", buildJsonObject { put("type", "string") })
                        put("dayOfWeek", buildJsonObject {
                            put("type", "integer")
                            put("minimum", 1)
                            put("maximum", 7)
                        })
                        put("startTime", buildJsonObject { put("type", "string") })
                        put("endTime", buildJsonObject { put("type", "string") })
                    })
                    put("required", JsonArray(listOf(
                        JsonPrimitive("subjectName"),
                        JsonPrimitive("dayOfWeek"),
                        JsonPrimitive("startTime"),
                        JsonPrimitive("endTime")
                    )))
                })
            })
        })
        put("required", JsonArray(listOf(JsonPrimitive("classes"))))
    }

    internal fun extractOutputText(rawResponseBody: String): String {
        val root = json.parseToJsonElement(rawResponseBody).jsonObject

        val steps = root["steps"]?.jsonArray
        if (steps != null) {
            val stepText = steps
                .asReversed()
                .asSequence()
                .map { it.jsonObject }
                .filter { step ->
                    val stepType = step["type"]?.jsonPrimitive?.contentOrNull
                    stepType == null || stepType == "model_output"
                }
                .flatMap { step ->
                    step["content"]?.jsonArray?.asSequence() ?: emptySequence()
                }
                .map { it.jsonObject }
                .firstOrNull { part ->
                    part["type"]?.jsonPrimitive?.contentOrNull == "text" &&
                        !part["text"]?.jsonPrimitive?.contentOrNull.isNullOrBlank()
                }
                ?.get("text")
                ?.jsonPrimitive
                ?.contentOrNull

            if (!stepText.isNullOrBlank()) return stepText
        }

        val outputs = root["outputs"]?.jsonArray
        if (outputs != null) {
            val outputText = outputs
                .asReversed()
                .asSequence()
                .map { it.jsonObject }
                .firstOrNull { !it["text"]?.jsonPrimitive?.contentOrNull.isNullOrBlank() }
                ?.get("text")
                ?.jsonPrimitive
                ?.contentOrNull

            if (!outputText.isNullOrBlank()) return outputText
        }

        throw IOException("Gemini API response did not contain any extracted JSON text.")
    }

    companion object {
        const val INTERACTIONS_ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/interactions"
        const val API_REVISION = "2026-05-20"
    }
}
