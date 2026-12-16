package com.hariom.attendancetracker.data.remote

import java.io.IOException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiTimetableScannerServiceTest {

    @Test
    fun extractTimetable_imagePayload_sendsStructuredSchemaAndParsesSteps() = runTest {
        var capturedUrl = ""
        var capturedHeaders = emptyMap<String, String>()
        var capturedBody = ""

        val service = GeminiTimetableScannerService(
            transport = GeminiHttpTransport { url, headers, body ->
                capturedUrl = url
                capturedHeaders = headers
                capturedBody = body
                HttpResponse(
                    statusCode = 200,
                    body = """
                        {
                          "id": "int_abc",
                          "status": "completed",
                          "steps": [
                            {
                              "type": "model_output",
                              "content": [
                                {
                                  "type": "text",
                                  "text": "{\"classes\":[{\"subjectName\":\"Linear Algebra\",\"dayOfWeek\":1,\"startTime\":\"9:00\",\"endTime\":\"10:00\"}]}"
                                }
                              ]
                            }
                          ]
                        }
                    """.trimIndent()
                )
            }
        )

        val slots = service.extractTimetable(
            file = TimetableFilePayload(
                displayName = "schedule.png",
                mimeType = "image/png",
                bytes = byteArrayOf(1, 2, 3, 4)
            ),
            apiKey = "test-api-key"
        )

        assertEquals(GeminiTimetableScannerService.INTERACTIONS_ENDPOINT, capturedUrl)
        assertEquals("test-api-key", capturedHeaders["x-goog-api-key"])
        assertEquals(GeminiTimetableScannerService.API_REVISION, capturedHeaders["Api-Revision"])

        val requestJson = Json.parseToJsonElement(capturedBody).jsonObject
        val inputArray = requestJson["input"]!!.jsonArray
        assertEquals("image", inputArray[1].jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals("image/png", inputArray[1].jsonObject["mime_type"]!!.jsonPrimitive.content)

        val responseFormat = requestJson["response_format"]!!.jsonObject
        assertEquals("application/json", responseFormat["mime_type"]!!.jsonPrimitive.content)
        val itemProps = responseFormat["schema"]!!
            .jsonObject["properties"]!!
            .jsonObject["classes"]!!
            .jsonObject["items"]!!
            .jsonObject["properties"]!!
            .jsonObject
        assertTrue(itemProps.containsKey("subjectName"))
        assertTrue(itemProps.containsKey("dayOfWeek"))
        assertTrue(itemProps.containsKey("startTime"))
        assertTrue(itemProps.containsKey("endTime"))

        assertEquals(1, slots.size)
        assertEquals("Linear Algebra", slots[0].subjectName)
        assertEquals(1, slots[0].dayOfWeek)
        assertEquals("09:00", slots[0].startTime)
        assertEquals("10:00", slots[0].endTime)
    }

    @Test
    fun extractTimetable_pdfPayload_usesDocumentInputType() = runTest {
        var capturedBody = ""
        val service = GeminiTimetableScannerService(
            transport = GeminiHttpTransport { _, _, body ->
                capturedBody = body
                HttpResponse(
                    statusCode = 200,
                    body = """
                        {
                          "steps": [
                            {
                              "type": "model_output",
                              "content": [
                                {
                                  "type": "text",
                                  "text": "{\"classes\":[{\"subjectName\":\"DBMS\",\"dayOfWeek\":3,\"startTime\":\"14:00\",\"endTime\":\"15:30\"}]}"
                                }
                              ]
                            }
                          ]
                        }
                    """.trimIndent()
                )
            }
        )

        val slots = service.extractTimetable(
            file = TimetableFilePayload(
                displayName = "timetable.pdf",
                mimeType = "application/pdf",
                bytes = "%PDF-1.4".toByteArray()
            ),
            apiKey = "test-api-key"
        )

        val requestJson = Json.parseToJsonElement(capturedBody).jsonObject
        val mediaPart = requestJson["input"]!!.jsonArray[1].jsonObject
        assertEquals("document", mediaPart["type"]!!.jsonPrimitive.content)
        assertEquals("application/pdf", mediaPart["mime_type"]!!.jsonPrimitive.content)
        assertEquals(1, slots.size)
        assertEquals("DBMS", slots[0].subjectName)
        assertEquals(3, slots[0].dayOfWeek)
    }

    @Test(expected = IOException::class)
    fun extractTimetable_non2xxResponse_throwsIOException() = runTest {
        val service = GeminiTimetableScannerService(
            transport = GeminiHttpTransport { _, _, _ ->
                HttpResponse(
                    statusCode = 401,
                    body = """{"error":{"message":"API key not valid."}}"""
                )
            }
        )

        service.extractTimetable(
            file = TimetableFilePayload("t.jpg", "image/jpeg", byteArrayOf(1, 2)),
            apiKey = "bad-key"
        )
    }
}
