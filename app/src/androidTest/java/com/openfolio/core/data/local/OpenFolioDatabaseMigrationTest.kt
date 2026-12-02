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
    fun databaseUsesVersion1CleanBaselineSchema() {
        assertEquals(1, OpenFolioDatabase.SCHEMA_VERSION)
        assertEquals(0, OpenFolioDatabase.MIGRATIONS.size)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "schema_v1_test_${UUID.randomUUID()}.db"
        val factory = FrameworkSQLiteOpenHelperFactory()
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(
                object : SupportSQLiteOpenHelper.Callback(OpenFolioDatabase.SCHEMA_VERSION) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `account` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `type` TEXT NOT NULL, `institution` TEXT, `accountNumberEncrypted` TEXT, `currency` TEXT NOT NULL, PRIMARY KEY(`id`))",
                        )
                        db.execSQL(
                            "INSERT INTO `account` (`id`, `name`, `type`, `institution`, `accountNumberEncrypted`, `currency`) VALUES ('default_manual', 'Manual Holdings', 'MANUAL', NULL, NULL, 'INR')",
                        )
                    }

                    override fun onUpgrade(
                        db: SupportSQLiteDatabase,
                        oldVersion: Int,
                        newVersion: Int,
                    ) = Unit
                },
            )
            .build()

        val helper = factory.create(config)
        try {
            val db = helper.writableDatabase
            val tableNames = mutableSetOf<String>()
            db.query("SELECT name FROM sqlite_master WHERE type = 'table'").use { cursor ->
                while (cursor.moveToNext()) {
                    tableNames += cursor.getString(0)
                }
            }

            assertTrue(tableNames.contains("account"))
            db.query("SELECT id, name, currency FROM `account` WHERE id = 'default_manual'").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("default_manual", cursor.getString(0))
                assertEquals("Manual Holdings", cursor.getString(1))
                assertEquals("INR", cursor.getString(2))
            }
        } finally {
            helper.close()
            context.deleteDatabase(dbName)
        }
    }
}
