package com.openfolio.core.data.local

import android.content.Context
import androidx.work.WorkManager
import com.openfolio.core.data.repository.DocumentRepositoryImpl
import com.openfolio.core.data.repository.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.security.KeyStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Deterministically purges all encrypted local databases, vault documents, extracted text,
 * Keystore aliases, caches, and preferences when the user requests a full data wipe.
 */
@Singleton
class VaultWipeManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: OpenFolioDatabase,
    private val databasePassphraseProvider: DatabasePassphraseProvider,
    private val settingsRepository: SettingsRepository,
    private val pdfPasswordStore: PdfPasswordStore? = null,
) {
    suspend fun wipeAllVaultData(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            pdfPasswordStore?.clearAll()
            runCatching { WorkManager.getInstance(context).cancelAllWork().result.get() }
            runCatching { database.clearAllTables() }
            runCatching { database.close() }

            databasePassphraseProvider.resetCorruptedDatabaseAndKey()
            listOf(
                OpenFolioDatabase.DATABASE_NAME,
                "${OpenFolioDatabase.DATABASE_NAME}-wal",
                "${OpenFolioDatabase.DATABASE_NAME}-shm",
                "${OpenFolioDatabase.DATABASE_NAME}-journal",
            ).forEach { name ->
                runCatching { context.deleteDatabase(name) }
                runCatching { context.getDatabasePath(name).delete() }
            }

            deleteFilesDirectoryArtifacts(context.filesDir)
            deleteCacheArtifacts(context.cacheDir)

            settingsRepository.wipeAllSettings()
            deleteAdditionalKeystoreAliases()
            Unit
        }
    }

    private fun deleteFilesDirectoryArtifacts(filesDir: File) {
        File(filesDir, DocumentRepositoryImpl.DOCUMENTS_DIRECTORY).takeIf(File::exists)?.deleteRecursively()
        File(filesDir, ExtractedTextStore.DIRECTORY_NAME).takeIf(File::exists)?.deleteRecursively()
        filesDir.listFiles()?.forEach { child ->
            val name = child.name
            if (name.startsWith("${DocumentRepositoryImpl.DOCUMENTS_DIRECTORY}.old_") ||
                name.startsWith("${DocumentRepositoryImpl.DOCUMENTS_DIRECTORY}.staging_") ||
                name.startsWith("${ExtractedTextStore.DIRECTORY_NAME}.old_") ||
                name.startsWith("${ExtractedTextStore.DIRECTORY_NAME}.staging_")
            ) {
                child.deleteRecursively()
            }
        }
    }

    private fun deleteCacheArtifacts(cacheDir: File) {
        cacheDir.listFiles()?.forEach { child ->
            runCatching { child.deleteRecursively() }
        }
    }

    private fun deleteAdditionalKeystoreAliases() {
        runCatching {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            listOf("openfolio_local_files_key", "openfolio_settings_key", "openfolio_database_key").forEach { alias ->
                if (ks.containsAlias(alias)) {
                    ks.deleteEntry(alias)
                }
            }
        }
    }
}
