package com.openfolio.core.data.repository

import com.openfolio.core.data.local.DatabasePassphraseProviderTest.InMemorySharedPreferences
import com.openfolio.core.data.remote.ai.AiProviderType
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsRepositoryV1Test {

    private fun testKey(seed: Byte = 0x55): SecretKey =
        SecretKeySpec(ByteArray(32) { i -> (seed.toInt() + i).toByte() }, "AES")

    private fun createRepo(): SettingsRepository = SettingsRepository(
        securePrefs = InMemorySharedPreferences(),
        uiPrefs = InMemorySharedPreferences(),
        legacyFallbackPrefs = null,
        keyProvider = ::testKey,
    )

    @Test
    fun vaultPinIsHashedWithSaltAndVerifiesCorrectly() = runBlocking {
        val securePrefs = InMemorySharedPreferences()
        val uiPrefs = InMemorySharedPreferences()
        val repo = SettingsRepository(
            securePrefs = securePrefs,
            uiPrefs = uiPrefs,
            legacyFallbackPrefs = null,
            keyProvider = ::testKey,
        )

        assertFalse(repo.hasVaultPin())
        repo.setVaultPin("2580")
        assertTrue(repo.hasVaultPin())
        assertTrue(repo.verifyVaultPin("2580"))
        assertFalse(repo.verifyVaultPin("0000"))
        assertTrue(securePrefs.all.values.none { it.toString().contains("2580") })

        repo.clearVaultPin()
        assertFalse(repo.hasVaultPin())
        assertFalse(repo.verifyVaultPin("2580"))
    }

    @Test
    fun localOnlyModeAndAppLockAndProviderConfigsRoundTripAndWipeCleanly() = runBlocking {
        val repo = createRepo()

        repo.setAiProviderType(AiProviderType.OPENAI_COMPATIBLE)
        repo.setOpenAiBaseUrl("https://api.example.com/v1")
        repo.setOpenAiApiKey("sk-test-openai-secret")
        repo.setOpenAiModelName("gpt-4o")
        repo.setOllamaBaseUrl("http://127.0.0.1:11434")
        repo.setOllamaModelName("llama3.2:latest")
        repo.setLocalOnlyMode(true)
        repo.setAppLockEnabled(true)
        repo.setAllowScreenshots(true)
        repo.setOnboardingCompleted(true)
        repo.setVaultPin("1357")

        assertEquals(AiProviderType.OPENAI_COMPATIBLE, repo.getAiProviderType())
        assertEquals("https://api.example.com/v1", repo.getOpenAiBaseUrl())
        assertEquals("sk-test-openai-secret", repo.getOpenAiApiKey())
        assertEquals("gpt-4o", repo.getOpenAiModelName())
        assertEquals("http://127.0.0.1:11434", repo.getOllamaBaseUrl())
        assertEquals("llama3.2:latest", repo.getOllamaModelName())
        assertTrue(repo.getLocalOnlyMode())
        assertTrue(repo.appLockEnabledFlow.value)
        assertTrue(repo.allowScreenshotsFlow.value)
        assertTrue(repo.getAllowScreenshots())
        assertTrue(repo.getOnboardingCompleted())
        assertFalse(repo.isActiveAiProviderConfigured()) // Blocked when localOnlyMode = true with remote OpenAI!

        repo.setAiProviderType(AiProviderType.OLLAMA)
        assertTrue(repo.isActiveAiProviderConfigured()) // Loopback Ollama allowed offline!

        repo.wipeAllSettings()
        assertEquals(AiProviderType.GEMINI, repo.getAiProviderType())
        assertFalse(repo.getLocalOnlyMode())
        assertFalse(repo.appLockEnabledFlow.value)
        assertFalse(repo.allowScreenshotsFlow.value)
        assertFalse(repo.hasVaultPin())
        assertFalse(repo.getOnboardingCompleted())
        assertEquals("", repo.getOpenAiApiKey())
    }
}
