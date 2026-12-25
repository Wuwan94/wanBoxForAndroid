package io.nekohasekai.sagernet

import android.content.Intent
import android.view.accessibility.AccessibilityNodeInfo
import android.graphics.Rect
import android.view.MotionEvent
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.material.appbar.MaterialToolbar
import io.nekohasekai.sagernet.bg.RootModuleClient
import io.nekohasekai.sagernet.database.*
import io.nekohasekai.sagernet.group.editor.*
import io.nekohasekai.sagernet.ui.PolicyGroupsActivity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

/** Public abandon action, real Room/preferences/journal and Activity lifecycle; fake only the external CLI. */
class GroupDraftAbandonPersistenceTest {
    private enum class Outcome { APPLY_FAILURE, UNKNOWN_STATUS, TIMEOUT_STATUS, STALE_STATUS, SUCCESS }
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    @Test fun rebuildFailureSurvivesActivityDestructionAndUserCanRetry() = fixture(Outcome.APPLY_FAILURE, recreate = true)
    @Test fun unknownFreshStatusKeepsDurableRecovery() = fixture(Outcome.UNKNOWN_STATUS)
    @Test fun freshStatusTimeoutKeepsDurableRecovery() = fixture(Outcome.TIMEOUT_STATUS)
    @Test fun staleFreshRevisionKeepsDurableRecovery() = fixture(Outcome.STALE_STATUS)
    @Test fun confirmedRebuildAloneClearsJournal() = fixture(Outcome.SUCCESS)
    @Test fun stoppedModuleOnlyRestoresLocalStateAndClearsMarker() = fixture(Outcome.SUCCESS, phase = "stopped")
    @Test fun suspendedModuleIsNotStartedByDiscard() = fixture(Outcome.SUCCESS, phase = "suspended")
    @Test fun danglingOutboundRuleDoesNotDeadlockDiscard() = fixture(Outcome.SUCCESS, danglingOutbound = true)

