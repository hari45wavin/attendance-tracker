package com.hariom.attendancetracker.data.remote

import com.hariom.attendancetracker.data.local.ProviderSettingsConfig
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimetableParserTest {

    private val sampleImage = PreparedImage(
        bytes = byteArrayOf(1, 2, 3, 4),
        mimeType = "image/png",
        width = 1080,
        height = 1920
    )

    @Test
    fun groqValidChatCompletion_withMarkdownFence_parsesAndPreservesMultiHourLabs() = runTest {
        val capturedUrls = mutableListOf<String>()
        val capturedHeaders = mutableListOf<Map<String, String>>()
        val capturedBodies = mutableListOf<String>()

        val transport = TimetableHttpTransport { url, headers, body ->
            capturedUrls += url
            capturedHeaders += headers
            capturedBodies += body
            TimetableHttpResponse(
                statusCode = 200,
                body = """
                    {
                      "choices": [
                        {
                          "message": {
                            "content": "```json\n{\n  \"classes\": [\n    {\"subjectName\": \"Data Structures\", \"dayOfWeek\": 1, \"startTime\": \"9:00\", \"endTime\": \"10:00\"},\n    {\"subjectName\": \"OS Lab\", \"dayOfWeek\": 2, \"startTime\": \"14:00\", \"endTime\": \"17:00\"},\n    {\"subjectName\": \"Invalid Row\", \"dayOfWeek\": 9, \"startTime\": \"10:00\", \"endTime\": \"11:00\"}\n  ]\n}\n```"
                          }
                        }
                      ]
                    }
                """.trimIndent()
            )
        }

        val coordinator = TimetableParserCoordinator(
            providers = listOf(
                GroqTimetableParserProvider(transport = transport),
                OpenRouterTimetableParserProvider(transport = transport)
            ),
            delayMs = {}
        )

        val outcome = coordinator.parse(
            image = sampleImage,
            config = ProviderSettingsConfig(
                primaryProvider = ParserProviderId.GROQ,
                groqApiKey = "gsk_test_secret_123"
            )
        )

        assertTrue(outcome is ParserOutcome.Success)
        val success = outcome as ParserOutcome.Success
        assertEquals(ParserProviderId.GROQ, success.providerUsed)
        assertEquals("qwen/qwen3.8-27b", success.modelUsed)
        assertEquals(2, success.slots.size)
        assertEquals(ParsedClassSlot("Data Structures", 1, "09:00", "10:00"), success.slots[0])
        assertEquals(ParsedClassSlot("OS Lab", 2, "14:00", "17:00"), success.slots[1])

        assertEquals(1, capturedUrls.size)
        assertEquals(GroqTimetableParserProvider.ENDPOINT, capturedUrls[0])
        assertEquals("Bearer gsk_test_secret_123", capturedHeaders[0]["Authorization"])

        val bodyJson = Json.parseToJsonElement(capturedBodies[0]).jsonObject
        assertEquals("qwen/qwen3.8-27b", bodyJson["model"]!!.jsonPrimitive.content)
        assertEquals("none", bodyJson["reasoning_effort"]!!.jsonPrimitive.content)
        assertFalse(capturedBodies[0].contains("thinkingConfig"))
        assertFalse(capturedBodies[0].contains("generationConfig"))
    }

    @Test
    fun groq400RejectingReasoningEffort_retriesOnceWithReasoningFormatHidden() = runTest {
        val capturedBodies = mutableListOf<String>()
        var callCount = 0

        val transport = TimetableHttpTransport { _, _, body ->
            callCount++
            capturedBodies += body
            if (callCount == 1) {
                TimetableHttpResponse(
                    statusCode = 400,
                    body = """{"error":{"message":"Unsupported parameter: reasoning_effort"}}"""
                )
            } else {
                TimetableHttpResponse(
                    statusCode = 200,
                    body = """{"choices":[{"message":{"content":"{\"classes\":[{\"subjectName\":\"Physics\",\"dayOfWeek\":3,\"startTime\":\"10:00\",\"endTime\":\"11:00\"}]}"}}]}"""
                )
            }
        }

        val provider = GroqTimetableParserProvider(transport = transport)
        val outcome = provider.parseTimetable(sampleImage, "gsk_test")

        assertTrue(outcome is ParserOutcome.Success)
        assertEquals(2, capturedBodies.size)
        val firstJson = Json.parseToJsonElement(capturedBodies[0]).jsonObject
        val secondJson = Json.parseToJsonElement(capturedBodies[1]).jsonObject
        assertTrue(firstJson.containsKey("reasoning_effort"))
        assertFalse(secondJson.containsKey("reasoning_effort"))
        assertEquals("hidden", secondJson["reasoning_format"]!!.jsonPrimitive.content)
    }

    @Test
    fun groq429Or503_retriesAndFallsBackToOpenRouterAndSucceeds() = runTest {
        val calls = mutableListOf<Pair<String, String>>()
        val delays = mutableListOf<Long>()

        val transport = TimetableHttpTransport { url, _, body ->
            calls += url to body
            when (url) {
                GroqTimetableParserProvider.ENDPOINT -> {
                    if (calls.count { it.first == GroqTimetableParserProvider.ENDPOINT } == 1) {
                        TimetableHttpResponse(
                            statusCode = 429,
                            body = """{"error":{"message":"Rate limit hit for key gsk_secret_abc"}}""",
                            retryAfterHeader = "2"
                        )
                    } else {
                        TimetableHttpResponse(
                            statusCode = 503,
                            body = """{"error":{"message":"Service temporarily unavailable"}}"""
                        )
                    }
                }
                OpenRouterTimetableParserProvider.ENDPOINT -> TimetableHttpResponse(
                    statusCode = 200,
                    body = """{"choices":[{"message":{"content":"{\"classes\":[{\"subjectName\":\"Algorithms\",\"dayOfWeek\":4,\"startTime\":\"11:00\",\"endTime\":\"12:00\"}]}"}}]}"""
                )
                else -> error("Unexpected URL: $url")
            }
        }

        val coordinator = TimetableParserCoordinator(
            providers = listOf(
                GroqTimetableParserProvider(transport = transport),
                OpenRouterTimetableParserProvider(transport = transport)
            ),
            delayMs = { delays += it },
            jitterFractionProvider = { 0.0 }
        )

        val outcome = coordinator.parse(
            image = sampleImage,
            config = ProviderSettingsConfig(
                primaryProvider = ParserProviderId.GROQ,
                groqApiKey = "gsk_secret_abc",
                openRouterApiKey = "sk-or-fallback-xyz"
            )
        )

        assertTrue(outcome is ParserOutcome.Success)
        val success = outcome as ParserOutcome.Success
        assertEquals(ParserProviderId.OPENROUTER, success.providerUsed)
        assertEquals("nvidia/nemotron-3.5-super-vl:free", success.modelUsed)
        assertEquals(1, success.slots.size)
        assertEquals("Algorithms", success.slots[0].subjectName)

        // 2 Groq attempts + 1 OpenRouter attempt = 3 calls
        assertEquals(3, calls.size)
        assertEquals(listOf(2_000L), delays)

        val openRouterBody = Json.parseToJsonElement(calls[2].second).jsonObject
        assertFalse(openRouterBody.containsKey("reasoning_effort"))
        assertFalse(openRouterBody.containsKey("reasoning_format"))
    }

    @Test
    fun http400Or401_failsImmediatelyWithoutRetryingOrFallingBack() = runTest {
        for (statusCode in listOf(400, 401)) {
            val urlsCalled = mutableListOf<String>()
            val transport = TimetableHttpTransport { url, _, _ ->
                urlsCalled += url
                TimetableHttpResponse(
                    statusCode = statusCode,
                    body = """{"error":{"message":"Invalid request or API key gsk_secret_xyz"}}"""
                )
            }

            val coordinator = TimetableParserCoordinator(
                providers = listOf(
                    GroqTimetableParserProvider(transport = transport),
                    OpenRouterTimetableParserProvider(transport = transport)
                ),
                delayMs = {}
            )

            val outcome = coordinator.parse(
                image = sampleImage,
                config = ProviderSettingsConfig(
                    primaryProvider = ParserProviderId.GROQ,
                    groqApiKey = "gsk_secret_xyz",
                    openRouterApiKey = "sk-or-fallback"
                )
            )

            assertTrue(outcome is ParserOutcome.Failure)
            val failure = outcome as ParserOutcome.Failure
            assertEquals("Expected single attempt for HTTP $statusCode", 1, urlsCalled.size)
            assertEquals(1, failure.attempts.size)
            assertEquals(statusCode, failure.attempts[0].httpCode)
            assertFalse(failure.attempts[0].sanitizedMessage.contains("gsk_secret_xyz"))
        }
    }

    @Test
    fun openRouterFallbackSkipped_whenNoOpenRouterApiKeyProvided() = runTest {
        val urlsCalled = mutableListOf<String>()
        val transport = TimetableHttpTransport { url, _, _ ->
            urlsCalled += url
            TimetableHttpResponse(
                statusCode = 503,
                body = """{"error":{"message":"Upstream unavailable"}}"""
            )
        }

        val coordinator = TimetableParserCoordinator(
            providers = listOf(
                GroqTimetableParserProvider(transport = transport),
                OpenRouterTimetableParserProvider(transport = transport)
            ),
            delayMs = {}
        )

        val outcome = coordinator.parse(
            image = sampleImage,
            config = ProviderSettingsConfig(
                primaryProvider = ParserProviderId.GROQ,
                groqApiKey = "gsk_primary_only",
                openRouterApiKey = ""
            )
        )

        assertTrue(outcome is ParserOutcome.Failure)
        val failure = outcome as ParserOutcome.Failure
        assertEquals(2, urlsCalled.size)
        assertTrue(urlsCalled.all { it == GroqTimetableParserProvider.ENDPOINT })
        assertTrue(failure.attempts.all { it.provider == ParserProviderId.GROQ })
    }

    @Test
    fun openRouter400_retriesOnceWithoutResponseFormat() = runTest {
        val capturedBodies = mutableListOf<String>()
        var callCount = 0
        val transport = TimetableHttpTransport { _, _, body ->
            callCount++
            capturedBodies += body
            if (callCount == 1) {
                TimetableHttpResponse(400, """{"error":{"message":"response_format not supported"}}""")
            } else {
                TimetableHttpResponse(
                    200,
                    """{"choices":[{"message":{"content":"```json\n{\"classes\":[{\"subjectName\":\"DBMS\",\"dayOfWeek\":5,\"startTime\":\"13:00\",\"endTime\":\"14:00\"}]}\n```"}}]}"""
                )
            }
        }

        val provider = OpenRouterTimetableParserProvider(transport = transport)
        val outcome = provider.parseTimetable(sampleImage, "sk-or-test")

        assertTrue(outcome is ParserOutcome.Success)
        assertEquals(2, capturedBodies.size)
        val firstJson = Json.parseToJsonElement(capturedBodies[0]).jsonObject
        val secondJson = Json.parseToJsonElement(capturedBodies[1]).jsonObject
        assertTrue(firstJson.containsKey("response_format"))
        assertFalse(secondJson.containsKey("response_format"))
    }
}
