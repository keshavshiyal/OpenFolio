package com.openfolio.core.data.remote.ai

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenAiCompatibleAiProviderTest {

    @Test
    fun buildEndpointUrlAppendsChatCompletionsSuffixIdempotently() {
        assertEquals(
            "https://api.openai.com/v1/chat/completions",
            OpenAiCompatibleAiProvider(
                baseUrlProvider = { "https://api.openai.com/v1" },
                delayFn = {},
            ).buildEndpointUrl(),
        )
        assertEquals(
            "https://openrouter.ai/api/v1/chat/completions",
            OpenAiCompatibleAiProvider(
                baseUrlProvider = { "https://openrouter.ai/api/v1/chat/completions/" },
                delayFn = {},
            ).buildEndpointUrl(),
        )
    }

    @Test
    fun remoteEndpointRequiresNonBlankApiKey() = runBlocking {
        val provider = OpenAiCompatibleAiProvider(
            baseUrlProvider = { "https://api.openai.com/v1" },
            delayFn = {},
        )
        val result = provider.extractTransactionsWithContext(
            rawText = "Bought 10 AAPL @ 190",
            apiKey = "",
            documentId = "doc-remote",
        )
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is IllegalArgumentException)
    }

    @Test
    fun loopbackEndpointAllowsBlankApiKeyAndRetriesWithoutResponseFormatOn400() = runBlocking {
        val capturedBodies = mutableListOf<String>()
        val capturedAuth = mutableListOf<String>()
        var attempt = 0
        val provider = OpenAiCompatibleAiProvider(
            baseUrlProvider = { "http://127.0.0.1:8080/v1" },
            delayFn = {},
            httpPostFn = { endpoint, key, body ->
                assertEquals("http://127.0.0.1:8080/v1/chat/completions", endpoint)
                capturedAuth.add(key)
                capturedBodies.add(body)
                attempt++
                if (attempt == 1) {
                    AiHttpPostResult(400, """{"error":{"message":"response_format is unsupported"}}""")
                } else {
                    AiHttpPostResult(
                        200,
                        """
                        {
                          "choices": [
                            {
                              "finish_reason": "stop",
                              "message": {
                                "role": "assistant",
                                "content": "{\"transactions\":[{\"assetName\":\"VOO\",\"assetClass\":\"STOCK\",\"transactionType\":\"BUY\",\"quantity\":\"2\",\"price\":\"500\",\"netAmount\":\"1000\",\"currency\":\"USD\",\"tradeDate\":\"2026-01-15\",\"confidence\":95}]}"
                              }
                            }
                          ]
                        }
                        """.trimIndent(),
                    )
                }
            },
        )

        val result = provider.extractTransactionsWithContext(
            rawText = "Bought 2 VOO at 500 USD on 2026-01-15",
            apiKey = "",
            documentId = "doc-local-openai",
        )

        assertTrue(result.isSuccess)
        assertEquals(2, capturedBodies.size)
        assertTrue(capturedBodies[0].contains("response_format"))
        assertFalse(capturedBodies[1].contains("response_format"))
        assertEquals("", capturedAuth.first())
        val draft = result.getOrThrow().drafts.single()
        assertEquals("VOO", draft.assetName)
        assertEquals("USD", draft.currency)
    }

    @Test
    fun remoteCleartextHttpEndpointIsRejected() = runBlocking {
        val provider = OpenAiCompatibleAiProvider(
            baseUrlProvider = { "http://api.openai.com/v1" },
            delayFn = {},
        )
        val result = provider.extractTransactionsWithContext(
            rawText = "Bought 1 AAPL",
            apiKey = "sk-test-token",
            documentId = "doc-remote-http",
        )
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is IllegalArgumentException)
    }
}
