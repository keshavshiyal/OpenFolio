package com.openfolio.feature.security

import androidx.compose.runtime.staticCompositionLocalOf
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Coordinates App Lock session state across configuration changes (portrait <-> landscape) and
 * temporarily suppresses background locking while Android system pickers or share sheets are active.
 */
@Singleton
class AppLockSessionGuard(
    private val nowMillisProvider: () -> Long,
) {
    @Inject
    constructor() : this(nowMillisProvider = { System.currentTimeMillis() })

    data class VaultSessionState(
        val isVaultUnlocked: Boolean = false,
        val hasUnlockedOnce: Boolean = false,
        val wasBackgrounded: Boolean = false,
        val biometricPromptActive: Boolean = false,
        val biometricError: String? = null,
    )

    private val _vaultSessionState = MutableStateFlow(VaultSessionState())
    val vaultSessionState: StateFlow<VaultSessionState> = _vaultSessionState.asStateFlow()

    private var externalFlowStartedAtMillis: Long? = null
    private var completedGraceUntilMillis: Long? = null

    fun markUnlocked() {
        _vaultSessionState.update {
            it.copy(
                isVaultUnlocked = true,
                hasUnlockedOnce = true,
                wasBackgrounded = false,
                biometricError = null,
            )
        }
    }

    fun markBackgrounded() {
        _vaultSessionState.update { it.copy(wasBackgrounded = true) }
    }

    fun onActivityStarted(appLockEnabled: Boolean) {
        if (!appLockEnabled) return
        val state = _vaultSessionState.value
        if (state.wasBackgrounded &&
            !state.biometricPromptActive &&
            !shouldSuppressLock()
        ) {
            _vaultSessionState.update {
                it.copy(
                    wasBackgrounded = false,
                    isVaultUnlocked = false,
                )
            }
        } else {
            _vaultSessionState.update { it.copy(wasBackgrounded = false) }
        }
    }

    fun setBiometricPromptActive(active: Boolean) {
        _vaultSessionState.update { it.copy(biometricPromptActive = active) }
    }

    fun setBiometricError(error: String?) {
        _vaultSessionState.update { it.copy(biometricError = error) }
    }

    fun beginExternalFlow() {
        externalFlowStartedAtMillis = nowMillisProvider()
        completedGraceUntilMillis = null
    }

    fun onExternalFlowCompleted() {
        if (externalFlowStartedAtMillis != null) {
            externalFlowStartedAtMillis = null
            completedGraceUntilMillis = nowMillisProvider() + COMPLETION_GRACE_WINDOW_MS
        }
    }

    fun onActivityResumed() {
        val graceUntil = completedGraceUntilMillis ?: return
        if (nowMillisProvider() >= graceUntil) {
            completedGraceUntilMillis = null
        }
    }

    fun clear() {
        externalFlowStartedAtMillis = null
        completedGraceUntilMillis = null
    }

    fun shouldSuppressLock(): Boolean {
        val now = nowMillisProvider()
        val startedAt = externalFlowStartedAtMillis
        if (startedAt != null) {
            if (now - startedAt <= EXTERNAL_FLOW_TIMEOUT_MS) {
                return true
            }
            externalFlowStartedAtMillis = null
        }
        val graceUntil = completedGraceUntilMillis
        if (graceUntil != null) {
            if (now <= graceUntil) {
                return true
            }
            completedGraceUntilMillis = null
        }
        return false
    }

    companion object {
        const val EXTERNAL_FLOW_TIMEOUT_MS: Long = 5L * 60L * 1000L // 5 minutes
        const val COMPLETION_GRACE_WINDOW_MS: Long = 1_500L
    }
}

val LocalAppLockSessionGuard = staticCompositionLocalOf<AppLockSessionGuard?> { null }
