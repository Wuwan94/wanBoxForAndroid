// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.database

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * UI 重设计：Room 11→12（proxy_entities.lastTestedAt 可空列）。
 * 用真实的 schemas/11.json 建库写入旧行，经 MIGRATION_11_12 迁移后由 MigrationTestHelper 按 12.json 校验
 * （含 identity hash），再用应用同款 Room builder 打开，确认旧数据保留、新列为 NULL，且写入时间戳可读回。
 */
class SagerDatabaseMigration11To12InstrumentedTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @get:Rule val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        SagerDatabase::class.java.canonicalName!!,
        FrameworkSQLiteOpenHelperFactory(),
    )

    @Test fun v11RowsSurviveAndTimestampStartsNull() {
        val name = "migration-11-12"
        context.deleteDatabase(name)
        helper.createDatabase(name, 11).apply {
            execSQL("INSERT INTO proxy_groups (id,userOrder,ungrouped,name,type,subscription,`order`,isSelector,frontProxy,landingProxy) VALUES (3,0,0,'kept',0,NULL,0,0,-1,-1)")
            execSQL(
                "INSERT INTO proxy_entities (id,groupId,type,userOrder,tx,rx,status,ping,uuid,error,speedTestMode,speedTestDownloadBitsPerSecond,speedTestUploadBitsPerSecond) " +
                    "VALUES (7,3,0,1,10,20,1,42,'u-7',NULL,'download',1000,0)"
            )
            close()
        }

        helper.runMigrationsAndValidate(name, 12, true, SagerDatabase.MIGRATION_11_12).use { db ->
            db.query("SELECT ping, status, uuid, lastTestedAt FROM proxy_entities WHERE id = 7").use {
                assertTrue(it.moveToFirst())
                assertEquals(42, it.getInt(0))
                assertEquals(1, it.getInt(1))
                assertEquals("u-7", it.getString(2))
                assertTrue(it.isNull(3))
            }
        }

        val room = Room.databaseBuilder(context, SagerDatabase::class.java, name)
            .addMigrations(SagerDatabase.MIGRATION_11_12)
            .build()
        try {
            assertEquals(12, room.openHelper.writableDatabase.version)
            val dao = room.proxyDao()
            val old = dao.getById(7)!!
            assertEquals(42, old.ping)
            assertEquals(1000L, old.speedTestDownloadBitsPerSecond)
            assertNull(old.lastTestedAt)

            dao.updatePingResult(7, 1, 55, null, 1_700_000_000_000L)
            assertEquals(1_700_000_000_000L, dao.getById(7)!!.lastTestedAt)
            dao.clearTestResults(3)
            val cleared = dao.getById(7)!!
            assertEquals(0, cleared.ping)
            assertNull(cleared.lastTestedAt)
        } finally {
            room.close()
            context.deleteDatabase(name)
        }
    }
}
