package com.openfolio.core.data.remote.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class GrokAiProviderTest {

    @Test
    fun buildChatCompletionRequestJsonUsesOpenAiCompatibleSchema() {
        val provider = GrokAiProvider()
        val raw = provider.buildChatCompletionRequestJson(
            modelName = "grok-4.3",
            systemPrompt = "system prompt",
            userPrompt = "user prompt",
        )
        val obj = JSONObject(raw)
        assertEquals("grok-4.3", obj.getString("model"))
        assertEquals(0.0, obj.getDouble("temperature"), 0.0001)
        assertEquals("json_object", obj.getJSONObject("response_format").getString("type"))
        val messages = obj.getJSONArray("messages")
        assertEquals(2, messages.length())
        assertEquals("system", messages.getJSONObject(0).getString("role"))
        assertEquals("system prompt", messages.getJSONObject(0).getString("content"))
        assertEquals("user", messages.getJSONObject(1).getString("role"))
        assertEquals("user prompt", messages.getJSONObject(1).getString("content"))
    }

    @Test
    fun parseChatCompletionResponseJsonExtractsTransactionsAndContext() {
        val provider = GrokAiProvider()
        val body = """
            {
              "choices": [
                {
                  "finish_reason": "stop",
                  "message": {
                    "role": "assistant",
                    "content": "{\"transactions\":[{\"assetName\":\"Infosys\",\"assetClass\":\"STOCK\",\"transactionType\":\"BUY\",\"quantity\":\"10\",\"price\":\"1500\",\"netAmount\":\"15000\",\"tradeDate\":\"2025-03-10\",\"ticker\":\"INFY\",\"broker\":\"Zerodha\",\"confidence\":96}],\"carryOverContext\":{\"activeBroker\":\"Zerodha\"}}"
                  }
                }
              ]
            }
        """.trimIndent()

        val parsed = provider.parseChatCompletionResponseJson(body, "doc-grok-1")
        assertFalse(parsed.wasTruncated)
        assertEquals(1, parsed.drafts.size)
        val draft = parsed.drafts.single()
        assertEquals("doc-grok-1", draft.documentId)
        assertEquals("Infosys", draft.assetName)
        assertEquals("BUY", draft.transactionType)
        assertEquals("10", draft.quantity)
        assertEquals("1500", draft.price)
        assertEquals("15000", draft.netAmount)
        assertEquals("INFY", draft.ticker)
        assertEquals("Zerodha", draft.broker)
        assertEquals(96, draft.confidence)
        assertEquals("Zerodha", parsed.carryOverContext.activeBroker)
    }

    @Test
    fun parseChatCompletionResponseJsonHandlesLengthTruncationAndSalvagesCompleteObjects() {
        val provider = GrokAiProvider()
        val partialContent = """{"transactions":[{"assetName":"TCS","assetClass":"STOCK","transactionType":"BUY","quantity":"5","price":"3800","netAmount":"19000","tradeDate":"2025-04-01","confidence":95},{"assetName":"WIPRO","""
        val body = JSONObject().put(
            "choices",
            org.json.JSONArray().put(
                JSONObject()
                    .put("finish_reason", "length")
                    .put("message", JSONObject().put("content", partialContent)),
            ),
        ).toString()

        val parsed = provider.parseChatCompletionResponseJson(body, "doc-trunc")
        assertTrue(parsed.wasTruncated)
        assertEquals(1, parsed.drafts.size)
        assertEquals("TCS", parsed.drafts.single().assetName)
    }

    @Test
    fun parseChatCompletionResponseJsonThrowsOnContentFilter() {
        val provider = GrokAiProvider()
        val body = """
            {
              "choices": [
                {
                  "finish_reason": "content_filter",
                  "message": { "content": "" }
                }
              ]
            }
        """.trimIndent()

        assertThrows(IllegalStateException::class.java) {
            provider.parseChatCompletionResponseJson(body, "doc-blocked")
        }
    }

    @Test
    fun extractTransactionsWithContextRetriesOn429AndRedactsPii() = runBlocking {
        var attempts = 0
        var capturedUrl = ""
        var capturedKey = ""
        var capturedRequest = ""

        val provider = GrokAiProvider(
            delayFn = { _ -> },
            httpPostFn = { url, apiKey, requestBody ->
                attempts++
                capturedUrl = url
                capturedKey = apiKey
                capturedRequest = requestBody
                if (attempts == 1) {
                    AiHttpPostResult(429, """{"error":{"message":"Rate limit exceeded","code":"rate_limit"}}""")
                } else {
                    AiHttpPostResult(
                        200,
                        """
                        {
                          "choices": [
                            {
                              "finish_reason": "stop",
                              "message": {
                                "content": "{\"transactions\":[{\"assetName\":\"Reliance Industries\",\"assetClass\":\"STOCK\",\"transactionType\":\"BUY\",\"quantity\":\"2\",\"price\":\"2500\",\"netAmount\":\"5000\",\"tradeDate\":\"2025-01-15\",\"confidence\":98}]}"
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
            rawText = "PAN: ABCDE1234F\n01-01-2025 BUY Reliance Industries 2 @ 2500 = 5000",
            apiKey = "xai-test-key",
            documentId = "doc-1",
            modelName = "grok-4.7",
        )

        assertTrue(result.isSuccess)
        assertEquals(2, attempts)
        assertEquals(GrokAiProvider.GROK_CHAT_COMPLETIONS_URL, capturedUrl)
        assertEquals("xai-test-key", capturedKey)
        assertFalse(capturedRequest.contains("ABCDE1234F"))
        assertTrue(capturedRequest.contains("\"model\":\"grok-4.7\""))
        assertEquals("Reliance Industries", result.getOrThrow().drafts.single().assetName)
    }

    @Test
    fun extractTransactionsWithContextDoesNotRetry401AndPropagatesCancellation() = runBlocking {
        var attempts = 0
        val provider = GrokAiProvider(
            delayFn = { _ -> },
            httpPostFn = { _, _, _ ->
                attempts++
                AiHttpPostResult(401, """{"error":{"message":"Invalid API key"}}""")
            },
        )

        val result = provider.extractTransactionsWithContext(
            rawText = "BUY TCS 1 @ 3500",
            apiKey = "xai-bad-key",
            documentId = "doc-401",
        )
        assertTrue(result.isFailure)
        assertEquals(1, attempts)
        assertTrue(result.exceptionOrNull()?.message?.contains("401") == true)

        val cancellingProvider = GrokAiProvider(
            delayFn = { _ -> },
            httpPostFn = { _, _, _ -> throw CancellationException("cancelled") },
        )
        var cancelled = false
        try {
            cancellingProvider.extractTransactionsWithContext("BUY TCS", "xai-key", "doc-c")
        } catch (_: CancellationException) {
            cancelled = true
        }
        assertTrue(cancelled)
    }

    @Test
    fun lookupAssetIdentifiersParsesStructuredMatchesAndRedactsPii() = runBlocking {
        var capturedRequest = ""
        val provider = GrokAiProvider(
            delayFn = { _ -> },
            httpPostFn = { _, _, body ->
                capturedRequest = body
                AiHttpPostResult(
                    200,
                    """
                    {
                      "choices": [
                        {
                          "finish_reason": "stop",
                          "message": {
                            "content": "{\"matches\":[{\"assetId\":\"c1\",\"ticker\":\"BTC\",\"coingeckoId\":\"bitcoin\",\"exchange\":\"COINGECKO\",\"confidence\":96}]}"
                          }
                        }
                      ]
                    }
                    """.trimIndent(),
                )
            },
        )

        val matches = provider.lookupAssetIdentifiers(
            assets = listOf(
                AiAssetLookupQuery(
                    assetId = "c1",
                    displayName = "Bitcoin Wallet PAN ABCDE1234F",
                    assetClass = "CRYPTO",
                    currency = "INR",
                ),
            ),
            apiKey = "xai-test-key",
        ).getOrThrow()

        assertFalse(capturedRequest.contains("ABCDE1234F"))
        val match = matches.single()
        assertEquals("c1", match.assetId)
        assertEquals("BTC", match.ticker)
        assertEquals("bitcoin", match.coingeckoId)
        assertEquals(96, match.confidence)
    }
}
