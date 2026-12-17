package com.hariom.attendancetracker.data.remote

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/**
 * HTTP response returned by [TimetableHttpTransport].
 */
data class TimetableHttpResponse(
    val statusCode: Int,
    val body: String,
    val retryAfterHeader: String? = null
)

/**
 * Minimal HTTP POST abstraction so provider implementations can be unit-tested cleanly.
 */
fun interface TimetableHttpTransport {
    suspend fun postJson(
        url: String,
        headers: Map<String, String>,
        body: String
    ): TimetableHttpResponse
}

/**
 * OkHttp-backed [TimetableHttpTransport] with strict timeouts, cancellable in-flight calls,
 * and no unredacted header logging.
 */
class OkHttpTimetableTransport(
    private val client: OkHttpClient = defaultOkHttpClient()
) : TimetableHttpTransport {

    override suspend fun postJson(
        url: String,
        headers: Map<String, String>,
        body: String
    ): TimetableHttpResponse = withContext(Dispatchers.IO) {
        val requestBuilder = Request.Builder()
            .url(url)
            .post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
        headers.forEach { (name, value) -> requestBuilder.addHeader(name, value) }

        val call = client.newCall(requestBuilder.build())
        suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation {
                call.cancel()
            }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) {
                        continuation.resumeWithException(e)
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { res ->
                        val responseBody = runCatching { res.body?.string().orEmpty() }
                            .getOrDefault("")
                        if (continuation.isActive) {
                            continuation.resume(
                                TimetableHttpResponse(
                                    statusCode = res.code,
                                    body = responseBody,
                                    retryAfterHeader = res.header("Retry-After")
                                )
                            )
                        }
                    }
                }
            })
        }
    }

    companion object {
        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .callTimeout(120, TimeUnit.SECONDS)
            .build()
    }
}
