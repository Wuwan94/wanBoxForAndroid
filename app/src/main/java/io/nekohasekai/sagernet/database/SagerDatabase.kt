// @author 雾晚
package io.nekohasekai.sagernet.database

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import dev.matrix.roomigrant.GenerateRoomMigrations
import io.nekohasekai.sagernet.Key
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.fmt.KryoConverters
import io.nekohasekai.sagernet.fmt.gson.GsonConverters
import io.nekohasekai.sagernet.ktx.Logs

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import io.nekohasekai.sagernet.database.preference.RoomTxOpenHelperFactory

@Database(
    entities = [ProxyGroup::class, ProxyEntity::class, RuleEntity::class],
    version = 12,
    autoMigrations = [
        AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5),
        AutoMigration(from = 5, to = 6),
        AutoMigration(from = 6, to = 7),
        AutoMigration(from = 7, to = 8),
        AutoMigration(from = 8, to = 9),
        // 9→10 由手写 MIGRATION_9_10 负责（幂等补 balancerBean 列）；同 from/to 的 AutoMigration 会被 Room 跳过，故不再声明。
    ]
)
@TypeConverters(value = [KryoConverters::class, GsonConverters::class])
@GenerateRoomMigrations
abstract class SagerDatabase : RoomDatabase() {

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE proxy_groups ADD COLUMN isSelector INTEGER NOT NULL DEFAULT 0")
                database.execSQL("ALTER TABLE proxy_groups ADD COLUMN frontProxy INTEGER NOT NULL DEFAULT -1")
                database.execSQL("ALTER TABLE proxy_groups ADD COLUMN landingProxy INTEGER NOT NULL DEFAULT -1")
                database.execSQL("ALTER TABLE proxy_entities ADD COLUMN shadowTLSBean BLOB")
            }
        }
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE proxy_entities ADD COLUMN mieruBean BLOB")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(database: SupportSQLiteDatabase) {
                try {
                    val cursor = database.query("PRAGMA table_info(proxy_entities)")
                    var hasColumn = false
                    val nameIndex = cursor.getColumnIndex("name")
                    while (cursor.moveToNext()) {
                        if (nameIndex >= 0 && cursor.getString(nameIndex) == "balancerBean") {
                            hasColumn = true
                            break
                        }
                    }
                    cursor.close()
                    if (!hasColumn) {
                        database.execSQL("ALTER TABLE proxy_entities ADD COLUMN balancerBean BLOB DEFAULT NULL")
                    }
                } catch (e: Throwable) {
                    Logs.w(e)
                    throw e
                }
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            // N6：rules 表新增可空策略组目标列（稳定实体 ID 引用，缺失即 NULL）。
            override fun migrate(database: SupportSQLiteDatabase) {
                try {
                    val cursor = database.query("PRAGMA table_info(rules)")
                    var hasColumn = false
                    val nameIndex = cursor.getColumnIndex("name")
                    while (cursor.moveToNext()) {
                        if (nameIndex >= 0 && cursor.getString(nameIndex) == "policyGroupId") {
                            hasColumn = true
                            break
                        }
                    }
                    cursor.close()
                    if (!hasColumn) {
                        database.execSQL("ALTER TABLE rules ADD COLUMN policyGroupId INTEGER DEFAULT NULL")
                    }
                } catch (e: Throwable) {
                    Logs.w(e)
                    throw e
                }
            }
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            // UI 重设计：proxy_entities 新增可空测速时间戳；旧行保持 NULL（时间未知，展示为已过期）。幂等。
            override fun migrate(database: SupportSQLiteDatabase) {
                try {
                    val cursor = database.query("PRAGMA table_info(proxy_entities)")
                    var hasColumn = false
                    val nameIndex = cursor.getColumnIndex("name")
                    while (cursor.moveToNext()) {
                        if (nameIndex >= 0 && cursor.getString(nameIndex) == "lastTestedAt") {
                            hasColumn = true
                            break
                        }
                    }
                    cursor.close()
                    if (!hasColumn) {
                        database.execSQL("ALTER TABLE proxy_entities ADD COLUMN lastTestedAt INTEGER DEFAULT NULL")
                    }
                } catch (e: Throwable) {
                    Logs.w(e)
                    throw e
                }
            }
        }

        @Suppress("EXPERIMENTAL_API_USAGE")
        val instance by lazy {
            val app = SagerNet.application
            app.getDatabasePath(Key.DB_PROFILE).parentFile?.mkdirs()
            fun buildDatabase(): SagerDatabase {
                return Room.databaseBuilder(app, SagerDatabase::class.java, Key.DB_PROFILE)
                    .setJournalMode(JournalMode.TRUNCATE)
                    .openHelperFactory(RoomTxOpenHelperFactory("profile"))
                    // P2-12: no main-thread queries; see DatabaseThreads.
                    .enableMultiInstanceInvalidation()
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12)
                    .setQueryExecutor(java.util.concurrent.Executors.newFixedThreadPool(2))
                    .build()
            }
            // Room migrations run transactionally. Failed upgrades keep DB/WAL/SHM intact.
            // Opening is deferred so diagnostics/recovery can report an error without deleting data.
            buildDatabase()
        }

        val groupDao get() = instance.groupDao()
        val proxyDao get() = instance.proxyDao()
        val rulesDao get() = instance.rulesDao()

    }

    abstract fun groupDao(): ProxyGroup.Dao
    abstract fun proxyDao(): ProxyEntity.Dao
    abstract fun rulesDao(): RuleEntity.Dao

}
