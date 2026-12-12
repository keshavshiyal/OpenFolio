package com.openfolio.feature.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockSessionGuardTest {

    @Test
    fun suppressesLockDuringExternalPickerAndShortCompletionGraceWindow() {
        var now = 1_000_000L
        val guard = AppLockSessionGuard(nowMillisProvider = { now })

        assertFalse(guard.shouldSuppressLock())

        guard.beginExternalFlow()
        assertTrue(guard.shouldSuppressLock())

        // Still inside picker after 30 seconds
        now += 30_000L
        assertTrue(guard.shouldSuppressLock())

        // User finishes picker -> short grace window remains active for ON_START/ON_RESUME
        guard.onExternalFlowCompleted()
        now += 500L
        assertTrue(guard.shouldSuppressLock())

        // After grace window passes, Activity resume clears suppression
        now += AppLockSessionGuard.COMPLETION_GRACE_WINDOW_MS
        guard.onActivityResumed()
        assertFalse(guard.shouldSuppressLock())
    }

    @Test
    fun expiresSuppressionAfterTimeoutIfExternalFlowWasAbandoned() {
        var now = 10_000L
        val guard = AppLockSessionGuard(nowMillisProvider = { now })

        guard.beginExternalFlow()
        assertTrue(guard.shouldSuppressLock())

        now += AppLockSessionGuard.EXTERNAL_FLOW_TIMEOUT_MS + 1L
        assertFalse(guard.shouldSuppressLock())
    }

    @Test
    fun vaultSessionStaysUnlockedAcrossRotationAndLocksOnlyAfterBackgrounding() {
        val guard = AppLockSessionGuard()
        assertFalse(guard.vaultSessionState.value.isVaultUnlocked)

        guard.markUnlocked()
        assertTrue(guard.vaultSessionState.value.isVaultUnlocked)
        assertTrue(guard.vaultSessionState.value.hasUnlockedOnce)

        // Configuration change restarts activity WITHOUT markBackgrounded() -> stays unlocked
        guard.onActivityStarted(appLockEnabled = true)
        assertTrue(guard.vaultSessionState.value.isVaultUnlocked)

        // Real backgrounding triggers markBackgrounded() -> next ON_START locks vault
        guard.markBackgrounded()
        guard.onActivityStarted(appLockEnabled = true)
        assertFalse(guard.vaultSessionState.value.isVaultUnlocked)
    }
}
