package com.hariom.attendancetracker.data.remote

import java.io.IOException
import java.util.Base64
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Minimal HTTP transport abstraction so network calls can be unit-tested cleanly.
 */
fun interface GeminiHttpTransport {
    suspend fun postJson(
        url: String,
        headers: Map<String, String>,
        body: String
    ): HttpResponse
}

data class HttpResponse(
    val statusCode: Int,
    val body: String
)

class OkHttpGeminiTransport(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()
) : GeminiHttpTransport {
    override suspend fun postJson(
        url: String,
        headers: Map<String, String>,
        body: String
    ): HttpResponse = withContext(Dispatchers.IO) {
        val requestBuilder = Request.Builder()
            .url(url)
            .post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
        headers.forEach { (name, value) -> requestBuilder.addHeader(name, value) }

        client.newCall(requestBuilder.build()).execute().use { response ->
            HttpResponse(
                statusCode = response.code,
                body = response.body?.string().orEmpty()
            )
        }
    }
}

/**
 * Calls the Gemini Interactions API (`v1beta/interactions`) with multimodal inline image/PDF data
 * and a strict JSON output schema to extract college timetable slots.
 */
class GeminiTimetableScannerService(
    private val transport: GeminiHttpTransport = OkHttpGeminiTransport(),
    private val model: String = DEFAULT_MODEL,
    private val json: Json = Json { ignoreUnknownKeys = true }
) : TimetableScannerService {

    override suspend fun extractTimetable(
        file: TimetableFilePayload,
        apiKey: String
    ): List<ExtractedClassSlot> {
        val trimmedKey = apiKey.trim()
        require(trimmedKey.isNotEmpty()) {
            "A Gemini API key is required before scanning a timetable."
        }
        require(file.bytes.isNotEmpty()) {
            "The selected file appears to be empty."
        }
        require(file.bytes.size <= MAX_INLINE_BYTES) {
            "File exceeds the 18 MB inline upload limit."
        }

        val inputPartType = resolveInputPartType(file.mimeType)
        val requestPayload = buildRequestPayload(
            file = file,
            inputPartType = inputPartType
        )

        val response = transport.postJson(
            url = INTERACTIONS_ENDPOINT,
            headers = mapOf(
                "x-goog-api-key" to trimmedKey,
                "Content-Type" to "application/json",
                "Api-Revision" to API_REVISION
            ),
            body = requestPayload.toString()
        )

        if (response.statusCode !in 200..299) {
            val errorDetail = extractApiErrorMessage(response.body) ?: "HTTP ${response.statusCode}"
            throw IOException("Gemini API request failed: $errorDetail")
        }

        val outputJsonText = extractOutputText(response.body)
        val parsed = json.decodeFromString<ExtractedTimetableResponse>(outputJsonText)
        return parsed.classes.map { slot ->
            slot.copy(
                subjectName = slot.subjectName.trim(),
                dayOfWeek = slot.dayOfWeek.coerceIn(1, 7),
                startTime = normalize24HourTime(slot.startTime),
                endTime = normalize24HourTime(slot.endTime)
            )
        }
    }

    internal fun buildRequestPayload(
        file: TimetableFilePayload,
        inputPartType: String
    ): JsonObject {
        val encodedData = Base64.getEncoder().encodeToString(file.bytes)
        return buildJsonObject {
            put("model", model)
            put("input", buildJsonArray {
                add(buildJsonObject {
                    put("type", "text")
                    put("text", EXTRACTION_PROMPT)
                })
                add(buildJsonObject {
                    put("type", inputPartType)
                    put("data", encodedData)
                    put("mime_type", file.mimeType)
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
                put("description", "Every scheduled class extracted from the timetable.")
                put("items", buildJsonObject {
                    put("type", "object")
                    put("properties", buildJsonObject {
                        put("subjectName", buildJsonObject {
                            put("type", "string")
                            put("description", "Course or subject name shown in the timetable.")
                        })
                        put("dayOfWeek", buildJsonObject {
                            put("type", "integer")
                            put("minimum", 1)
                            put("maximum", 7)
                            put("description", "ISO-8601 day of week: 1 = Monday through 7 = Sunday.")
                        })
                        put("startTime", buildJsonObject {
                            put("type", "string")
                            put("description", "Start time in 24-hour HH:mm format, e.g. 09:00 or 14:30.")
                        })
                        put("endTime", buildJsonObject {
                            put("type", "string")
                            put("description", "End time in 24-hour HH:mm format, e.g. 10:00 or 15:30.")
                        })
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

        // Interactions API (Api-Revision 2026-05-20): steps[].content[]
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

            if (!stepText.isNullOrBlank()) {
                return stepText
            }
        }

        // Fallback for legacy Interactions outputs[] shape if returned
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

            if (!outputText.isNullOrBlank()) {
                return outputText
            }
        }

        throw IOException("Gemini API response did not contain any extracted JSON text.")
    }

    private fun extractApiErrorMessage(rawErrorBody: String): String? = runCatching {
        val root = json.parseToJsonElement(rawErrorBody).jsonObject
        root["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
            ?: root["message"]?.jsonPrimitive?.contentOrNull
    }.getOrNull()

    private fun resolveInputPartType(mimeType: String): String = when {
        mimeType.equals("application/pdf", ignoreCase = true) -> "document"
        mimeType.startsWith("image/", ignoreCase = true) -> "image"
        else -> throw IllegalArgumentException(
            "Unsupported file type ($mimeType). Please choose an image or PDF."
        )
    }

    companion object {
        const val DEFAULT_MODEL = "gemini-3.8-flash"
        const val INTERACTIONS_ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/interactions"
        const val API_REVISION = "2026-05-20"
        const val MAX_INLINE_BYTES = 18 * 1024 * 1024

        private val SINGLE_DIGIT_HOUR_REGEX = Regex("^(\\d):([0-5]\\d)$")

        private val EXTRACTION_PROMPT = """
            Analyze the attached college timetable (image or PDF) and extract every scheduled class.
            For each class session, return:
            - subjectName: the course or subject name.
            - dayOfWeek: integer from 1 to 7 (1 = Monday, 2 = Tuesday, 3 = Wednesday, 4 = Thursday, 5 = Friday, 6 = Saturday, 7 = Sunday).
            - startTime: 24-hour HH:mm format (e.g., 09:00, 13:30).
            - endTime: 24-hour HH:mm format (e.g., 10:00, 14:30).
            Ignore breaks, lunch slots, holidays, and empty grid cells. Do not invent classes that are not clearly present.
        """.trimIndent()

        fun normalize24HourTime(raw: String): String {
            val trimmed = raw.trim()
            val singleHourMatch = SINGLE_DIGIT_HOUR_REGEX.matchEntire(trimmed)
            return if (singleHourMatch != null) {
                "0${singleHourMatch.groupValues[1]}:${singleHourMatch.groupValues[2]}"
            } else {
                trimmed
            }
        }
    }
}
