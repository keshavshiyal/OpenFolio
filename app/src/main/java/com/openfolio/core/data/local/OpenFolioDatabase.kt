package com.openfolio.core.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.openfolio.core.data.local.dao.AccountDao
import com.openfolio.core.data.local.dao.AssetDao
import com.openfolio.core.data.local.dao.AssetValuationDao
import com.openfolio.core.data.local.dao.ColumnMappingDao
import com.openfolio.core.data.local.dao.DocumentDao
import com.openfolio.core.data.local.dao.DraftTransactionDao
import com.openfolio.core.data.local.dao.FxRateDao
import com.openfolio.core.data.local.dao.LotDao
import com.openfolio.core.data.local.dao.TransactionDao
import com.openfolio.core.data.local.entity.AccountEntity
import com.openfolio.core.data.local.entity.AssetEntity
import com.openfolio.core.data.local.entity.AssetValuationEntity
import com.openfolio.core.data.local.entity.ColumnMappingEntity
import com.openfolio.core.data.local.entity.DocumentEntity
import com.openfolio.core.data.local.entity.DraftTransactionEntity
import com.openfolio.core.data.local.entity.FxRateEntity
import com.openfolio.core.data.local.entity.LotEntity
import com.openfolio.core.data.local.entity.TransactionEntity

@Database(
    entities = [
        AccountEntity::class,
        AssetEntity::class,
        AssetValuationEntity::class,
        ColumnMappingEntity::class,
        DocumentEntity::class,
        DraftTransactionEntity::class,
        FxRateEntity::class,
        LotEntity::class,
        TransactionEntity::class,
    ],
    version = OpenFolioDatabase.SCHEMA_VERSION,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class OpenFolioDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao

    abstract fun assetDao(): AssetDao

    abstract fun assetValuationDao(): AssetValuationDao

    abstract fun columnMappingDao(): ColumnMappingDao

    abstract fun documentDao(): DocumentDao

    abstract fun draftTransactionDao(): DraftTransactionDao

    abstract fun fxRateDao(): FxRateDao

    abstract fun lotDao(): LotDao

    abstract fun transactionDao(): TransactionDao

    companion object {
        const val DATABASE_NAME = "openfolio.db"
        const val SCHEMA_VERSION = 3

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `asset` ADD COLUMN `notes` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `draft_transactions` ADD COLUMN `currency` TEXT NOT NULL DEFAULT 'INR'")
                db.execSQL("ALTER TABLE `draft_transactions` ADD COLUMN `boundingBoxJson` TEXT DEFAULT NULL")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `txn` ADD COLUMN `splitRatioOrAllocationFactor` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `txn` ADD COLUMN `transferLinkId` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `txn` ADD COLUMN `originalAcquisitionDate` INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE `txn` ADD COLUMN `isIncomplete` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `draft_transactions` ADD COLUMN `splitRatioOrAllocationFactor` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `draft_transactions` ADD COLUMN `fees` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `draft_transactions` ADD COLUMN `taxes` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `draft_transactions` ADD COLUMN `transferLinkId` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `draft_transactions` ADD COLUMN `originalAcquisitionDate` INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE `column_mappings` ADD COLUMN `corporateActionFactorColumn` TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3)
    }
}
