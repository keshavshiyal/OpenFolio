package com.openfolio.core.data.local

import com.openfolio.core.data.local.entity.DocumentEntity
import java.io.FileOutputStream
import java.security.MessageDigest
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CryptographicVaultAuditorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun testKey(): SecretKey =
        SecretKeySpec(ByteArray(32) { i -> (i + 7).toByte() }, "AES")

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    @Test
    fun verifiesEncryptedVaultDocumentMatchesSha256AndDetectsSidecar() = runBlocking {
        val crypto = LocalFileCrypto(keyProvider = ::testKey)
        val sidecarDir = tempFolder.newFolder("extracted_text")
        val textStore = ExtractedTextStore(sidecarDir, crypto)
        val auditor = CryptographicVaultAuditor(crypto, textStore)

        val rawBytes = "Zerodha Contract Note BUY INFY 10 @ 1600.00".toByteArray()
        val expectedHash = sha256(rawBytes)
        val encFile = tempFolder.newFile("contract.pdf.enc")
        crypto.encryptingOutputStream(FileOutputStream(encFile)).use { out ->
            out.write(rawBytes)
        }
        textStore.openWriter("doc-enc-1").use { writer ->
            textStore.writePage(writer, 1, "Contract Note")
        }

        val doc = DocumentEntity(
            id = "doc-enc-1",
            fileName = "contract.pdf",
            localPath = encFile.absolutePath,
            fileHash = expectedHash,
            fileSize = rawBytes.size.toLong(),
            importDate = 1_700_000_000_000L,
            extractedTextPath = textStore.fileFor("doc-enc-1").absolutePath,
        )

        val result = auditor.verifyDocument(doc)
        assertEquals(VaultAuditStatus.VERIFIED_INTACT, result.status)
        assertEquals(expectedHash, result.computedSha256)
        assertTrue(result.isEncryptedAtRest)
        assertTrue(result.hasSidecarText)
    }

    @Test
    fun detectsHashMismatchMissingFileAndManualEntries() = runBlocking {
        val crypto = LocalFileCrypto(keyProvider = ::testKey)
        val textStore = ExtractedTextStore(tempFolder.newFolder("extracted_text"), crypto)
        val auditor = CryptographicVaultAuditor(crypto, textStore)

        val plainBytes = "Statement text".toByteArray()
        val encFile = tempFolder.newFile("tampered.pdf.enc")
        crypto.encryptingOutputStream(FileOutputStream(encFile)).use { out ->
            out.write(plainBytes)
        }

        val mismatchResult = auditor.verifyDocument(
            DocumentEntity(
                id = "doc-bad",
                fileName = "tampered.pdf",
                localPath = encFile.absolutePath,
                fileHash = "0000deadbeef",
                fileSize = plainBytes.size.toLong(),
                importDate = 1_700_000_000_000L,
            ),
        )
        assertEquals(VaultAuditStatus.ENCRYPTED_HASH_MISMATCH, mismatchResult.status)
        assertTrue(mismatchResult.isEncryptedAtRest)

        val missingResult = auditor.verifyDocument(
            DocumentEntity(
                id = "doc-missing",
                fileName = "gone.pdf",
                localPath = "${tempFolder.root.absolutePath}/does-not-exist.pdf.enc",
                fileHash = "abc",
                fileSize = 10L,
                importDate = 1_700_000_000_000L,
            ),
        )
        assertEquals(VaultAuditStatus.FILE_MISSING, missingResult.status)
        assertFalse(missingResult.isEncryptedAtRest)

        val manualResult = auditor.verifyDocument(
            DocumentEntity(
                id = "manual_123",
                fileName = "Manual Entry",
                localPath = "",
                fileHash = "manual_abc",
                fileSize = 0L,
                importDate = 1_700_000_000_000L,
            ),
        )
        assertEquals(VaultAuditStatus.MANUAL_ENTRY, manualResult.status)
    }
}
