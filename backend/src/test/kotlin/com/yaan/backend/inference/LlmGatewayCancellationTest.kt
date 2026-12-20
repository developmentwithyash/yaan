package com.yaan.backend.inference

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LlmGatewayCancellationTest {

    private class CancelFirstAdapter(
        override val config: ProviderConfig
    ) : LlmProviderAdapter {
        val firstChunkSent = CompletableDeferred<Unit>()
        private val calls = AtomicInteger(0)

        override fun isAvailable(): Boolean = true

        override fun streamCompletion(request: PromptRequest): Flow<TokenChunk> = flow {
            if (calls.incrementAndGet() == 1) {
                emit(
                    TokenChunk(
                        text = "partial",
                        isLast = false,
                        latencyMs = 0L,
                        providerUsed = config.name
                    )
                )
                firstChunkSent.complete(Unit)
                awaitCancellation()
            } else {
                emit(
                    TokenChunk(
                        text = "complete",
                        isLast = true,
                        latencyMs = 0L,
                        providerUsed = config.name
                    )
                )
            }
        }
    }

    @Test
    fun testClientCancellationDoesNotTripCircuitBreaker() = runBlocking {
        val primary = CancelFirstAdapter(GroqLlmAdapter.DEFAULT_GROQ_CONFIG)
        val fallback = MockLlmAdapter(FireworksLlmAdapter.DEFAULT_FIREWORKS_CONFIG)
        val gateway = DefaultLlmGateway(
            adapters = mapOf(
                "groq" to primary,
                "fireworks" to fallback
            ),
            primaryProviderId = "groq",
            fallbackProviderId = "fireworks",
            rateLimitPerMinute = 10,
            dailyTokenCapPerUser = 1000L,
            failureThreshold = 1,
            resetTimeoutMs = 60_000L
        )
        val request = PromptRequest(prompt = "Check notes")

        val job = launch {
            gateway.streamPrompt(
                request,
                clientId = "cancel_user",
                integrityToken = "VALID"
            ).collect { }
        }
        primary.firstChunkSent.await()
        job.cancelAndJoin()

        val chunks = gateway.streamPrompt(
            request,
            clientId = "cancel_user",
            integrityToken = "VALID"
        ).toList()

        assertTrue(chunks.isNotEmpty())
        assertEquals(GroqLlmAdapter.DEFAULT_GROQ_CONFIG.name, chunks.first().providerUsed)
        assertEquals("groq", gateway.auditLogs.last().providerId)
    }
}
