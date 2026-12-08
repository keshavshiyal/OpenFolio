package com.openfolio.core.data.local

import java.util.Arrays
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Transient, memory-only handoff and session preview cache for PDF unlock passwords.
 * Passwords are never persisted to disk, WorkManager Data, or logs, and are zeroed upon removal.
 */
@Singleton
class PdfPasswordStore @Inject constructor() {
    private val passwords = ConcurrentHashMap<String, CharArray>()
    private val previewPasswords = ConcurrentHashMap<String, CharArray>()

    fun put(documentId: String, password: String) {
        if (password.isBlank()) return
        val previous = passwords.put(documentId, password.toCharArray())
        previous?.let { Arrays.fill(it, '\u0000') }
        putPreviewPassword(documentId, password)
    }

    fun take(documentId: String): String? {
        val chars = passwords.remove(documentId) ?: return null
        return try {
            String(chars)
        } finally {
            Arrays.fill(chars, '\u0000')
        }
    }

    fun putPreviewPassword(documentId: String, password: String) {
        if (password.isBlank()) return
        val previous = previewPasswords.put(documentId, password.toCharArray())
        previous?.let { Arrays.fill(it, '\u0000') }
    }

    fun getPreviewPassword(documentId: String): String? {
        val chars = previewPasswords[documentId] ?: return null
        return String(chars)
    }

    fun clear(documentId: String) {
        passwords.remove(documentId)?.let { Arrays.fill(it, '\u0000') }
        previewPasswords.remove(documentId)?.let { Arrays.fill(it, '\u0000') }
    }

    fun clearAll() {
        passwords.keys.toList().forEach { key ->
            passwords.remove(key)?.let { Arrays.fill(it, '\u0000') }
        }
        previewPasswords.keys.toList().forEach { key ->
            previewPasswords.remove(key)?.let { Arrays.fill(it, '\u0000') }
        }
    }
}
