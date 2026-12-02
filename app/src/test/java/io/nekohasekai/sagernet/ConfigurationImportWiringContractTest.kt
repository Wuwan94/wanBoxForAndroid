// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * L5 里程碑的接线契约：文件/ZIP 导入编排只存在于 ConfigurationImportCoordinator，
 * ConfigurationFragment 不再直接编排解析/合并/建库，也不再 import 全局
 * runOnDefaultDispatcher（类内的同名私有成员才是真正生效的生命周期版本）；
 * Asyncs 的 GlobalScope 入口必须保持 @Deprecated 标记。
 */
class ConfigurationImportWiringContractTest {

    private fun source(path: String) =
        File("src/main/java/io/nekohasekai/sagernet/$path").readText().replace("\r\n", "\n")

    @Test
    fun fragmentDelegatesFileImportToCoordinator() {
        val fragment = source("ui/ConfigurationFragment.kt")
        assertTrue(fragment.contains("ConfigurationImportCoordinator()"))
        assertTrue(fragment.contains("importCoordinator.importZipEntries("))
        assertTrue(fragment.contains("importCoordinator.importText("))
        assertTrue(fragment.contains("importCoordinator.create(proxies, failures)"))
        // 编排细节不得回流到 Fragment
        assertFalse(fragment.contains("ImportParseReport.merge"))
        assertFalse(fragment.contains("withFallbackFailureIfInputBlank"))
        assertFalse(fragment.contains("ProfileManager.createProfile"))
    }

    @Test
    fun fragmentDoesNotImportGlobalRunOnDefaultDispatcher() {
        val fragment = source("ui/ConfigurationFragment.kt")
        assertFalse(fragment.contains("import io.nekohasekai.sagernet.ktx.runOnDefaultDispatcher"))
        // 类内私有成员（生命周期绑定）仍然在位，所有调用都解析到它们
        assertTrue(
            fragment.contains(
                "private fun runOnDefaultDispatcher(block: suspend kotlinx.coroutines.CoroutineScope.() -> Unit)" +
                    ": kotlinx.coroutines.Job =\n        viewLifecycleOwner.lifecycleScope.launch"
            )
        )
    }

    @Test
    fun globalAsyncEntryPointsStayDeprecated() {
        val asyncs = source("ktx/Asyncs.kt")
        val defaultFun = asyncs.indexOf("fun runOnDefaultDispatcher")
        val ioFun = asyncs.indexOf("fun runOnIoDispatcher")
        assertTrue(defaultFun > 0 && ioFun > defaultFun)
        // Each global entry point is immediately preceded by its @Deprecated.
        assertTrue(asyncs.substring(0, defaultFun).trimEnd().endsWith(")"))
        assertTrue(asyncs.substring(0, ioFun).trimEnd().endsWith(")"))
        assertTrue(asyncs.contains("GlobalScope.launch(Dispatchers.Default, block = block)"))
        assertTrue(asyncs.contains("GlobalScope.launch(Dispatchers.IO, block = block)"))
    }

    @Test
    fun coordinatorOwnsTheOrchestration() {
        val coordinator = source("group/ConfigurationImportCoordinator.kt")
        assertTrue(coordinator.contains("RawUpdater.parseRawReport"))
        assertTrue(coordinator.contains("ImportParseReport.merge"))
        assertTrue(coordinator.contains("ProfileManager.createProfile"))
        assertTrue(coordinator.contains("catch (e: SubscriptionFoundException)"))
        assertTrue(coordinator.contains("withContext(Dispatchers.IO)"))
    }
}
