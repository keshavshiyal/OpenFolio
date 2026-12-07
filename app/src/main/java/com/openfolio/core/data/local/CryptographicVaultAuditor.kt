package com.openfolio.core.data.local

import com.openfolio.core.data.local.entity.DocumentEntity
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class VaultAuditStatus {
    VERIFIED_INTACT,
    ENCRYPTED_HASH_MISMATCH,
    FILE_MISSING,
    MANUAL_ENTRY,
}

data class DocumentVaultAuditResult(
    val documentId: String,
    val status: VaultAuditStatus,
    val computedSha256: String?,
    val isEncryptedAtRest: Boolean,
    val hasSidecarText: Boolean,
    val checkedAtMillis: Long = System.currentTimeMillis(),
)

/**
 * Performs cryptographic integrity verification on encrypted Vault documents by decrypting
 * stored files via [LocalFileCrypto] in streaming chunks and checking SHA-256 against [DocumentEntity.fileHash].
 */
@Singleton
class CryptographicVaultAuditor @Inject constructor(
    private val fileCrypto: LocalFileCrypto,
    private val extractedTextStore: ExtractedTextStore,
) {
    suspend fun verifyDocument(document: DocumentEntity): DocumentVaultAuditResult = withContext(Dispatchers.IO) {
        val isManual = document.id.startsWith("manual_") ||
            document.fileHash.startsWith("manual_") ||
            document.localPath.isBlank()
        if (isManual) {
            return@withContext DocumentVaultAuditResult(
                documentId = document.id,
                status = VaultAuditStatus.MANUAL_ENTRY,
                computedSha256 = null,
                isEncryptedAtRest = false,
                hasSidecarText = false,
            )
        }

        val file = File(document.localPath)
        if (!file.exists() || !file.canRead()) {
            return@withContext DocumentVaultAuditResult(
                documentId = document.id,
                status = VaultAuditStatus.FILE_MISSING,
                computedSha256 = null,
                isEncryptedAtRest = false,
                hasSidecarText = false,
            )
        }

        val isEncrypted = runCatching { fileCrypto.isEncrypted(file) }.getOrDefault(false)
        val hasSidecar = runCatching {
            !document.extractedTextPath.isNullOrBlank() && extractedTextStore.hasText(document.id)
        }.getOrDefault(false)

        val computedHash = runCatching {
            val digest = MessageDigest.getInstance("SHA-256")
            val stream = if (isEncrypted) {
                fileCrypto.openPlaintextInputStream(file)
            } else {
                FileInputStream(file)
            }
            stream.use { input ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
        }.getOrNull()

        val status = if (computedHash != null && computedHash.equals(document.fileHash, ignoreCase = true)) {
            VaultAuditStatus.VERIFIED_INTACT
        } else {
            VaultAuditStatus.ENCRYPTED_HASH_MISMATCH
        }

        DocumentVaultAuditResult(
            documentId = document.id,
            status = status,
            computedSha256 = computedHash,
            isEncryptedAtRest = isEncrypted,
            hasSidecarText = hasSidecar,
        )
    }
}
