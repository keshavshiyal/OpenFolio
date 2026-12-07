package com.openfolio.core.data.remote.ai

enum class AiProviderType(
    val displayName: String,
    val shortLabel: String,
) {
    GEMINI(
        displayName = "Google Gemini",
        shortLabel = "Gemini",
    ),
    GROK(
        displayName = "xAI Grok",
        shortLabel = "Grok",
    ),
    OPENAI_COMPATIBLE(
        displayName = "OpenAI-Compatible",
        shortLabel = "OpenAI",
    ),
    OLLAMA(
        displayName = "Ollama (Local)",
        shortLabel = "Ollama",
    ),
}
