// @author 雾晚
package io.nekohasekai.sagernet.database

import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.lang.reflect.Proxy
import java.sql.Connection
import java.sql.DriverManager

/**
 * UI 重设计：Room 11→12 给 proxy_entities 加可空列 lastTestedAt（手写幂等 MIGRATION_11_12）。
 * JVM 上用 sqlite-jdbc 建出 schemas/11.json 的真实表结构，迁移后对照 schemas/12.json 校验列定义，
 * 确认旧行原样保留且新列为 NULL。Room 打开流程（identity hash）由插桩 SagerDatabaseMigration11To12InstrumentedTest 覆盖。
 */
class SagerDatabaseMigration11To12Test {

    private val schemaDir = File("schemas/io.nekohasekai.sagernet.database.SagerDatabase")
    private lateinit var connection: Connection

    @Before
    fun open() {
        connection = DriverManager.getConnection("jdbc:sqlite::memory:")
    }

    @After
    fun close() {
        connection.close()
    }

    private fun schema(version: Int) = JSONObject(File(schemaDir, "$version.json").readText())
        .getJSONObject("database")

    private fun createFromSchema(version: Int) {
        val db = schema(version)
        val entities = db.getJSONArray("entities")
        connection.createStatement().use { st ->
            for (i in 0 until entities.length()) {
                val entity = entities.getJSONObject(i)
                val table = entity.getString("tableName")
                st.execute(entity.getString("createSql").replace("\${TABLE_NAME}", table))
                val indices = entity.optJSONArray("indices") ?: continue
                for (j in 0 until indices.length()) {
                    st.execute(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
                }
            }
            val setup = db.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) st.execute(setup.getString(i))
        }
    }

    /** 只实现迁移用到的 execSQL(String) / query(String)，其余调用直接失败。 */
    private fun supportDb(): SupportSQLiteDatabase = Proxy.newProxyInstance(
        javaClass.classLoader, arrayOf(SupportSQLiteDatabase::class.java)
    ) { _, method, args ->
        when {
            method.name == "execSQL" && args?.size == 1 -> {
                connection.createStatement().use { it.execute(args[0] as String) }
                null
            }
            method.name == "query" && args?.size == 1 && args[0] is String -> cursor(args[0] as String)
            else -> throw UnsupportedOperationException(method.toString())
        }
    } as SupportSQLiteDatabase

    private fun cursor(sql: String): Cursor {
        val columns = ArrayList<String>()
        val rows = ArrayList<List<Any?>>()
        connection.createStatement().use { st ->
            st.executeQuery(sql).use { rs ->
                val meta = rs.metaData
                for (i in 1..meta.columnCount) columns += meta.getColumnName(i)
                while (rs.next()) rows += (1..meta.columnCount).map { rs.getObject(it) }
            }
        }
        var position = -1
        return Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Cursor::class.java)) { _, method, args ->
            when (method.name) {
                "getColumnIndex" -> columns.indexOf(args!![0] as String)
                "moveToNext" -> (++position < rows.size)
                "getString" -> rows[position][args!![0] as Int]?.toString()
                "close" -> null
                else -> throw UnsupportedOperationException(method.toString())
            }
        } as Cursor
    }

    private data class Column(val name: String, val type: String, val notNull: Boolean, val default: String?)

    private fun liveColumns(table: String): List<Column> = connection.createStatement().use { st ->
        st.executeQuery("PRAGMA table_info(`$table`)").use { rs ->
            buildList {
                while (rs.next()) add(
                    Column(rs.getString("name"), rs.getString("type"), rs.getInt("notnull") == 1, rs.getString("dflt_value"))
                )
            }
        }
    }

    private fun schemaColumns(version: Int, table: String): List<Column> {
        val entities = schema(version).getJSONArray("entities")
        for (i in 0 until entities.length()) {
            val entity = entities.getJSONObject(i)
            if (entity.getString("tableName") != table) continue
            val fields = entity.getJSONArray("fields")
            return (0 until fields.length()).map {
                val f = fields.getJSONObject(it)
                Column(f.getString("columnName"), f.getString("affinity"), f.optBoolean("notNull", false) /* Room 2.7 导出的可空列不写 notNull */,
                    if (f.has("defaultValue")) f.getString("defaultValue") else null)
            }
        }
        error("no table $table in $version.json")
    }

    private fun insertV11Row() {
        connection.prepareStatement(
            "INSERT INTO proxy_entities (id, groupId, type, userOrder, tx, rx, status, ping, uuid, error, " +
                "speedTestMode, speedTestDownloadBitsPerSecond, speedTestUploadBitsPerSecond, socksBean) " +
                "VALUES (7, 3, 0, 1, 10, 20, 1, 42, 'u-7', NULL, 'download', 1000, 0, ?)"
        ).use {
            it.setBytes(1, byteArrayOf(1, 2, 3))
            it.executeUpdate()
        }
    }

    @Test
    fun migratedV11TableMatchesV12SchemaKeepsRowsAndLeavesTimestampNull() {
        createFromSchema(11)
        insertV11Row()
        assertFalse(liveColumns("proxy_entities").any { it.name == "lastTestedAt" })

        SagerDatabase.MIGRATION_11_12.migrate(supportDb())

        assertEquals(schemaColumns(12, "proxy_entities"), liveColumns("proxy_entities"))
        assertEquals(schemaColumns(12, "rules"), liveColumns("rules"))
        connection.createStatement().use { st ->
            st.executeQuery("SELECT groupId, status, ping, uuid, speedTestMode, speedTestDownloadBitsPerSecond, socksBean, lastTestedAt FROM proxy_entities WHERE id = 7").use { rs ->
                assertTrue(rs.next())
                assertEquals(3L, rs.getLong("groupId"))
                assertEquals(1, rs.getInt("status"))
                assertEquals(42, rs.getInt("ping"))
                assertEquals("u-7", rs.getString("uuid"))
                assertEquals("download", rs.getString("speedTestMode"))
                assertEquals(1000L, rs.getLong("speedTestDownloadBitsPerSecond"))
                assertArrayEquals(byteArrayOf(1, 2, 3), rs.getBytes("socksBean"))
                assertNull(rs.getObject("lastTestedAt"))
                assertFalse(rs.next())
            }
        }
    }

    @Test
    fun migrationIsIdempotentWhenColumnAlreadyPresent() {
        createFromSchema(12)

        SagerDatabase.MIGRATION_11_12.migrate(supportDb())

        assertEquals(schemaColumns(12, "proxy_entities"), liveColumns("proxy_entities"))
    }

    @Test
    fun elevenToTwelveIsExplicitAndNeverDestructive() {
        val source = File("src/main/java/io/nekohasekai/sagernet/database/SagerDatabase.kt").readText()
        assertTrue(source.contains("version = 12"))
        assertFalse(Regex("""AutoMigration\(\s*from\s*=\s*11""").containsMatchIn(source))
        assertTrue(Regex("""addMigrations\([^)]*MIGRATION_11_12""").containsMatchIn(source))
        assertFalse(source.contains("fallbackToDestructiveMigration"))
    }
}
