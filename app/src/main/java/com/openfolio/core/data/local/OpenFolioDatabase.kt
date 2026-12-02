package com.openfolio.core.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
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
        const val SCHEMA_VERSION = 1

        /**
         * Treated as baseline v1 schema; future schema bumps must add explicit [Migration] entries here.
         */
        val MIGRATIONS: Array<Migration> = emptyArray()
    }
}
