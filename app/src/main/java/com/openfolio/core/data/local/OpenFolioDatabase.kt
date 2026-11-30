package com.openfolio.core.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.openfolio.core.data.local.dao.AccountDao
import com.openfolio.core.data.local.dao.AssetDao
import com.openfolio.core.data.local.dao.ColumnMappingDao
import com.openfolio.core.data.local.dao.DocumentDao
import com.openfolio.core.data.local.dao.DraftTransactionDao
import com.openfolio.core.data.local.dao.LotDao
import com.openfolio.core.data.local.dao.TransactionDao
import com.openfolio.core.data.local.entity.AccountEntity
import com.openfolio.core.data.local.entity.AssetEntity
import com.openfolio.core.data.local.entity.ColumnMappingEntity
import com.openfolio.core.data.local.entity.DocumentEntity
import com.openfolio.core.data.local.entity.DraftTransactionEntity
import com.openfolio.core.data.local.entity.LotEntity
import com.openfolio.core.data.local.entity.TransactionEntity

@Database(
    entities = [
        AccountEntity::class,
        AssetEntity::class,
        ColumnMappingEntity::class,
        DocumentEntity::class,
        DraftTransactionEntity::class,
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

    abstract fun columnMappingDao(): ColumnMappingDao

    abstract fun documentDao(): DocumentDao

    abstract fun draftTransactionDao(): DraftTransactionDao

    abstract fun lotDao(): LotDao

    abstract fun transactionDao(): TransactionDao

    companion object {
        const val DATABASE_NAME = "openfolio.db"
        const val SCHEMA_VERSION = 2

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS `app_metadata`")
                db.execSQL("DROP TABLE IF EXISTS `corporate_action`")
                db.execSQL("DROP TABLE IF EXISTS `valuation`")
            }
        }

        /**
         * All schema upgrades MUST add explicit non-destructive [Migration] entries here.
         */
        val MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2)
    }
}
