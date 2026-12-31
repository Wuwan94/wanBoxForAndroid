// @author 雾晚
package io.nekohasekai.sagernet.bg

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Rapid UI clicks remain ordered and never cancel an atomic core apply. @author 雾晚 */
class ProfileSelectionTest {
    @Test fun rapidReturnToOriginalNodeWinsOverIntermediateClicks() = runBlocking {
        val owner = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val first = CompletableDeferred<Unit>(); val release = CompletableDeferred<Unit>()
        val done = CompletableDeferred<Unit>(); val saved = mutableListOf<Long>()
        try {
            val selection = ProfileSelection(owner, save = { id ->
                saved += id
                if (saved.size == 1) { first.complete(Unit); release.await() } else done.complete(Unit)
            }, onError = { throw it })
            selection.request(1); withTimeout(2000) { first.await() }
            selection.request(2); selection.request(3); selection.request(1)
            release.complete(Unit); withTimeout(2000) { done.await() }
            assertEquals(listOf(1L, 1L), saved)
        } finally { owner.cancel(); owner.coroutineContext[Job]!!.join() }
    }
    @Test fun routeQueriesStayBlockedFromClickUntilLatestSwitchSettles() = runBlocking {
        val owner = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val first = CompletableDeferred<Unit>(); val second = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>(); val releaseSecond = CompletableDeferred<Unit>()
        try {
            val selection = ProfileSelection(owner, save = { id ->
                if (id == 1L) { first.complete(Unit); releaseFirst.await() }
                else { second.complete(Unit); releaseSecond.await() }
            }, onError = { throw it })
            assertFalse(selection.isSwitching)
            assertTrue(selection.request(1))
            assertTrue(selection.isSwitching)
            withTimeout(2000) { first.await() }
            assertTrue(selection.request(2))
            releaseFirst.complete(Unit)
            withTimeout(2000) { second.await() }
            assertTrue(selection.isSwitching)
            releaseSecond.complete(Unit)
            withTimeout(2000) { while (selection.isSwitching) yield() }
            assertFalse(selection.isSwitching)
        } finally { owner.cancel(); owner.coroutineContext[Job]!!.join() }
    }
    @Test fun failedSelectionDoesNotKillQueueAndCancelledOwnerRejectsNewClicks() = runBlocking {
        val owner = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val failed = CompletableDeferred<Unit>(); val recovered = CompletableDeferred<Unit>()
        val selection = ProfileSelection(owner, save = { id ->
            if (id == 1L) throw java.io.IOException("fixture_failure") else recovered.complete(Unit)
        }, onError = { failed.complete(Unit) })
        selection.request(1); withTimeout(2000) { failed.await() }
        assertFalse(selection.request(0)); selection.request(2); withTimeout(2000) { recovered.await() }
        owner.cancel(); owner.coroutineContext[Job]!!.join(); assertFalse(selection.request(3))
    }
    @Test fun onlyLatestIntentSettlesAndReportsModuleOutcome() = runBlocking {
        val owner = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val first = CompletableDeferred<Unit>(); val release = CompletableDeferred<Unit>()
        val settled = java.util.Collections.synchronizedList(mutableListOf<Pair<Long, Boolean>>())
        val done = CompletableDeferred<Unit>()
        try {
            val selection = ProfileSelection(owner, save = { id ->
                if (id == 1L) { first.complete(Unit); release.await() }
                if (id == 3L) throw java.io.IOException("node_switch_not_confirmed")
            }, onError = {}, onSettled = { id, ok -> settled += id to ok; if (id == 3L) done.complete(Unit) })
            assertEquals(0L, selection.pendingId)
            selection.request(1); withTimeout(2000) { first.await() }
            assertEquals(1L, selection.pendingId)
            selection.request(3)
            assertEquals(3L, selection.pendingId)
            release.complete(Unit); withTimeout(2000) { done.await() }
            // 1 被更新的意图取代：不发布结果；3 失败：发布 ok=false
            assertEquals(listOf(3L to false), settled.toList())
            assertEquals(0L, selection.pendingId)
        } finally { owner.cancel(); owner.coroutineContext[Job]!!.join() }
    }
    @Test fun selectionUsesModuleTruthAndAcknowledgementsDoNotUndoNewerIntent() {
        val app = File("src/main/java/io/nekohasekai/sagernet/SagerNet.kt").readText()
        // 应用入口走已覆盖的目标回退策略，不自行写入未经确认的运行状态。
        assertTrue(app.contains("RootModuleClient.selectNodeOrRebuild(id)"))
        assertTrue(app.substringAfter("if (ok) {").startsWith("\n                    DataStore.currentProfile = id"))
        val ui = File("src/main/java/io/nekohasekai/sagernet/ui/ConfigurationFragment.kt").readText()
            .substringAfter("private fun selectProfile(proxyEntity: ProxyEntity)").substringBefore("private fun removeProfile")
        assertTrue(ui.contains("SagerNet.selectProfile(proxyEntity.id)"))
        assertFalse(ui.contains("reloadAccess")); assertFalse(ui.contains("BaseService.State.Stopped"))
        val observer = File("src/main/java/io/nekohasekai/sagernet/bg/RootTunService.kt").readText()
        assertTrue(observer.contains("if (changedProfile) data.binder.broadcast { it.cbSelectorUpdate(status.profileId) }"))
        assertTrue(observer.contains("before.profileId != DataStore.selectedProxy"))
        val callback = File("src/main/java/io/nekohasekai/sagernet/ui/MainActivity.kt").readText()
            .substringAfter("override fun cbSelectorUpdate(id: Long)").substringBefore("override fun onPreferenceDataStoreChanged")
        assertTrue(callback.contains("if (DataStore.serviceMode != Key.MODE_ROOT) DataStore.selectedProxy = id"))
        val dialog = File("src/main/java/io/nekohasekai/sagernet/ui/NodeSelectDialogActivity.kt").readText()
            .substringAfter("private fun selectNode(").substringBefore("private fun finishWithFade")
        assertTrue(dialog.contains("SagerNet.selectProfile(proxy.id)"))
        assertFalse(dialog.contains("DataStore.currentProfile ="))
        assertFalse(dialog.contains("DataStore.serviceState.started"))
    }
}
