package com.openfolio.core.data.remote.ai

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OllamaAiProviderTest {

    @Test
    fun buildEndpointUrlAppendsOllamaApiChatSuffix() {
        val provider = OllamaAiProvider(
            baseUrlProvider = { "http://127.0.0.1:11434" },
            delayFn = {},
        )
        assertEquals("http://127.0.0.1:11434/api/chat", provider.buildEndpointUrl())
    }

    @Test
    fun buildOllamaChatRequestJsonConfiguresNonStreamingJsonOutput() {
        val provider = OllamaAiProvider(
            baseUrlProvider = { "http://127.0.0.1:11434" },
            delayFn = {},
        )
        val raw = provider.buildOllamaChatRequestJson(
            modelName = "llama3.1:8b",
            systemPrompt = "sys",
            userPrompt = "usr",
        )
        val json = JSONObject(raw)
        assertEquals("llama3.1:8b", json.getString("model"))
        assertFalse(json.getBoolean("stream"))
        assertEquals("json", json.getString("format"))
        assertEquals(0.0, json.getJSONObject("options").getDouble("temperature"), 0.0001)
    }

    @Test
    fun parseOllamaResponseJsonParsesNativeMessageAndLengthTruncation() {
        val provider = OllamaAiProvider(
            baseUrlProvider = { "http://127.0.0.1:11434" },
            delayFn = {},
        )
        val okBody = """
            {
              "done": true,
              "done_reason": "stop",
              "message": {
                "role": "assistant",
                "content": "{\"transactions\":[{\"assetName\":\"TCS\",\"assetClass\":\"STOCK\",\"transactionType\":\"BUY\",\"quantity\":\"4\",\"price\":\"4000\",\"netAmount\":\"16000\",\"tradeDate\":\"2026-02-01\",\"confidence\":91}]}"
              }
            }
        """.trimIndent()

        val parsed = provider.parseOllamaResponseJson(okBody, "doc-ollama-1")
        assertFalse(parsed.wasTruncated)
        assertEquals(1, parsed.drafts.size)
        assertEquals("TCS", parsed.drafts.single().assetName)

        val truncBody = """
            {
              "done": true,
              "done_reason": "length",
              "message": { "role": "assistant", "content": "{\"transactions\":[]" }
            }
        """.trimIndent()
        val truncated = provider.parseOllamaResponseJson(truncBody, "doc-ollama-2")
        assertTrue(truncated.wasTruncated)
        assertTrue(truncated.drafts.isEmpty())
    }

    @Test
    fun extractTransactionsSucceedsOfflineWithoutApiKey() = runBlocking {
        val provider = OllamaAiProvider(
            baseUrlProvider = { "http://10.0.2.2:11434" },
            delayFn = {},
            httpPostFn = { endpoint, key, _ ->
                assertEquals("http://10.0.2.2:11434/api/chat", endpoint)
                assertEquals("", key)
                AiHttpPostResult(
                    200,
                    """
                    {
                      "done_reason": "stop",
                      "message": {
                        "role": "assistant",
                        "content": "{\"transactions\":[{\"assetName\":\"HDFC Bank\",\"assetClass\":\"STOCK\",\"transactionType\":\"BUY\",\"quantity\":\"10\",\"price\":\"1700\",\"netAmount\":\"17000\",\"tradeDate\":\"2026-02-10\",\"confidence\":94}]}"
                      }
                    }
                    """.trimIndent(),
                )
            },
        )

        val result = provider.extractTransactionsWithContext(
            rawText = "Bought 10 HDFC Bank at 1700",
            apiKey = "",
            documentId = "doc-ollama-offline",
        )
        assertTrue(result.isSuccess)
        assertEquals("HDFC Bank", result.getOrThrow().drafts.single().assetName)
    }
}
