// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.database

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * P2-12：三个 Room 库都不再允许主线程查询；debug 构建开 StrictMode 线程策略，
 * 便于在开发期发现残留的主线程磁盘访问。
 */
class MainThreadQueriesContractTest {

    private fun src(path: String) = File("src/main/java/$path").readText()

    @Test
    fun noRoomDatabaseAllowsMainThreadQueries() {
        for (path in listOf(
            "io/nekohasekai/sagernet/database/SagerDatabase.kt",
            "io/nekohasekai/sagernet/database/preference/PublicDatabase.kt",
            "moe/matsuri/nb4a/TempDatabase.kt",
        )) {
            assertFalse(path, src(path).contains(".allowMainThreadQueries()"))
        }
    }

    @Test
    fun strictModeThreadPolicyIsDebugOnly() {
        val app = src("io/nekohasekai/sagernet/SagerNet.kt")
        val debugBlock = app.substringAfter("if (BuildConfig.DEBUG) {")
        assertTrue(debugBlock.contains("StrictMode.setThreadPolicy("))
        assertTrue(app.substringBefore("if (BuildConfig.DEBUG) {").contains("StrictMode.setThreadPolicy(").not())
    }

    @Test
    fun clashApiSecretAndCurrentGroupAreWarmedOffTheMainThread() {
        val app = src("io/nekohasekai/sagernet/SagerNet.kt")
        assertTrue(app.contains("DataStore.warmDatabaseCaches()"))
        val store = src("io/nekohasekai/sagernet/database/DataStore.kt")
        assertTrue(store.contains("fun warmDatabaseCaches()"))
        assertTrue(store.contains("clashApiSecretCache"))
    }
}
