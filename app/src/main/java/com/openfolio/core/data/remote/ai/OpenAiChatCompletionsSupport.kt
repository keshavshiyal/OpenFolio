package com.openfolio.core.data.remote.ai

import java.net.InetAddress
import java.net.URI
import java.util.Locale
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Shared OpenAI-compatible Chat Completions request/response codec and URL safety helpers
 * used by [GrokAiProvider], [OpenAiCompatibleAiProvider], and [OllamaAiProvider].
 */
internal object OpenAiChatCompletionsSupport {
    private const val MAX_OUTPUT_TOKENS = 32_768
    private const val FINISH_REASON_STOP = "stop"
    private const val FINISH_REASON_LENGTH = "length"
    private const val FINISH_REASON_CONTENT_FILTER = "content_filter"

    fun buildChatCompletionRequestJson(
        modelName: String,
        systemPrompt: String,
        userPrompt: String,
        includeJsonResponseFormat: Boolean = true,
    ): String {
        val messages = JSONArray()
            .put(
                JSONObject()
                    .put("role", "system")
                    .put("content", systemPrompt),
            )
            .put(
                JSONObject()
                    .put("role", "user")
                    .put("content", userPrompt),
            )

        return JSONObject().apply {
            put("model", modelName)
            put("messages", messages)
            put("temperature", 0.0)
            put("max_tokens", MAX_OUTPUT_TOKENS)
            if (includeJsonResponseFormat) {
                put("response_format", JSONObject().put("type", "json_object"))
            }
        }.toString()
    }

    fun extractChatCompletionContent(
        responseBody: String,
        providerLabel: String,
    ): Pair<String, String> {
        val root = JSONObject(responseBody)
        val choices = root.optJSONArray("choices")
        if (choices == null || choices.length() == 0) {
            throw IllegalStateException("$providerLabel API returned no completion choices.")
        }
        val choice = choices.optJSONObject(0)
            ?: throw IllegalStateException("$providerLabel API returned an invalid choice object.")
        val finishReason = choice.optString("finish_reason", "").trim().lowercase(Locale.ROOT)
        val messageObj = choice.optJSONObject("message")
        val content = extractMessageContent(messageObj)

        if (finishReason == FINISH_REASON_CONTENT_FILTER) {
            throw IllegalStateException("Content generation blocked by $providerLabel safety filter.")
        }
        return content to finishReason
    }

    fun parseChatCompletionResponseJson(
        responseBody: String,
        documentId: String,
        providerLabel: String,
    ): ParsedAiResponse {
        val (content, finishReason) = extractChatCompletionContent(responseBody, providerLabel)

        if (finishReason == FINISH_REASON_LENGTH) {
            if (content.isBlank()) {
                return ParsedAiResponse(drafts = emptyList(), wasTruncated = true)
            }
            return try {
                AiExtractionCodec.parseJsonResponseWithMetadata(content, documentId).copy(wasTruncated = true)
            } catch (_: JSONException) {
                ParsedAiResponse(drafts = emptyList(), wasTruncated = true)
            }
        }

        if (content.isBlank()) {
            if (finishReason.isNotBlank() && finishReason != FINISH_REASON_STOP) {
                throw IllegalStateException("$providerLabel generation stopped unexpectedly. Reason: $finishReason")
            }
            return ParsedAiResponse(drafts = emptyList(), wasTruncated = false)
        }

        return AiExtractionCodec.parseJsonResponseWithMetadata(content, documentId)
    }

    fun extractMessageContent(messageObj: JSONObject?): String {
        if (messageObj == null) return ""
        val raw = messageObj.opt("content")
        return when (raw) {
            is String -> raw.trim()
            is JSONArray -> buildString {
                for (i in 0 until raw.length()) {
                    val part = raw.optJSONObject(i) ?: continue
                    val text = part.optString("text", "")
                    if (text.isNotEmpty()) append(text)
                }
            }.trim()
            else -> ""
        }
    }

    fun parseHttpErrorMessage(
        statusCode: Int,
        responseBody: String,
        providerLabel: String,
    ): String {
        val trimmed = responseBody.trim()
        if (trimmed.isNotEmpty()) {
            val parsed = runCatching {
                val root = JSONObject(trimmed)
                val errorVal = root.opt("error")
                when (errorVal) {
                    is JSONObject -> {
                        val code = errorVal.optString("code", "").trim()
                        val msg = errorVal.optString("message", "").trim()
                        when {
                            code.isNotEmpty() && msg.isNotEmpty() -> "HTTP $statusCode ($code): $msg"
                            msg.isNotEmpty() -> "HTTP $statusCode: $msg"
                            else -> null
                        }
                    }
                    is String -> {
                        val code = root.optString("code", "").trim()
                        val msg = errorVal.trim()
                        when {
                            code.isNotEmpty() && msg.isNotEmpty() -> "HTTP $statusCode ($code): $msg"
                            msg.isNotEmpty() -> "HTTP $statusCode: $msg"
                            else -> null
                        }
                    }
                    else -> root.optString("message", "").trim().takeIf { it.isNotEmpty() }
                        ?.let { "HTTP $statusCode: $it" }
                }
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return "HTTP $statusCode from $providerLabel API"
    }

    fun normalizeEndpointUrl(
        rawBaseUrl: String,
        expectedSuffix: String,
        defaultUrl: String,
    ): String {
        val candidate = rawBaseUrl.trim().ifBlank { defaultUrl }.trimEnd('/')
        val uri = runCatching { URI(candidate) }.getOrNull()
            ?: throw IllegalArgumentException("Invalid AI endpoint URL.")
        val scheme = uri.scheme?.lowercase(Locale.ROOT).orEmpty()
        require(scheme == "https" || scheme == "http") {
            "AI endpoint must use https:// or http://."
        }
        require(!uri.host.isNullOrBlank()) {
            "AI endpoint URL must include a valid host."
        }
        require(scheme == "https" || isLocalOrLoopbackUrl(candidate)) {
            "Remote AI endpoints must use https:// (plain http:// is allowed only for local/loopback servers)."
        }
        return if (candidate.endsWith(expectedSuffix, ignoreCase = true)) {
            candidate
        } else {
            "$candidate$expectedSuffix"
        }
    }

    fun isLocalOrLoopbackUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) return false
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
        val host = uri.host?.lowercase(Locale.ROOT) ?: return false
        if (host == "localhost" || host == "127.0.0.1" || host == "::1" || host == "10.0.2.2") {
            return true
        }
        if (host.endsWith(".local")) return true
        return runCatching {
            val addr = InetAddress.getByName(host)
            addr.isLoopbackAddress || addr.isSiteLocalAddress || addr.isLinkLocalAddress
        }.getOrDefault(false)
    }
}
