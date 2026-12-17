package com.hariom.attendancetracker.data.remote

import com.hariom.attendancetracker.data.local.ProviderSettingsConfig
import kotlin.random.Random
import kotlinx.coroutines.delay

/**
 * Orchestrates timetable parsing across the configured primary provider and optional OpenRouter fallback,
 * applying retry-with-backoff for transient errors and failing fast on non-retryable 4xx errors.
 */
class TimetableParserCoordinator(
    providers: List<TimetableParserProvider>,
    private val delayMs: suspend (Long) -> Unit = { delay(it) },
    private val jitterFractionProvider: () -> Double = { Random.nextDouble(-0.25, 0.25) }
) {
    private val providersById: Map<ParserProviderId, TimetableParserProvider> =
        providers.associateBy { it.id }

    suspend fun parse(
        image: PreparedImage,
        config: ProviderSettingsConfig
    ): ParserOutcome {
        val orderedProviders = buildProviderChain(config)
        val allAttempts = mutableListOf<ProviderAttemptError>()

        for ((providerId, apiKey) in orderedProviders) {
            val provider = providersById[providerId] ?: continue

            for (attemptIndex in 0 until MAX_ATTEMPTS_PER_PROVIDER) {
                when (val outcome = provider.parseTimetable(image = image, apiKey = apiKey)) {
                    is ParserOutcome.Success -> return outcome
                    is ParserOutcome.Failure -> {
                        val lastError = outcome.attempts.lastOrNull()
                        allAttempts += outcome.attempts

                        if (lastError == null || !lastError.isRetryable) {
                            // Section 8.3: Non-retryable errors (400, 401, 403, 404, etc.) fail immediately
                            // and do NOT burn retries or hide configuration/key errors behind fallback.
                            return ParserOutcome.Failure(allAttempts)
                        }

                        if (attemptIndex < MAX_ATTEMPTS_PER_PROVIDER - 1) {
                            val waitMillis = computeBackoffMillis(
                                attemptIndex = attemptIndex,
                                retryAfterMillis = lastError.retryAfterMillis
                            )
                            delayMs(waitMillis)
                        }
                    }
                }
            }
        }

        return ParserOutcome.Failure(allAttempts)
    }

    internal fun buildProviderChain(config: ProviderSettingsConfig): List<Pair<ParserProviderId, String>> {
        val chain = mutableListOf<Pair<ParserProviderId, String>>()
        val primary = config.primaryProvider
        val primaryKey = config.apiKeyFor(primary)
        chain += primary to primaryKey

        if (primary != ParserProviderId.OPENROUTER) {
            val openRouterKey = config.apiKeyFor(ParserProviderId.OPENROUTER)
            if (openRouterKey.isNotBlank()) {
                chain += ParserProviderId.OPENROUTER to openRouterKey
            }
        }
        return chain
    }

    private fun computeBackoffMillis(attemptIndex: Int, retryAfterMillis: Long?): Long {
        if (retryAfterMillis != null && retryAfterMillis > 0L) {
            return retryAfterMillis
        }
        val base = BASE_BACKOFF_MS.getOrElse(attemptIndex) { BASE_BACKOFF_MS.last() }
        val jitterFactor = 1.0 + jitterFractionProvider().coerceIn(-0.25, 0.25)
        return (base * jitterFactor).toLong().coerceAtLeast(100L)
    }

    companion object {
        const val MAX_ATTEMPTS_PER_PROVIDER = 2
        private val BASE_BACKOFF_MS = longArrayOf(1_500L, 3_000L)

        fun default(transport: TimetableHttpTransport = OkHttpTimetableTransport()): TimetableParserCoordinator =
            TimetableParserCoordinator(
                providers = listOf(
                    GroqTimetableParserProvider(transport = transport),
                    OpenRouterTimetableParserProvider(transport = transport),
                    GeminiTimetableParserProvider(transport = transport)
                )
            )
    }
}
