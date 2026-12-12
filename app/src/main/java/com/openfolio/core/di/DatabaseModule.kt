package com.openfolio.core.di

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import com.openfolio.core.data.local.DatabasePassphraseProvider
import com.openfolio.core.data.local.LocalFileCrypto
import com.openfolio.core.data.local.OpenFolioDatabase
import com.openfolio.core.data.local.dao.AccountDao
import com.openfolio.core.data.local.dao.AssetDao
import com.openfolio.core.data.local.dao.AssetValuationDao
import com.openfolio.core.data.local.dao.ColumnMappingDao
import com.openfolio.core.data.local.dao.DocumentDao
import com.openfolio.core.data.local.dao.DraftTransactionDao
import com.openfolio.core.data.local.dao.FxRateDao
import com.openfolio.core.data.local.dao.LotDao
import com.openfolio.core.data.local.dao.TransactionDao
import com.openfolio.core.data.local.export.AppBackupManager
import com.openfolio.core.data.local.export.AppBackupManagerImpl
import com.openfolio.core.data.local.export.CsvReportExporter
import com.openfolio.core.data.local.export.CsvReportExporterImpl
import com.openfolio.core.data.local.export.DatabaseExporter
import com.openfolio.core.data.local.export.DatabaseExporterImpl
import com.openfolio.core.data.local.export.FinancialReportBuilder
import com.openfolio.core.data.local.export.PdfReportExporter
import com.openfolio.core.data.local.export.PdfReportExporterImpl
import com.openfolio.core.data.repository.AssetRepositoryImpl
import com.openfolio.core.data.repository.SettingsRepository
import com.openfolio.core.domain.repository.AssetRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(
        @ApplicationContext context: Context,
        passphraseProvider: DatabasePassphraseProvider,
    ): OpenFolioDatabase {
        System.loadLibrary("sqlcipher")
        passphraseProvider.resolveDatabaseKeyState(forceRefresh = true)
        val passphrase = passphraseProvider.getPassphraseOrPlaceholder()
        return Room.databaseBuilder(
            context,
            OpenFolioDatabase::class.java,
            OpenFolioDatabase.DATABASE_NAME,
        )
            .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .addMigrations(*OpenFolioDatabase.MIGRATIONS)
            .openHelperFactory(SupportOpenHelperFactory(passphrase))
            .build()
    }

    @Provides
    fun provideDocumentDao(database: OpenFolioDatabase): DocumentDao =
        database.documentDao()

    @Provides
    fun provideColumnMappingDao(database: OpenFolioDatabase): ColumnMappingDao =
        database.columnMappingDao()

    @Provides
    fun provideDraftTransactionDao(database: OpenFolioDatabase): DraftTransactionDao =
        database.draftTransactionDao()

    @Provides
    fun provideTransactionDao(database: OpenFolioDatabase): TransactionDao =
        database.transactionDao()

    @Provides
    fun provideAccountDao(database: OpenFolioDatabase): AccountDao =
        database.accountDao()

    @Provides
    fun provideAssetDao(database: OpenFolioDatabase): AssetDao =
        database.assetDao()

    @Provides
    fun provideLotDao(database: OpenFolioDatabase): LotDao =
        database.lotDao()

    @Provides
    fun provideAssetValuationDao(database: OpenFolioDatabase): AssetValuationDao =
        database.assetValuationDao()

    @Provides
    fun provideFxRateDao(database: OpenFolioDatabase): FxRateDao =
        database.fxRateDao()

    @Provides
    @Singleton
    fun provideDatabaseExporter(database: OpenFolioDatabase): DatabaseExporter =
        DatabaseExporterImpl(database)

    @Provides
    @Singleton
    fun provideAppBackupManager(
        database: OpenFolioDatabase,
        databaseExporter: DatabaseExporter,
        settingsRepository: SettingsRepository,
        localFileCrypto: LocalFileCrypto,
        @ApplicationContext context: Context,
    ): AppBackupManager =
        AppBackupManagerImpl(database, databaseExporter, settingsRepository, context, localFileCrypto)

    @Provides
    @Singleton
    fun provideFinancialReportBuilder(): FinancialReportBuilder =
        FinancialReportBuilder()

    @Provides
    @Singleton
    fun provideCsvReportExporter(
        database: OpenFolioDatabase,
        reportBuilder: FinancialReportBuilder,
    ): CsvReportExporter =
        CsvReportExporterImpl(database, reportBuilder)

    @Provides
    @Singleton
    fun providePdfReportExporter(
        database: OpenFolioDatabase,
        settingsRepository: SettingsRepository,
        reportBuilder: FinancialReportBuilder,
    ): PdfReportExporter =
        PdfReportExporterImpl(database, settingsRepository, reportBuilder)

    @Provides
    @Singleton
    fun provideAssetRepository(
        database: OpenFolioDatabase,
        assetDao: AssetDao,
        transactionDao: TransactionDao,
        lotDao: LotDao,
        assetValuationDao: AssetValuationDao,
        fxRateDao: FxRateDao,
        documentDao: DocumentDao,
        accountDao: AccountDao,
    ): AssetRepository =
        AssetRepositoryImpl(
            database = database,
            assetDao = assetDao,
            transactionDao = transactionDao,
            lotDao = lotDao,
            assetValuationDao = assetValuationDao,
            fxRateDao = fxRateDao,
            documentDao = documentDao,
            accountDao = accountDao,
        )
}