    private fun fixture(initialOutcome: Outcome, phase: String = "connected", recreate: Boolean = false,
        danglingOutbound: Boolean = false) = runBlocking {
        check(!GroupLocalPreparation.pending())
        val originalRules = SagerDatabase.rulesDao.allRules()
        val original = BackupRestore.parse(org.json.JSONObject(
            io.nekohasekai.sagernet.utils.BackupHelper.doBackup().toString(Charsets.UTF_8)))
        val oldLauncher = RootModuleClient.commandProcess
        var activity: PolicyGroupsActivity? = null
        var outcome = initialOutcome
        var applied = false
        var confirmationSawJournal = false
        val beforeRevision = "a".repeat(64)
        val appliedRevision = "b".repeat(64)
        val mutations = java.util.Collections.synchronizedList(mutableListOf<String>())
        // 假模块与本 APK 配套：带上配套协议与模块码，否则启动前配套校验会按预期阻断。
        fun response(p: String, revision: String) = """{"schemaVersion":1,"ok":true,"state":{"phase":"$p","revision":"$revision","runningRevision":"$revision","moduleVersionCode":${io.nekohasekai.sagernet.bg.RootModuleBundle.requiredModuleVersion()},"configProtocol":${io.nekohasekai.sagernet.bg.RootModuleBundle.CONFIG_PROTOCOL}}}"""
        fun recoveryVisible(): Boolean {
            val menu = activity!!.findViewById<MaterialToolbar>(R.id.policy_toolbar).menu
            return (0 until menu.size()).any {
                menu.getItem(it).title == activity!!.getString(R.string.group_editor_recover) && menu.getItem(it).isVisible
            }
        }
        fun openPage(): PolicyGroupsActivity = instrumentation.startActivitySync(
            Intent(context, PolicyGroupsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as PolicyGroupsActivity
        fun awaitCondition(phase: String, predicate: () -> Boolean) {
            val deadline = android.os.SystemClock.uptimeMillis() + 8000
            while (android.os.SystemClock.uptimeMillis() < deadline) {
                if (predicate()) return
                android.os.SystemClock.sleep(40)
            }
            fail("Recovery UI did not reach the expected durable state ($phase): ${instrumentation.interactiveUiDiagnostics()}")
        }
        fun findNodesById(root: AccessibilityNodeInfo, id: String): List<AccessibilityNodeInfo> {
            val found = mutableListOf<AccessibilityNodeInfo>()
            fun visit(node: AccessibilityNodeInfo) {
                val matches = node.viewIdResourceName == id ||
                    node.viewIdResourceName?.endsWith(":${id.substringAfter(':')}") == true
                if (matches) {
                    found += node
                    return
                }
                for (index in 0 until node.childCount) {
                    node.getChild(index)?.let { child ->
                        visit(child)
                        if (!found.contains(child)) child.recycle()
                    }
                }
            }
            visit(root)
            return found
        }
        fun clickVisibleText(text: String, phase: String, resourceId: String? = null) {
            awaitCondition(phase) {
                val roots = instrumentation.interactiveUiRoots()
                val candidates = try {
                    roots.flatMap { root ->
                        try {
                            val nodes = if (resourceId == null) root.findAccessibilityNodeInfosByText(text)
                            else findNodesById(root, resourceId).ifEmpty {
                                // Some API 35 dialog roots omit view IDs even when
                                // FLAG_REPORT_VIEW_IDS is enabled; retain a text fallback.
                                root.findAccessibilityNodeInfosByText(text)
                            }
                            nodes.orEmpty().filter { node ->
                                val matches = node.isVisibleToUser && node.isEnabled &&
                                    node.packageName?.toString() == context.packageName &&
                                    if (resourceId != null) true else
                                        node.text?.toString()?.trim()?.equals(text.trim(), ignoreCase = true) == true
                                if (!matches) node.recycle()
                                matches
                            }
                        } finally { root.recycle() }
                    }
                } catch (_: RuntimeException) { emptyList() }
                try {
                    candidates.any { node ->
                        var current: AccessibilityNodeInfo? = node
                        var depth = 0
                        var clicked = false
                        while (current != null && depth < 4 && !clicked) {
                            clicked = current.isClickable && current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                            val parent = current.parent
                            if (current !== node) current.recycle()
                            current = parent
                            depth++
                        }
                        if (current !== node) current?.recycle()
                        if (clicked || candidates.size != 1) clicked else {
                            val bounds = Rect()
                            node.getBoundsInScreen(bounds)
                            if (bounds.isEmpty) false else {
                                val x = bounds.exactCenterX()
                                val y = bounds.exactCenterY()
                                val downTime = android.os.SystemClock.uptimeMillis()
                                val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0)
                                val up = MotionEvent.obtain(downTime, downTime + 1, MotionEvent.ACTION_UP, x, y, 0)
                                try {
                                    instrumentation.uiAutomation.injectInputEvent(down, true) &&
                                        instrumentation.uiAutomation.injectInputEvent(up, true)
                                } finally {
                                    down.recycle()
                                    up.recycle()
                                }
                            }
                        }
                    }
                } finally { candidates.forEach { it.recycle() } }
            }
        }
        val fixtureGroupId = 99124L
        // An enabled rule whose node was deleted is the state that used to deadlock discard: the
        // locked rebuild raised its outbound warning and the journal kept the barrier up forever.
        val danglingRuleId = 99126L
        // A unique persisted marker distinguishes this test's journal from any record that happens
        // to use the same fixture group ID; teardown must never infer ownership from the ID alone.
        val fixtureBaseline = """{"testJournalOwner":"${java.util.UUID.randomUUID()}"}"""
        try {
            val group = ProxyGroup(id = fixtureGroupId, name = "abandon-fixture", isSelector = true)
            val node = ProxyEntity(id = 99125, groupId = group.id).putBean(
                io.nekohasekai.sagernet.fmt.socks.SOCKSBean().apply {
                    initializeDefaultValues(); name = "fixture-node"; serverAddress = "192.0.2.1"; serverPort = 1080
                })
            BackupRestore.apply(BackupRestore.Plan(listOf(node), listOf(group), emptyList(), null), true, true, false)
            DataStore.serviceMode = Key.MODE_ROOT
            DataStore.globalCustomConfig = ""; DataStore.globalMode = false; DataStore.enableClashAPI = false
            DataStore.selectedProxy = node.id
            if (danglingOutbound) {
                SagerDatabase.rulesDao.insert(listOf(RuleEntity(id = danglingRuleId,
                    name = "abandon-fixture.invalid dangling outbound", userOrder = 1L, enabled = true,
                    outbound = 99127L, domains = "domain:abandon-fixture.invalid",
                    config = """{"action":"route"}""")))
            }
            val initial = GroupEditorService.load(group.id)
            GroupEditorStore.write(initial)
            GroupLocalPreparation(initial.copy(parameters = initial.parameters.copy(toleranceMs = 321))).prepare(fixtureBaseline)
            assertEquals(321, GroupEditorService.load(group.id).parameters.toleranceMs)
            RootModuleClient.invalidateStatusCache()
            RootModuleClient.commandProcess = { command ->
                when (command) {
                    "channel" -> throw IOException("channel_unavailable")
                    // Opening the page probes the Clash controller through root. The fixture has
                    // no running core, so the read-only probe fails closed and is not a mutation.
                    "clash endpoint" -> throw IOException("controller_unverified")
                    "status" -> {
                        if (applied) {
                            confirmationSawJournal = GroupLocalPreparation.pending()
                            when (outcome) {
                                Outcome.TIMEOUT_STATUS -> ReplyProcess(response("connected", appliedRevision), timeout = true)
                                Outcome.UNKNOWN_STATUS -> ReplyProcess(response("starting", appliedRevision))
                                Outcome.STALE_STATUS -> ReplyProcess(response("connected", beforeRevision))
                                else -> ReplyProcess(response("connected", appliedRevision))
                            }
                        } else ReplyProcess(response(phase, beforeRevision))
                    }
                    "config apply" -> {
                        mutations += command
                        if (outcome == Outcome.APPLY_FAILURE) throw IOException("revision_conflict")
                        applied = true
                        ReplyProcess(response("connected", appliedRevision))
                    }
                    else -> throw AssertionError("Discard must not issue $command")
                }
            }
            if (danglingOutbound) {
                // Arm and release the token first: the fixture must really be in the warned state,
                // otherwise this case would pass without ever reaching the discard barrier.
                val armed = RootModuleClient.prepareOutboundWarning(false)
                assertNotNull("Fixture must raise the outbound warning that blocked discard", armed)
                armed?.let { RootModuleClient.cancelOutboundWarning(it.requestToken) }
            }
            if (outcome == Outcome.SUCCESS) {
                val status = RootModuleClient.abandonGroupDraft()
                assertEquals(phase, status.phase)
                assertFalse(GroupLocalPreparation.pending())
                if (phase == "connected") assertTrue("Fresh confirmation must precede journal deletion", confirmationSawJournal)
                else assertTrue("Non-running modules must not be rebuilt or started", mutations.isEmpty())
                if (danglingOutbound) {
                    assertTrue("Discard must rebuild the pre-edit configuration", mutations.contains("config apply"))
                    // The escape hatch skips only its own rebuild; the normal path still asks.
                    val stillRequired = RootModuleClient.prepareOutboundWarning(false)
                    assertNotNull("The normal connect path must still require this warning", stillRequired)
                    stillRequired?.let { RootModuleClient.cancelOutboundWarning(it.requestToken) }
                }
            } else {
                try { RootModuleClient.abandonGroupDraft(); fail("Discard must not report success") }
                catch (_: IOException) { }
                assertTrue(GroupLocalPreparation.pending())
                assertEquals(initial, GroupEditorService.load(group.id))
                // A new reader can still decode and restore the persisted record after failure.
                assertEquals(group.id, GroupLocalPreparation.undoRecord().id)
                activity = openPage()
                instrumentation.runOnMainSync { assertTrue(recoveryVisible()) }
                if (recreate) {
                    instrumentation.runOnMainSync { activity!!.finish() }
                    instrumentation.waitForIdleSync()
                    activity = openPage()
                    instrumentation.runOnMainSync { assertTrue(recoveryVisible()) }
                    outcome = Outcome.SUCCESS
                    val abandonLabel = activity!!.getString(R.string.group_editor_abandon)
                    var overflowShown = false
                    instrumentation.runOnMainSync {
                        overflowShown = activity!!.findViewById<MaterialToolbar>(R.id.policy_toolbar).showOverflowMenu()
                    }
                    assertTrue("The abandon action must be available in the overflow menu", overflowShown)
                    // PopupWindow accessibility roots are not reliably exposed by API 35's
                    // emulator. Dispatch the same Toolbar menu item through MenuHost instead of
                    // falling back to coordinates; the confirmation dialog remains a real UI path.
                    var menuInvoked = false
                    instrumentation.runOnMainSync {
                        val toolbar = activity!!.findViewById<MaterialToolbar>(R.id.policy_toolbar)
                        toolbar.dismissPopupMenus()
                        val menu = toolbar.menu
                        val item = (0 until menu.size()).map { menu.getItem(it) }
                            .first { it.title == abandonLabel && it.isVisible }
                        menuInvoked = menu.performIdentifierAction(item.itemId, 0)
                    }
                    assertTrue("The abandon menu action must be dispatched", menuInvoked)
                    instrumentation.waitForIdleSync()
                    // Confirm the real dialog button, rather than bypassing the user's retry path.
                    // API 35 may expose the dialog window without exposing its accessibility
                    // subtree; the activity retains this actual Button view for instrumentation.
                    awaitCondition("confirmation dialog") { activity!!.activeAbandonDialog != null }
                    instrumentation.runOnMainSync {
                        checkNotNull(activity!!.activeAbandonDialog)
                            .getButton(android.content.DialogInterface.BUTTON_POSITIVE)
                            .performClick()
                    }
                    awaitCondition("journal cleared") { !GroupLocalPreparation.pending() }
                    awaitCondition("recovery action hidden after journal clear") {
                        var visible = true
                        instrumentation.runOnMainSync { visible = recoveryVisible() }
                        !visible
                    }
                }
            }
            if (GroupLocalPreparation.pending()) {
                outcome = Outcome.SUCCESS
                RootModuleClient.abandonGroupDraft()
                assertFalse("A successful public retry clears this fixture recovery", GroupLocalPreparation.pending())
            }
            assertEquals(initial, GroupEditorService.load(group.id))
        } finally {
            instrumentation.runOnMainSync { activity?.finish() }
            instrumentation.waitForIdleSync()
            RootModuleClient.commandProcess = oldLauncher
            RootModuleClient.invalidateStatusCache()
            // If an assertion interrupts the UI retry, clean only the journal whose unique marker
            // this fixture persisted. A matching group ID by itself is not proof of ownership.
            val pendingRecord = if (GroupLocalPreparation.pending())
                runCatching { GroupLocalPreparation.undoRecord() }.getOrNull() else null
            if (pendingRecord?.id == fixtureGroupId && pendingRecord.baseline == fixtureBaseline) {
                GroupLocalPreparation.restoreRecord(pendingRecord)
                GroupLocalPreparation.clearRecord()
            }
            // Restore the rule set this fixture inserted even when a foreign journal blocks the
            // full backup restore, so a failing run cannot leak an enabled dangling rule.
            if (danglingOutbound) {
                SagerDatabase.rulesDao.reset()
                SagerDatabase.rulesDao.insert(originalRules)
            }
            if (!GroupLocalPreparation.pending()) BackupRestore.apply(original, true, true, true)
        }
    }

    private class ReplyProcess(response: String, private val timeout: Boolean = false) : Process() {
        private val input = response.byteInputStream()
        override fun getInputStream() = input
        override fun getErrorStream() = java.io.ByteArrayInputStream(byteArrayOf())
        override fun getOutputStream() = java.io.ByteArrayOutputStream()
        override fun waitFor(): Int { if (timeout) Thread.sleep(60_000); return 0 }
        override fun exitValue() = 0
        override fun destroy() = Unit
    }
}
