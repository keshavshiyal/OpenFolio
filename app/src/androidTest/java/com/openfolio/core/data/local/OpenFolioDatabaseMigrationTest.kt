package com.openfolio.core.data.local

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OpenFolioDatabaseMigrationTest {

    @Test
    fun databaseUsesVersion3WithRegisteredMigrationsAndExecutesCleanly() {
        assertEquals(3, OpenFolioDatabase.SCHEMA_VERSION)
        assertEquals(2, OpenFolioDatabase.MIGRATIONS.size)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "schema_v3_test_${UUID.randomUUID()}.db"
        val factory = FrameworkSQLiteOpenHelperFactory()
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(
                object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `asset` (`id` TEXT NOT NULL, `assetClass` TEXT NOT NULL, `displayName` TEXT NOT NULL, `currency` TEXT NOT NULL, `totalQuantity` TEXT NOT NULL, `totalInvested` TEXT NOT NULL, `averageCost` TEXT NOT NULL, `realizedPnL` TEXT NOT NULL, `status` TEXT NOT NULL, `identifiersJson` TEXT NOT NULL, `detailsJson` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                        )
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `txn` (`id` TEXT NOT NULL, `accountId` TEXT NOT NULL, `assetId` TEXT NOT NULL, `type` TEXT NOT NULL, `tradeDate` INTEGER NOT NULL, `settlementDate` INTEGER, `quantity` TEXT, `unitPrice` TEXT, `grossAmount` TEXT NOT NULL, `fees` TEXT, `taxes` TEXT, `netAmount` TEXT NOT NULL, `currency` TEXT NOT NULL, `fxRate` TEXT, `baseCurrencyAmount` TEXT, `description` TEXT, `notes` TEXT, `fingerprint` TEXT NOT NULL, `externalRef` TEXT, `status` TEXT NOT NULL, `documentId` TEXT, `sourcePage` INTEGER, `confidence` REAL, `broker` TEXT, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                        )
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `draft_transactions` (`id` TEXT NOT NULL, `documentId` TEXT NOT NULL, `assetName` TEXT NOT NULL, `transactionType` TEXT NOT NULL, `quantity` TEXT NOT NULL, `price` TEXT NOT NULL, `netAmount` TEXT NOT NULL, `confidence` INTEGER NOT NULL, `isAccepted` INTEGER NOT NULL, `isManual` INTEGER NOT NULL DEFAULT 0, `fingerprint` TEXT NOT NULL DEFAULT '', `tradeDate` INTEGER, `assetClass` TEXT NOT NULL DEFAULT 'STOCK', `broker` TEXT DEFAULT NULL, `isin` TEXT DEFAULT NULL, `ticker` TEXT DEFAULT NULL, `sourcePage` INTEGER DEFAULT NULL, PRIMARY KEY(`id`))",
                        )
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `column_mappings` (`id` TEXT NOT NULL, `brokerName` TEXT NOT NULL, `assetColumn` TEXT NOT NULL, `typeColumn` TEXT NOT NULL, `quantityColumn` TEXT NOT NULL, `priceColumn` TEXT NOT NULL, `amountColumn` TEXT NOT NULL, `dateColumn` TEXT NOT NULL, `headerRowNumber` INTEGER NOT NULL DEFAULT 1, PRIMARY KEY(`id`))",
                        )
                    }

                    override fun onUpgrade(
                        db: SupportSQLiteDatabase,
                        oldVersion: Int,
                        newVersion: Int,
                    ) {
                        OpenFolioDatabase.MIGRATIONS.forEach { migration ->
                            if (migration.startVersion >= oldVersion && migration.endVersion <= newVersion) {
                                migration.migrate(db)
                            }
                        }
                    }
                },
            )
            .build()

        val helper = factory.create(config)
        try {
            val db = helper.writableDatabase
            OpenFolioDatabase.MIGRATION_1_2.migrate(db)
            OpenFolioDatabase.MIGRATION_2_3.migrate(db)

            val txnCols = mutableSetOf<String>()
            db.query("PRAGMA table_info(`txn`)").use { cursor ->
                val nameIdx = cursor.getColumnIndex("name")
                while (cursor.moveToNext()) txnCols += cursor.getString(nameIdx)
            }
            assertTrue(txnCols.contains("splitRatioOrAllocationFactor"))
            assertTrue(txnCols.contains("transferLinkId"))
            assertTrue(txnCols.contains("originalAcquisitionDate"))
            assertTrue(txnCols.contains("isIncomplete"))

            val mappingCols = mutableSetOf<String>()
            db.query("PRAGMA table_info(`column_mappings`)").use { cursor ->
                val nameIdx = cursor.getColumnIndex("name")
                while (cursor.moveToNext()) mappingCols += cursor.getString(nameIdx)
            }
            assertTrue(mappingCols.contains("corporateActionFactorColumn"))
        } finally {
            helper.close()
            context.deleteDatabase(dbName)
        }
    }
}
