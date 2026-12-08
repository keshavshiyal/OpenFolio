package com.openfolio.core.data.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PdfPasswordStoreTest {

    @Test
    fun putCachesPreviewPasswordEvenAfterWorkManagerTakeConsumesHandoff() {
        val store = PdfPasswordStore()

        store.put("doc-1", "PAN1234F")

        assertEquals("PAN1234F", store.take("doc-1"))
        // Handoff copy is consumed once, while session preview copy stays available for reopening.
        assertNull(store.take("doc-1"))
        assertEquals("PAN1234F", store.getPreviewPassword("doc-1"))

        store.clear("doc-1")
        assertNull(store.getPreviewPassword("doc-1"))
    }

    @Test
    fun clearAllRemovesAllCachedPasswords() {
        val store = PdfPasswordStore()
        store.putPreviewPassword("doc-1", "secret-1")
        store.put("doc-2", "secret-2")

        store.clearAll()

        assertNull(store.getPreviewPassword("doc-1"))
        assertNull(store.getPreviewPassword("doc-2"))
        assertNull(store.take("doc-2"))
    }
}
