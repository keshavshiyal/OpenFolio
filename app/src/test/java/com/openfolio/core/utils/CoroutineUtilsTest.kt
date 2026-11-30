package com.openfolio.core.utils

import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoroutineUtilsTest {

    @Test(expected = CancellationException::class)
    fun runSuspendCatchingRethrowsCancellationException() {
        runSuspendCatching {
            throw CancellationException("cancelled")
        }
    }

    @Test
    fun runSuspendCatchingWrapsRegularFailuresAndValues() {
        val success = runSuspendCatching { 42 }
        assertEquals(42, success.getOrNull())

        val failure = runSuspendCatching { throw IllegalStateException("boom") }
        assertTrue(failure.isFailure)
        assertEquals("boom", failure.exceptionOrNull()?.message)
    }
}
