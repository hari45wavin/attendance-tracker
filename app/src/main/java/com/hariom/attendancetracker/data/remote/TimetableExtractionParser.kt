package com.hariom.attendancetracker.data.remote

import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Shared extraction prompt, strict JSON contract, defensive response parser,
 * and error-message sanitizer used across all timetable parser providers.
 */
object TimetableExtractionParser {

    private val STRICT_TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("H:mm")
        .withResolverStyle(ResolverStyle.STRICT)

    private val FENCE_REGEX = Regex("^```(?:json)?\\s*|\\s*```$", RegexOption.IGNORE_CASE)
    private val TOKEN_REGEX = Regex("(Bearer\\s+[A-Za-z0-9._-]+|gsk_[A-Za-z0-9_]+|sk-or-[A-Za-z0-9_-]+|AIza[A-Za-z0-9_-]+)")

    val SYSTEM_PROMPT: String = """
        You are a precise college timetable extraction engine.
        Inspect the timetable image and extract every scheduled class into the exact JSON structure below:
        {
          "classes": [
            {
              "subjectName": "Data Structures",
              "dayOfWeek": 1,
              "startTime": "09:00",
              "endTime": "10:00"
            }
          ]
        }

        Rules:
        - dayOfWeek must be an integer from 1 (Monday) through 7 (Sunday).
        - startTime and endTime must use 24-hour HH:mm format (e.g. 09:00, 14:30).
        - Preserve multi-hour labs or merged cells as their true start-to-end range; do not split or truncate merged cells unless separate subjects appear.
        - Skip breaks, lunch, free periods, holidays, and empty cells.
        - Do not invent or guess classes that are not clearly visible.
        - Output strictly valid JSON matching the schema above, with no prose or markdown fences.
    """.trimIndent()

    const val USER_PROMPT: String = "Extract all scheduled classes from this timetable image."

    private val lenientJson = Json { ignoreUnknownKeys = true }

    /**
     * Parses model output into validated [ParsedClassSlot] items.
     * Strips accidental markdown fences, normalizes `H:mm` -> `HH:mm`, validates `dayOfWeek in 1..7`
     * and `endTime > startTime`, and skips malformed rows instead of crashing.
     */
    fun parseModelJson(rawModelOutput: String): List<ParsedClassSlot> {
        val cleaned = extractJsonObjectText(rawModelOutput)
        val root = lenientJson.parseToJsonElement(cleaned).jsonObject
        val classesArray = root["classes"]?.jsonArray
            ?: throw IllegalStateException("Response JSON is missing the 'classes' array.")

        val validSlots = mutableListOf<ParsedClassSlot>()
        for (element in classesArray) {
            val obj = runCatching { element.jsonObject }.getOrNull() ?: continue
            val parsed = parseSingleSlot(obj) ?: continue
            validSlots += parsed
        }
        return validSlots
    }

    private fun parseSingleSlot(obj: JsonObject): ParsedClassSlot? {
        val subjectName = obj["subjectName"]?.jsonPrimitive?.contentOrNull?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: return null

        val dayOfWeek = obj["dayOfWeek"]?.jsonPrimitive?.intOrNull
            ?: obj["dayOfWeek"]?.jsonPrimitive?.contentOrNull?.trim()?.toIntOrNull()
            ?: return null
        if (dayOfWeek !in 1..7) return null

        val rawStart = obj["startTime"]?.jsonPrimitive?.contentOrNull?.trim() ?: return null
        val rawEnd = obj["endTime"]?.jsonPrimitive?.contentOrNull?.trim() ?: return null

        val parsedStart = parseTimeOrNull(rawStart) ?: return null
        val parsedEnd = parseTimeOrNull(rawEnd) ?: return null
        if (!parsedEnd.isAfter(parsedStart)) return null

        return ParsedClassSlot(
            subjectName = subjectName,
            dayOfWeek = dayOfWeek,
            startTime = format24Hour(parsedStart),
            endTime = format24Hour(parsedEnd)
        )
    }

    internal fun extractJsonObjectText(rawModelOutput: String): String {
        var text = rawModelOutput.trim()
        if (text.startsWith("```")) {
            text = FENCE_REGEX.replace(text, "").trim()
        }
        val firstBrace = text.indexOf('{')
        val lastBrace = text.lastIndexOf('}')
        if (firstBrace >= 0 && lastBrace > firstBrace) {
            return text.substring(firstBrace, lastBrace + 1)
        }
        return text
    }

    fun parseTimeOrNull(raw: String): LocalTime? = runCatching {
        LocalTime.parse(raw.trim(), STRICT_TIME_FORMATTER)
    }.getOrNull()

    fun format24Hour(time: LocalTime): String =
        String.format(Locale.US, "%02d:%02d", time.hour, time.minute)

    /**
     * Extracts a human-readable error message from a JSON/HTTP body while redacting any API keys.
     */
    fun sanitizeErrorMessage(
        rawBody: String?,
        fallbackMessage: String,
        secretToRedact: String = ""
    ): String {
        val extracted = rawBody?.takeIf { it.isNotBlank() }?.let { body ->
            runCatching {
                val root = lenientJson.parseToJsonElement(body).jsonObject
                root["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
                    ?: root["message"]?.jsonPrimitive?.contentOrNull
            }.getOrNull() ?: body.trim().lineSequence().firstOrNull()
        }.orEmpty()

        var sanitized = if (extracted.isNotBlank()) extracted else fallbackMessage
        val trimmedSecret = secretToRedact.trim()
        if (trimmedSecret.isNotEmpty()) {
            sanitized = sanitized.replace(trimmedSecret, "[REDACTED]")
        }
        sanitized = TOKEN_REGEX.replace(sanitized, "[REDACTED]")
        return sanitized.take(280)
    }

    fun parseRetryAfterMillis(headerValue: String?): Long? {
        val raw = headerValue?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val seconds = raw.toLongOrNull() ?: return null
        return (seconds * 1_000L).coerceIn(0L, 60_000L)
    }
}
