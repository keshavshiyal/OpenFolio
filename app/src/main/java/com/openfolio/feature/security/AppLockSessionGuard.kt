package com.openfolio.feature.security

import androidx.compose.runtime.staticCompositionLocalOf
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Coordinates App Lock lifecycle suppression while Android system pickers or share sheets are
 * active (`CreateDocument`, `OpenDocument`, `ACTION_SEND` chooser) so returning a URI to the
 * caller does not lock the vault and tear down active export/backup state.
 */
@Singleton
class AppLockSessionGuard(
    private val nowMillisProvider: () -> Long,
) {
    @Inject
    constructor() : this(nowMillisProvider = { System.currentTimeMillis() })

    private var externalFlowStartedAtMillis: Long? = null
    private var completedGraceUntilMillis: Long? = null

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
