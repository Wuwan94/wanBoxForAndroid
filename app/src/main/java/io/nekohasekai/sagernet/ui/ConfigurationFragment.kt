// @author 雾晚
package io.nekohasekai.sagernet.ui

import io.nekohasekai.sagernet.utils.BoundedInput

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Rect
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.SpannableStringBuilder
import android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
import android.text.format.Formatter
import android.text.style.ForegroundColorSpan
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.widget.PopupMenu
import androidx.appcompat.widget.SearchView
import androidx.appcompat.widget.Toolbar
import androidx.core.graphics.drawable.DrawableCompat
import androidx.core.net.toUri
import androidx.core.view.updatePadding
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.core.view.size
import androidx.core.widget.addTextChangedListener
import io.nekohasekai.sagernet.utils.LandingIpManager
import io.nekohasekai.sagernet.utils.Theme
import kotlinx.coroutines.delay
import kotlinx.coroutines.android.awaitFrame
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.preference.PreferenceDataStore
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.tabs.TabLayout
import com.google.android.material.tabs.TabLayoutMediator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import io.nekohasekai.sagernet.GroupOrder
import io.nekohasekai.sagernet.GroupType
import io.nekohasekai.sagernet.Key
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.SpeedTestDirection
import io.nekohasekai.sagernet.SpeedTestOutcome
import io.nekohasekai.sagernet.aidl.TrafficData
import io.nekohasekai.sagernet.bg.BaseService
import io.nekohasekai.sagernet.bg.proto.AndroidSpeedTestSession
import io.nekohasekai.sagernet.bg.proto.SpeedTestQueueRunner
import io.nekohasekai.sagernet.bg.proto.SpeedTestSnapshot
import io.nekohasekai.sagernet.bg.proto.UrlTest
import io.nekohasekai.sagernet.bg.proto.completedSpeedTestCount
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.GroupManager
import io.nekohasekai.sagernet.database.ProfileManager
import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.database.ProxyGroup
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.database.preference.OnPreferenceDataStoreChangeListener
import io.nekohasekai.sagernet.databinding.LayoutProfileListBinding
import io.nekohasekai.sagernet.databinding.LayoutProgressListBinding
import io.nekohasekai.sagernet.fmt.AbstractBean
import io.nekohasekai.sagernet.fmt.toUniversalLink
import io.nekohasekai.sagernet.group.ConfigurationImportCoordinator
import io.nekohasekai.sagernet.group.GroupUpdater
import io.nekohasekai.sagernet.group.ImportFailure
import io.nekohasekai.sagernet.group.RawUpdater
import io.nekohasekai.sagernet.ktx.FixedLinearLayoutManager
import io.nekohasekai.sagernet.ktx.FixedGridLayoutManager
import io.nekohasekai.sagernet.ktx.Logs
import io.nekohasekai.sagernet.ktx.SubscriptionFoundException
import io.nekohasekai.sagernet.ktx.alert
import io.nekohasekai.sagernet.ktx.app
import io.nekohasekai.sagernet.ktx.deduplicateProxies
import io.nekohasekai.sagernet.ktx.dp2px
import io.nekohasekai.sagernet.ktx.getColorAttr
import io.nekohasekai.sagernet.ktx.getColour
import io.nekohasekai.sagernet.ktx.onMainDispatcher
import io.nekohasekai.sagernet.ktx.readableMessage
import io.nekohasekai.sagernet.ktx.runOnMainDispatcher
import io.nekohasekai.sagernet.widget.SmoothFastScrollMath
import io.nekohasekai.sagernet.widget.SmoothFastScrollRecyclerView
import io.nekohasekai.sagernet.ktx.scrollTo
import io.nekohasekai.sagernet.ktx.showAllowingStateLoss
import io.nekohasekai.sagernet.ktx.snackbar
import io.nekohasekai.sagernet.ktx.safeSnackbar
import io.nekohasekai.sagernet.ktx.startFilesForResult
import io.nekohasekai.sagernet.ktx.tryToShow
import io.nekohasekai.sagernet.plugin.PluginManager
import io.nekohasekai.sagernet.ui.profile.ChainSettingsActivity
import io.nekohasekai.sagernet.ui.profile.BalancerSettingsActivity
import io.nekohasekai.sagernet.ui.profile.HttpSettingsActivity
import io.nekohasekai.sagernet.ui.profile.HysteriaSettingsActivity
import io.nekohasekai.sagernet.ui.profile.JuicitySettingsActivity
import io.nekohasekai.sagernet.ui.profile.MieruSettingsActivity
import io.nekohasekai.sagernet.ui.profile.NaiveSettingsActivity
import io.nekohasekai.sagernet.ui.profile.SSHSettingsActivity
import io.nekohasekai.sagernet.ui.profile.ShadowsocksSettingsActivity
import io.nekohasekai.sagernet.ui.profile.ShadowsocksRSettingsActivity
import io.nekohasekai.sagernet.ui.profile.SnellSettingsActivity
import io.nekohasekai.sagernet.ui.profile.SocksSettingsActivity
import io.nekohasekai.sagernet.ui.profile.TrojanGoSettingsActivity
import io.nekohasekai.sagernet.ui.profile.TrojanSettingsActivity
import io.nekohasekai.sagernet.ui.profile.TuicSettingsActivity
import io.nekohasekai.sagernet.ui.profile.VMessSettingsActivity
import io.nekohasekai.sagernet.ui.profile.WireGuardSettingsActivity
import io.nekohasekai.sagernet.widget.QRCodeDialog
import io.nekohasekai.sagernet.widget.UndoSnackbarManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.matsuri.nb4a.Protocols
import moe.matsuri.nb4a.proxy.anytls.AnyTLSSettingsActivity
import moe.matsuri.nb4a.proxy.config.ConfigSettingActivity
import moe.matsuri.nb4a.proxy.shadowtls.ShadowTLSSettingsActivity
import moe.matsuri.nb4a.utils.toBytesString
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.collections.set
import androidx.appcompat.app.AlertDialog
import io.nekohasekai.sagernet.database.SubscriptionBean
import kotlin.math.abs

internal enum class MoreMenuWaitAction { CANCEL, OPEN, OPEN_WITH_TIMEOUT_FALLBACK }

internal fun moreMenuActionAfterWait(stable: Boolean, attached: Boolean, cancelled: Boolean): MoreMenuWaitAction =
    when {
        cancelled || !attached -> MoreMenuWaitAction.CANCEL
        stable -> MoreMenuWaitAction.OPEN
        else -> MoreMenuWaitAction.OPEN_WITH_TIMEOUT_FALLBACK
    }

internal enum class MoreMenuTapAction { OPEN_NOW, DEFER_UNTIL_IME_SETTLES }

/**
 * More is a submenu item, and AppCompat's MenuBuilder.performItemAction opens a submenu's popup
 * right after onMenuItemClick returns, whatever it returned. The IME gate therefore has to decide
 * at tap time: let that synchronous open happen (window already settled, or a second tap that asks
 * to stop waiting), or suppress it and open once the IME has left. Opening while the IME is still
 * laid out lets WindowManager clamp the tall popup into the IME-reduced frame, which pushes its
 * first row up over the Toolbar (PR #254, Verify Android run 52523324051).
 */
internal fun moreMenuTapAction(waitPending: Boolean, windowSettled: Boolean): MoreMenuTapAction =
    if (waitPending || windowSettled) MoreMenuTapAction.OPEN_NOW else MoreMenuTapAction.DEFER_UNTIL_IME_SETTLES

class ConfigurationFragment @JvmOverloads constructor(
    val select: Boolean = false,
    val selectedItem: ProxyEntity? = null,
    val titleRes: Int = 0,
    val multiSelect: Boolean = false,
    val initialSelectedIds: LongArray? = null,
    val excludedIds: LongArray? = null
) : ToolbarFragment(R.layout.layout_group_list),
    PopupMenu.OnMenuItemClickListener,
    Toolbar.OnMenuItemClickListener,
    SearchView.OnQueryTextListener,
    OnPreferenceDataStoreChangeListener {

    interface SelectCallback {
        fun returnProfile(profileId: Long)
        fun onProfileToggled(profileId: Long, isSelected: Boolean, totalSelected: Int) {}
    }

    companion object {
        /** Synthetic ProxyGroup ID used for the "All Groups" tab. Must be negative to avoid DB collision. */
        const val ALL_GROUPS_SENTINEL_ID = -1L

        /**
         * Reserved stable item ID for ViewPager2 FragmentStateAdapter.
         * RecyclerView.NO_ID is -1L, matching ALL_GROUPS_SENTINEL_ID and causing
         * FragmentStateAdapter.updateFragmentMaxLifecycle() to short-circuit on initial page 0.
         */
        const val PAGER_STABLE_ALL_GROUPS_ID = Long.MIN_VALUE

        @JvmStatic
        fun pagerStableIdOf(groupId: Long): Long {
            return if (groupId == ALL_GROUPS_SENTINEL_ID) PAGER_STABLE_ALL_GROUPS_ID else groupId
        }
    }

    private fun runOnDefaultDispatcher(block: suspend kotlinx.coroutines.CoroutineScope.() -> Unit): kotlinx.coroutines.Job =
        viewLifecycleOwner.lifecycleScope.launch(kotlinx.coroutines.Dispatchers.Default, block = block)

    private fun runOnMainDispatcher(block: suspend kotlinx.coroutines.CoroutineScope.() -> Unit): Job? =
        viewLifecycleOwnerLiveData.value?.lifecycleScope?.launch(Dispatchers.Main.immediate, block = block)

    private var pagerAdapter: GroupPagerAdapter? = null
    var adapter: GroupPagerAdapter
        get() = requireNotNull(pagerAdapter)
        set(value) { pagerAdapter = value }
    private var tabLayoutView: TabLayout? = null
    var tabLayout: TabLayout
        get() = requireNotNull(tabLayoutView)
        set(value) { tabLayoutView = value }
    private var groupPagerView: ViewPager2? = null
    var groupPager: ViewPager2
        get() = requireNotNull(groupPagerView)
        set(value) { groupPagerView = value }
    private var tabMediator: TabLayoutMediator? = null

    val alwaysShowAddress get() = ProfileListPrefs.alwaysShowAddress

    val multiSelectedIds = java.util.Collections.synchronizedSet(LinkedHashSet<Long>()).apply {
        if (initialSelectedIds != null) {
            addAll(initialSelectedIds.toList())
        }
    }

    fun toggleMultiSelected(profileId: Long) {
        val isNowSelected: Boolean
        val count: Int
        synchronized(multiSelectedIds) {
            if (multiSelectedIds.contains(profileId)) {
                multiSelectedIds.remove(profileId)
                isNowSelected = false
            } else {
                multiSelectedIds.add(profileId)
                isNowSelected = true
            }
            count = multiSelectedIds.size
        }
        if (pagerAdapter != null) {
            adapter.groupFragments.values.forEach { fragment ->
                fragment.adapter?.refreshProfileState(setOf(profileId))
            }
        }
        (activity as? SelectCallback)?.onProfileToggled(profileId, isNowSelected, count)
    }

    @Volatile
    private var selectedProxySnapshot = selectedItem?.id ?: 0L

    var currentSearchQuery: String = ""

    @Volatile
    private var currentProfileSnapshot = 0L

    @Volatile
    private var serviceStartedSnapshot = DataStore.serviceState.started

    private data class ProfileStateSnapshot(
        val selectedProxy: Long,
        val currentProfile: Long,
        val serviceStarted: Boolean,
    )

    private val profileStateRequests = Channel<Long>(Channel.CONFLATED)
    private val profileStateGeneration = AtomicLong()
    private val profileStateInitialized = CompletableDeferred<Unit>()
    private var speedTestJob: Job? = null
    /** 批 A-2：批量测速在 Activity 级 ViewModel 里执行，旋转/切页不取消。 */
    val nodeTests: NodeTestViewModel by activityViewModels()
    private val nodeTestListener = NodeTestViewModel.Listener { event -> onNodeTestChanged(event) }
    private var testPanel: NodeTestPanel? = null
    /** 底部测速面板占用的高度；列表据此加底部留白，保证最后一行可滚到面板之上。 */
    internal var testPanelInset = 0
        private set
    /** 「按延迟排序（仅本次）」：只影响当前展示顺序，面板关闭或开始新一轮即失效，不写设置/数据库。 */
    @Volatile internal var sortByDelayOnce = false
        private set
    /**
     * 批 B-1：主节点页「多选批量」模式。与构造参数 [multiSelect]（节点选择器用）完全分开：
     * 勾选只改这里的集合与行上的勾选图标，不切换节点、不写数据库。
     */
    var isNodeBatchMode = false
        private set
    val nodeBatch = NodeBatchSelection()
    private var nodeBatchSavedVisibility: Map<Int, Boolean> = emptyMap()
    private val nodeBatchHiddenItems = intArrayOf(R.id.action_add, R.id.action_misc, R.id.action_minimal_refresh)
    private var speedTestRunner: SpeedTestQueueRunner<ProxyEntity>? = null
    private var speedTestDialog: AlertDialog? = null
    private var speedTestHidden = false

    fun refreshProfileState() {
        lifecycleScope.launch(Dispatchers.Main.immediate) {
            val generation = profileStateGeneration.incrementAndGet()
            profileStateRequests.trySend(generation)
        }
    }

    /** UI 重设计批次 3：最近一次节点切换意图（切换中／失败保留原节点），由 SagerNet 串行切换通道发布。 */
    @Volatile
    var profileSwitchSnapshot: ProfileSwitchState = ProfileSwitchState.Idle
        private set

    private fun startProfileSwitchObserver() {
        lifecycleScope.launch(Dispatchers.Main.immediate) {
            SagerNet.profileSwitchState.collect { state ->
                val previous = profileSwitchSnapshot
                profileSwitchSnapshot = state
                val changed = buildSet {
                    for (s in listOf(previous, state)) when (s) {
                        is ProfileSwitchState.Switching -> add(s.target)
                        is ProfileSwitchState.Failed -> { add(s.target); add(s.kept) }
                        ProfileSwitchState.Idle -> Unit
                    }
                    add(selectedProxySnapshot)
                }.filter { it > 0L }.toSet()
                if (pagerAdapter != null) adapter.groupFragments.values.forEach { fragment ->
                    fragment.adapter?.refreshProfileState(changed)
                }
                // 结束后重新读取模块确认的选择，刷新新旧节点
                if (state !is ProfileSwitchState.Switching) refreshProfileState()
            }
        }
    }

    /** 非多选时节点行的选择标记：以模块确认的选择为准。 */
    fun selectionMark(profileId: Long): NodeSelectionMark = NodeRowState.mark(
        id = profileId,
        confirmedSelected = selectedProxySnapshot,
        currentProfile = currentProfileSnapshot,
        connected = serviceStartedSnapshot && DataStore.serviceState.connected,
        switch = if (select) ProfileSwitchState.Idle else profileSwitchSnapshot,
    )

    private fun startProfileStateActor() {
        lifecycleScope.launch(Dispatchers.Main.immediate) {
            for (generation in profileStateRequests) {
                val snapshot = try {
                    withContext(Dispatchers.IO) {
                        ProfileStateSnapshot(
                            selectedProxy = selectedItem?.id ?: DataStore.selectedProxy,
                            currentProfile = DataStore.currentProfile,
                            serviceStarted = DataStore.serviceState.started,
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Logs.w(e)
                    if (generation == profileStateGeneration.get()) {
                        profileStateInitialized.complete(Unit)
                    }
                    continue
                }
                if (generation != profileStateGeneration.get()) continue
                updateProfileStateSnapshots(
                    snapshot.selectedProxy,
                    snapshot.currentProfile,
                    snapshot.serviceStarted,
                )
                profileStateInitialized.complete(Unit)
            }
        }
    }

    private fun updateProfileStateSnapshots(
        selectedProxy: Long,
        currentProfile: Long,
        serviceStarted: Boolean,
    ) {
        val changedIds = mutableSetOf<Long>()
        if (selectedProxySnapshot != selectedProxy) {
            changedIds.add(selectedProxySnapshot)
            changedIds.add(selectedProxy)
        }
        if (currentProfileSnapshot != currentProfile) {
            changedIds.add(currentProfileSnapshot)
            changedIds.add(currentProfile)
        }
        if (serviceStartedSnapshot != serviceStarted) {
            changedIds.add(selectedProxySnapshot)
            changedIds.add(currentProfileSnapshot)
            changedIds.add(selectedProxy)
            changedIds.add(currentProfile)
            // B5（N1）：服务在本页停下后，提示节点、订阅与规则仍可浏览、编辑与测速。
            if (serviceStartedSnapshot && !serviceStarted) safeSnackbar(R.string.stopped_nodes_hint)
        }
        changedIds.removeAll { it <= 0L }

        selectedProxySnapshot = selectedProxy
        currentProfileSnapshot = currentProfile
        serviceStartedSnapshot = serviceStarted

        if (changedIds.isEmpty() || pagerAdapter == null) return
        adapter.groupFragments.values.forEach { fragment ->
            fragment.adapter?.refreshProfileState(changedIds)
        }
    }

    fun isSelectedProfile(profileId: Long) = if (multiSelect) multiSelectedIds.contains(profileId) else selectedProxySnapshot == profileId

    private fun isCurrentProfile(profileId: Long) = currentProfileSnapshot == profileId

    private fun isCurrentGroupPagerAdapter(candidate: GroupPagerAdapter): Boolean {
        return groupPagerView != null && pagerAdapter != null && adapter === candidate
    }

    fun getCurrentGroupFragment(): GroupFragment? {
        return try {
            if (pagerAdapter == null) return null
            val pos = if (groupPagerView != null) groupPager.currentItem else adapter.selectedGroupIndex
            val group = adapter.groupList.getOrNull(pos) ?: return null
            val stableId = pagerStableIdOf(group.id)
            adapter.groupFragments[group.id]
                ?: (childFragmentManager.findFragmentByTag("f$stableId") as? GroupFragment)
        } catch (e: Exception) {
            Logs.e(e)
            null
        }
    }

    private fun toggleDisplayPanel() {
        view?.findViewById<View>(R.id.node_display_panel)?.let { it.isVisible = !it.isVisible }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("display_panel", view?.findViewById<View>(R.id.node_display_panel)?.isVisible == true)
        super.onSaveInstanceState(outState)
    }

    private fun refreshNodeSummary() {
        viewLifecycleOwner.lifecycleScope.launch {
            val summary = withContext(Dispatchers.IO) {
                val groups = SagerDatabase.groupDao.allGroups()
                groups.count { it.type == GroupType.SUBSCRIPTION } to SagerDatabase.proxyDao.getAll().size
            }
            view?.findViewById<TextView>(R.id.nodes_summary)?.text = getString(R.string.minimal_overview, summary.first, summary.second)
        }
    }

    // preview.18 UI 改造：显示设置变更后刷新
    fun onDisplaySettingsChanged() {
        refreshListPrefs(forceLayout = true)
    }

    // Batch 4b: display-layer source label for a group (never a routing key).
    internal fun groupSourceLabel(type: Int): String = getString(
        if (type == GroupType.SUBSCRIPTION) R.string.resource_source_subscription
        else R.string.resource_source_local
    )

    // Batch 4b: pager tab labels with duplicate group names disambiguated by
    // source, then by stable group ID. The "All" sentinel keeps its own name.
    internal fun groupTabLabels(): Map<Long, String> {
        if (pagerAdapter == null) return emptyMap()
        val items = adapter.groupList
            .filter { it.id != ALL_GROUPS_SENTINEL_ID }
            .map { ResourceDisplayLabels.Item(it.id, it.displayName(), groupSourceLabel(it.type)) }
        return ResourceDisplayLabels.labels(items)
    }

    // Batch 4b: pager groups without throwing when the pager is not ready.
    internal fun pagerGroupsOrEmpty(): List<ProxyGroup> =
        if (pagerAdapter == null) emptyList() else adapter.groupList

    // Batch 4b: subscription updates (single / selected / all) reachable from
    // the unified resource page. Only the presentation entry is new; the
    // update itself always goes through GroupUpdater like the subscriptions
    // tab does, and local groups are never planned as targets.
    private fun currentPagerGroup(): ProxyGroup? {
        if (pagerAdapter == null) return null
        val pos = if (groupPagerView != null) groupPager.currentItem else adapter.selectedGroupIndex
        return adapter.groupList.getOrNull(pos)
    }

    private fun planTargets(
        groups: List<ProxyGroup>,
        scope: ResourceDisplayLabels.UpdateScope,
        currentGroupId: Long = 0L,
        selectedGroupIds: Set<Long> = emptySet(),
    ): List<ProxyGroup> {
        val targetIds = ResourceDisplayLabels.planUpdateTargets(
            groups.filter { it.id != ALL_GROUPS_SENTINEL_ID }
                .map { ResourceDisplayLabels.GroupRef(it.id, it.type) },
            scope, currentGroupId, selectedGroupIds,
        )
        return groups.filter { it.id in targetIds }
    }

    private fun updateCurrentSubscription() {
        val group = currentPagerGroup()
        val targets = if (group == null) emptyList() else planTargets(
            adapter.groupList, ResourceDisplayLabels.UpdateScope.SINGLE, currentGroupId = group.id,
        )
        if (targets.isEmpty()) {
            snackbar(getString(R.string.resource_update_not_subscription)).show()
        } else {
            runSubscriptionUpdates(targets)
        }
    }

    private fun updateSelectedSubscriptions() {
        runOnDefaultDispatcher {
            val groups = SagerDatabase.groupDao.subscriptions()
            onMainDispatcher {
                if (groups.isEmpty()) {
                    snackbar(getString(R.string.resource_no_subscriptions)).show()
                    return@onMainDispatcher
                }
                val labels = ResourceDisplayLabels.labels(
                    groups.map {
                        ResourceDisplayLabels.Item(it.id, it.displayName(), groupSourceLabel(it.type))
                    }
                )
                val names = groups.map { labels[it.id] ?: it.displayName() }.toTypedArray()
                val checked = BooleanArray(groups.size)
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.resource_update_selected_subscriptions)
                    .setMultiChoiceItems(names, checked) { _, which, isChecked ->
                        checked[which] = isChecked
                    }
                    .setPositiveButton(R.string.yes) { _, _ ->
                        val selectedIds = groups.filterIndexed { index, _ -> checked[index] }
                            .map { it.id }.toSet()
                        val targets = planTargets(
                            groups, ResourceDisplayLabels.UpdateScope.SELECTED,
                            selectedGroupIds = selectedIds,
                        )
                        if (targets.isEmpty()) {
                            snackbar(getString(R.string.resource_select_none)).show()
                        } else {
                            runSubscriptionUpdates(targets)
                        }
                    }
                    .setNegativeButton(R.string.no, null)
                    .show()
            }
        }
    }

    private fun updateAllSubscriptions() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.confirm)
            .setMessage(R.string.update_all_subscription)
            .setPositiveButton(R.string.yes) { _, _ ->
                runOnDefaultDispatcher {
                    val groups = SagerDatabase.groupDao.subscriptions()
                    val targets = planTargets(groups, ResourceDisplayLabels.UpdateScope.ALL)
                    onMainDispatcher {
                        if (targets.isEmpty()) {
                            snackbar(getString(R.string.resource_no_subscriptions)).show()
                        } else {
                            runSubscriptionUpdates(targets)
                        }
                    }
                }
            }
            .setNegativeButton(R.string.no, null)
            .show()
    }

    private fun runSubscriptionUpdates(targets: List<ProxyGroup>) {
        if (targets.isEmpty()) return
        val ctx = context ?: return
        val labels = ResourceDisplayLabels.labels(
            targets.map {
                ResourceDisplayLabels.Item(it.id, it.displayName(), groupSourceLabel(it.type))
            }
        )
        val messageView = TextView(ctx).apply {
            setPadding(dp2px(24), dp2px(20), dp2px(24), 0)
        }
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            addView(messageView)
            addView(
                ProgressBar(ctx).apply { isIndeterminate = true },
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply {
                    gravity = android.view.Gravity.CENTER_HORIZONTAL
                    topMargin = dp2px(12)
                    bottomMargin = dp2px(20)
                },
            )
        }
        val dialog = MaterialAlertDialogBuilder(ctx)
            .setView(container)
            .setCancelable(false)
            .create()
        dialog.show()
        runOnDefaultDispatcher {
            var success = 0
            val failures = mutableListOf<String>()
            targets.forEachIndexed { index, group ->
                val label = labels[group.id] ?: group.displayName()
                onMainDispatcher {
                    messageView.text = getString(
                        R.string.resource_update_progress, label, index + 1, targets.size,
                    )
                }
                val ok = try {
                    GroupUpdater.executeUpdate(group, true) == GroupUpdater.UpdateOutcome.SUCCESS
                } catch (e: Exception) {
                    Logs.w("Resource page update failed for ${group.displayName()}: ${e.readableMessage}")
                    false
                }
                if (ok) success++ else failures += label
            }
            onMainDispatcher {
                dialog.dismiss()
                if (failures.isEmpty()) {
                    safeSnackbar(getString(R.string.resource_update_all_done, success))
                } else {
                    val resultCtx = context ?: MessageStore.getCurrentActivity()
                    if (resultCtx != null) {
                        MaterialAlertDialogBuilder(resultCtx)
                            .setTitle(R.string.resource_update_failed_title)
                            .setMessage(
                                getString(R.string.resource_update_result, success, failures.size) +
                                    "\n" + failures.joinToString("\n")
                            )
                            .setPositiveButton(android.R.string.ok, null)
                            .show()
                    }
                }
            }
        }
    }

    private fun refreshListPrefs(forceLayout: Boolean = false) {
        viewLifecycleOwner.lifecycleScope.launch {
            // DataStore reads stay on IO; only the rebind/relayout decision comes back to main.
            val change = withContext(Dispatchers.IO) { ProfileListPrefs.refresh() }
            val visible = pagerAdapter?.groupFragments?.values?.filter { it.view != null }.orEmpty()
            when {
                forceLayout || change == ProfileListPrefsChange.RELAYOUT ->
                    visible.forEach { it.switchLayoutMode() }
                // @author 雾晚: 设置页切换「始终显示地址」后返回，已有卡片立即按新设置重绑。
                change == ProfileListPrefsChange.REBIND ->
                    visible.forEach { it.adapter?.notifyDataSetChanged() }
                else -> Unit
            }
        }
    }

    private var isUserInteractingWithPager = false

    private var groupPagerAligner: GroupPagerAligner? = null

    /** 分组页空闲时若当前页没有贴齐（left≠0 或残留位移），立即对齐到当前页；拖动/惯性滚动中不干预。 */
    private fun realignGroupPager() {
        groupPagerAligner?.realign()
    }

    val updateSelectedCallback = object : ViewPager2.OnPageChangeCallback() {
        override fun onPageScrollStateChanged(state: Int) {
            isUserInteractingWithPager = (state == ViewPager2.SCROLL_STATE_DRAGGING || state == ViewPager2.SCROLL_STATE_SETTLING)
            if (state == ViewPager2.SCROLL_STATE_IDLE) realignGroupPager()
        }

        override fun onPageSelected(position: Int) {
            if (adapter.groupList.size > position) {
                val group = adapter.groupList[position]
                adapter.selectedGroupIndex = position
                updateToolbarMenuTitles()
                if (currentSearchQuery.isNotEmpty()) {
                    getCurrentGroupFragment()?.adapter?.filter(currentSearchQuery)
                }
                // Skip updating DataStore.selectedGroup for the synthetic "All" tab
                if (group.id == ALL_GROUPS_SENTINEL_ID) return
                if (DataStore.selectedGroup != group.id) {
                    DataStore.selectedGroup = group.id
                }
            }
        }
    }

    val isSearchActive: Boolean
        get() {
            val searchItem = if (isToolbarInitialized) toolbar.menu.findItem(R.id.action_search) else null
            val searchView = (searchItem?.actionView as? SearchView) ?: (if (isToolbarInitialized) toolbar.findViewById<SearchView>(R.id.action_search) else null)
            return searchView != null && !searchView.isIconified
        }

    private var searchJob: Job? = null

    override fun onQueryTextChange(query: String): Boolean {
        currentSearchQuery = query
        searchJob?.cancel()
        searchJob = viewLifecycleOwner.lifecycleScope.launch {
            if (query.isNotBlank()) {
                delay(180)
            }
            val groupFragment = getCurrentGroupFragment() ?: return@launch
            val adapter = groupFragment.adapter ?: return@launch
            adapter.filter(query)
            updateToolbarMenuTitles()
        }
        return true
    }

    override fun onQueryTextSubmit(query: String): Boolean {
        currentSearchQuery = query
        searchJob?.cancel()
        getCurrentGroupFragment()?.adapter?.filter(query)
        updateToolbarMenuTitles()
        return true
    }

    private fun showGroupSettingsConfirmDialog(group: ProxyGroup) {
        if (!isAdded || isDetached) return
        val ctx = context ?: return
        MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.enter_group_settings_title)
            .setMessage(getString(R.string.enter_group_settings_message, group.displayName()))
            .setPositiveButton(R.string.enter) { _, _ ->
                startActivity(Intent(ctx, GroupSettingsActivity::class.java).apply {
                    putExtra(GroupSettingsActivity.EXTRA_GROUP_ID, group.id)
                })
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun tintMenuIcons(menu: Menu, color: Int) {
        for (i in 0 until menu.size()) {
            val item = menu.getItem(i)
            item.icon?.let {
                val tinted = it.mutate()
                DrawableCompat.setTint(tinted, color)
                item.icon = tinted
            }
        }
    }

    private fun updateToolbarMenuTitles() {
        if (!isToolbarInitialized) return
        val isAll = isCurrentAllGroups()
        val isSearching = currentSearchQuery.isNotBlank()
        // 批 A-1：仅主节点页显示；无选中时仍可点，点击给出提示而不是无响应。
        toolbar.menu.findItem(R.id.action_locate_selected)?.isVisible = !select
        toolbar.menu.findItem(R.id.action_batch_multiselect)?.isVisible = !select
        updateTestProgressMenu()
        // 批 B-1：搜索开合、切页签会改标题与顶栏项，多选中再按批量模式覆盖一次。
        if (isNodeBatchMode) renderNodeBatchChrome()
        val exportItem = toolbar.menu.findItem(R.id.action_export)
        if (isSearching) {
            exportItem?.setTitle(R.string.menu_export_search_results)
        } else if (isAll) {
            exportItem?.setTitle(R.string.menu_export_all)
        } else {
            exportItem?.setTitle(R.string.menu_export_group)
        }
        if (isAll) {
            toolbar.menu.findItem(R.id.action_connection_url_test)?.setTitle(R.string.menu_url_test_all)
            toolbar.menu.findItem(R.id.action_speed_test_group)?.setTitle(R.string.menu_speed_test_all)
            toolbar.menu.findItem(R.id.action_clear_traffic_statistics)?.setTitle(R.string.menu_clear_traffic_all)
            toolbar.menu.findItem(R.id.action_remove_duplicate)?.setTitle(R.string.menu_remove_duplicate_all)
            toolbar.menu.findItem(R.id.action_connection_test_clear_results)?.setTitle(R.string.menu_clear_results_all)
            toolbar.menu.findItem(R.id.action_connection_test_delete_unavailable)?.setTitle(R.string.menu_delete_unavailable_all)
        } else {
            toolbar.menu.findItem(R.id.action_connection_url_test)?.setTitle(R.string.connection_test_url_test)
            toolbar.menu.findItem(R.id.action_speed_test_group)?.setTitle(R.string.speed_test_group)
            toolbar.menu.findItem(R.id.action_clear_traffic_statistics)?.setTitle(R.string.clear_traffic_statistics)
            toolbar.menu.findItem(R.id.action_remove_duplicate)?.setTitle(R.string.remove_duplicate)
            toolbar.menu.findItem(R.id.action_connection_test_clear_results)?.setTitle(R.string.connection_test_clear_results)
            toolbar.menu.findItem(R.id.action_connection_test_delete_unavailable)?.setTitle(R.string.connection_test_delete_unavailable)
        }
    }

    private fun showSoftKeyboard(view: View?) {
        if (view == null) return
        cancelPendingSoftKeyboardShow()
        val request = object : Runnable {
            override fun run() {
                if (pendingSoftKeyboardShow !== this) return
                pendingSoftKeyboardShow = null
                pendingSoftKeyboardView = null
                if (!isAdded || !view.isAttachedToWindow) return
                view.requestFocus()
                val imm = view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                imm?.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
                activity?.window?.let { win ->
                    WindowCompat.getInsetsController(win, view).show(WindowInsetsCompat.Type.ime())
                }
            }
        }
        pendingSoftKeyboardView = view
        pendingSoftKeyboardShow = request
        view.post(request)
    }

    private var pendingSoftKeyboardView: View? = null
    private var pendingSoftKeyboardShow: Runnable? = null
    private var moreMenuOpenJob: Job? = null
    private var dispatchingStabilizedMoreMenu = false
    private var suppressedMoreSubmenuItems: List<MenuItem> = emptyList()

    private fun cancelPendingSoftKeyboardShow() {
        val target = pendingSoftKeyboardView
        val request = pendingSoftKeyboardShow
        if (target != null && request != null) target.removeCallbacks(request)
        pendingSoftKeyboardView = null
        pendingSoftKeyboardShow = null
    }

    private fun dispatchMoreMenu(anchor: View) {
        restoreSuppressedMoreSubmenu()
        if (!isAdded || isDetached || view == null || !anchor.isAttachedToWindow) return
        dispatchingStabilizedMoreMenu = true
        try {
            toolbar.menu.performIdentifierAction(R.id.action_misc, 0)
        } finally {
            dispatchingStabilizedMoreMenu = false
        }
    }

    /**
     * Called from onMenuItemClick for a user tap on More. Returns after deciding whether the
     * synchronous submenu open that AppCompat performs next may happen (see [moreMenuTapAction]).
     */
    private fun onMoreMenuTapped(item: MenuItem, anchor: View) {
        cancelPendingSoftKeyboardShow()
        val waitPending = moreMenuOpenJob?.isActive == true
        val decorView = activity?.window?.decorView
        val settled = decorView != null && isMoreMenuWindowSettled(decorView, Rect().also(decorView::getWindowVisibleDisplayFrame))
        when (moreMenuTapAction(waitPending, settled)) {
            MoreMenuTapAction.OPEN_NOW -> {
                // A second tap while waiting is an explicit request, not a tap to swallow:
                // cancel the pending settle wait; AppCompat opens the submenu right after this returns.
                moreMenuOpenJob?.cancel()
                moreMenuOpenJob = null
                restoreSuppressedMoreSubmenu()
            }
            MoreMenuTapAction.DEFER_UNTIL_IME_SETTLES -> {
                suppressSynchronousMoreSubmenu(item)
                openMoreMenuAfterImeSettles(anchor)
            }
        }
    }

    /**
     * ActionMenuPresenter.onSubMenuSelected opens nothing for a submenu without visible items. Hide
     * More's items for the one synchronous dispatch that follows onMenuItemClick and restore them on
     * the next main-loop turn (or earlier, when the stabilized open dispatches first).
     */
    private fun suppressSynchronousMoreSubmenu(item: MenuItem) {
        restoreSuppressedMoreSubmenu()
        val subMenu = item.subMenu ?: return
        val hidden = (0 until subMenu.size()).map { subMenu.getItem(it) }.filter { it.isVisible }
        hidden.forEach { it.isVisible = false }
        suppressedMoreSubmenuItems = hidden
        toolbar.post { restoreSuppressedMoreSubmenu() }
    }

    private fun restoreSuppressedMoreSubmenu() {
        val hidden = suppressedMoreSubmenuItems
        if (hidden.isEmpty()) return
        suppressedMoreSubmenuItems = emptyList()
        hidden.forEach { it.isVisible = true }
    }

    private fun isMoreMenuWindowSettled(decorView: View, visibleFrame: Rect): Boolean {
        val insets = ViewCompat.getRootWindowInsets(decorView)
        val systemBarsBottom = insets
            ?.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.systemBars())
            ?.bottom
        val baselineBottom = systemBarsBottom?.let { decorView.height - it }
        val imeHidden = insets?.let {
            !it.isVisible(WindowInsetsCompat.Type.ime()) &&
                it.getInsets(WindowInsetsCompat.Type.ime()).bottom == 0
        } == true
        val frameAtBaseline = baselineBottom != null && visibleFrame.bottom >= baselineBottom
        return imeHidden && frameAtBaseline
    }

    private fun openMoreMenuAfterImeSettles(anchor: View) {
        cancelPendingSoftKeyboardShow()
        val window = activity?.window ?: return
        val imm = anchor.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(anchor.windowToken, 0)
        WindowCompat.getInsetsController(window, anchor).hide(WindowInsetsCompat.Type.ime())

        moreMenuOpenJob = viewLifecycleOwner.lifecycleScope.launch(Dispatchers.Main.immediate) {
            val stable = awaitMoreMenuWindowStable(anchor)
            val attached = isAdded && !isDetached && view != null && anchor.isAttachedToWindow
            when (moreMenuActionAfterWait(stable, attached, cancelled = false)) {
                MoreMenuWaitAction.CANCEL -> return@launch
                MoreMenuWaitAction.OPEN -> dispatchMoreMenu(anchor)
                MoreMenuWaitAction.OPEN_WITH_TIMEOUT_FALLBACK -> {
                    Logs.w("Nodes More menu window did not stabilize in time; opening with fallback")
                    dispatchMoreMenu(anchor)
                }
            }
        }
    }

    private suspend fun awaitMoreMenuWindowStable(anchor: View): Boolean {
        val decorView = activity?.window?.decorView ?: return false
        var previousFrame: Rect? = null
        var stableFrames = 0
        repeat(180) {
            if (!isAdded || isDetached || view == null || !anchor.isAttachedToWindow) return false
            val visibleFrame = Rect().also(decorView::getWindowVisibleDisplayFrame)
            val settled = isMoreMenuWindowSettled(decorView, visibleFrame)
            stableFrames = if (settled && visibleFrame == previousFrame) {
                stableFrames + 1
            } else if (settled) {
                1
            } else {
                0
            }
            if (stableFrames >= 3) return true
            previousFrame = Rect(visibleFrame)
            delay(16L)
        }
        return false
    }

    private fun updateSearchMaxWidth(searchView: SearchView) {
        if (!isToolbarInitialized) return
        if (searchView.isIconified) {
            searchView.maxWidth = dp2px(48)
            return
        }
        val tbWidth = toolbar.width
        if (tbWidth > 0) {
            val maxW = (tbWidth - dp2px(112)).coerceAtLeast(dp2px(160))
            if (searchView.maxWidth != maxW) {
                searchView.maxWidth = maxW
            }
        } else {
            toolbar.post {
                if (isAdded && !isDetached && isToolbarInitialized) {
                    if (searchView.isIconified) {
                        searchView.maxWidth = dp2px(48)
                        return@post
                    }
                    val postW = toolbar.width
                    if (postW > 0) {
                        val maxW = (postW - dp2px(112)).coerceAtLeast(dp2px(160))
                        if (searchView.maxWidth != maxW) {
                            searchView.maxWidth = maxW
                        }
                    }
                }
            }
        }
    }

    private fun styleSearchView(searchView: SearchView) {
        val ctx = context ?: return
        val textColor = Theme.chromeTextColor(ctx)
        val hintColor = ctx.getColorAttr(android.R.attr.textColorSecondary)
        val editText = searchView.findViewById<SearchView.SearchAutoComplete>(androidx.appcompat.R.id.search_src_text)
        editText?.setTextColor(textColor)
        editText?.setHintTextColor(hintColor)
        editText?.imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_FULLSCREEN

        searchView.setOnQueryTextFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                showSoftKeyboard(editText)
            }
        }
        editText?.setOnClickListener {
            showSoftKeyboard(editText)
        }

        val closeBtn = searchView.findViewById<ImageView>(androidx.appcompat.R.id.search_close_btn)
        closeBtn?.setColorFilter(textColor)

        // Ensure close button stays visible while search is active
        editText?.addTextChangedListener {
            if (!searchView.isIconified) {
                closeBtn?.visibility = View.VISIBLE
            }
        }

        closeBtn?.setOnClickListener {
            val text = editText?.text?.toString().orEmpty()
            if (text.isNotEmpty()) {
                editText?.setText("")
                currentSearchQuery = ""
                searchJob?.cancel()
                getCurrentGroupFragment()?.adapter?.filter("")
                updateToolbarMenuTitles()
                closeBtn.post {
                    if (!searchView.isIconified) {
                        closeBtn.visibility = View.VISIBLE
                    }
                }
            } else {
                cancelSearch(searchView)
            }
        }

        val searchBtn = searchView.findViewById<ImageView>(androidx.appcompat.R.id.search_button)
        searchBtn?.setColorFilter(textColor)
        val magBtn = searchView.findViewById<ImageView>(androidx.appcompat.R.id.search_mag_icon)
        magBtn?.setColorFilter(textColor)
    }

    @SuppressLint("DetachAndAttachSameFragment")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setHasOptionsMenu(true)
        startProfileStateActor()
        startProfileSwitchObserver()
        refreshProfileState()

        if (savedInstanceState != null) {
            parentFragmentManager.beginTransaction()
                .setReorderingAllowed(false)
                .detach(this)
                .attach(this)
                .commit()
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        if (!select) {
            // ToolbarFragment reads toolbar.overflowIcon in super.onViewCreated, which
            // lazily initializes ActionMenuPresenter with the current popup context.
            view.findViewById<Toolbar>(R.id.toolbar)
                ?.setPopupTheme(R.style.ThemeOverlay_SagerNet_NodeToolbarPopup)
        }
        super.onViewCreated(view, savedInstanceState)

        toolbar.inflateMenu(R.menu.add_profile_menu)
        // feat(nodes): 恢复统一「+」：手动添加 / 扫码 / 从剪贴板导入 / 从文件导入（节点选择模式下不显示）
        toolbar.menu.findItem(R.id.action_add)?.isVisible = !select
        // @author 雾晚：顶栏只保留 搜索 / 重测 / 更多 三个入口；显示设置收进“更多”，
        // 更多按钮直接展开子菜单（不再出现一个空标题的溢出项）。
        toolbar.menu.findItem(R.id.action_misc)?.apply {
            setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
            title = getString(R.string.more)
        }
        toolbar.menu.findItem(R.id.action_display_settings)?.setOnMenuItemClickListener {
            toggleDisplayPanel(); true
        }
        toolbar.menu.add(Menu.NONE, R.id.action_minimal_refresh, 1, R.string.retest).apply {
            setIcon(R.drawable.ic_minimal_refresh)
            setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
            setOnMenuItemClickListener {
                tcpPingTest()
                true
            }
        }
        view.findViewById<View>(R.id.node_display_panel).apply {
            isVisible = savedInstanceState?.getBoolean("display_panel") == true
            NodeDisplaySettings.bind(this) { onDisplaySettingsChanged() }
            findViewById<View>(R.id.display_settings_close).setOnClickListener { isVisible = false }
        }
        groupPager = view.findViewById(R.id.group_pager)
        tabLayout = view.findViewById(R.id.group_tab)
        adapter = GroupPagerAdapter()
        ProfileManager.addListener(adapter)
        GroupManager.addListener(adapter)

        groupPager.adapter = adapter
        groupPager.offscreenPageLimit = 2
        // PR #276 CI（03631ec1/ca1b2365/01ad25da/ae66b525 截图）：主题切换重建后分组页停在两页之间（偏移约 448px，
        // 当前页的节点卡片与菜单按钮被推出屏幕）。FragmentStateAdapter 有稳定 id，notifyDataSetChanged 会让内部
        // RecyclerView 播放移动动画；分组页本身不需要条目动画，关掉它，并在空闲/重载后把当前页对齐。
        (groupPager.getChildAt(0) as? RecyclerView)?.apply {
            itemAnimator = null
            // preview.6 复审 P2-1：run 52991125245（a81de632，第 1/2 次）白色主题首次进入即停在两页之间：
            // pager scrollState=IDLE、当前页 left=446、15 秒不恢复。内部 RecyclerView 被非拖动来源（如分页内
            // 列表抢焦点触发的矩形可见滚动）挪动时，ViewPager2 不会经历 IDLE 状态切换，旧的对齐钩子不触发。
            // 这里在内部列表静止/被挪动且分组页本身空闲时再对齐一次；用户拖动与惯性中不干预。
            addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                    if (newState == RecyclerView.SCROLL_STATE_IDLE) recyclerView.postOnAnimation { realignGroupPager() }
                }

                override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                    if (recyclerView.scrollState == RecyclerView.SCROLL_STATE_IDLE && !isUserInteractingWithPager) {
                        recyclerView.postOnAnimation { realignGroupPager() }
                    }
                }
            })
        }
        // preview.6 复审 P2-1 续：焦点锚定的重新布局（不产生滚动回调）也会把当前页排偏，每次布局后再巡检一次。
        groupPagerAligner = GroupPagerAligner(groupPager).also { it.install() }

        val primaryTextColor = requireContext().getColorAttr(android.R.attr.textColorPrimary)
        if (!select) {
            // 节点页只保留浏览/切换/测速，添加功能已移到订阅页
            toolbar.setOnMenuItemClickListener(this)
        } else {
            toolbar.setTitle(titleRes)
            toolbar.setNavigationIcon(R.drawable.ic_navigation_close)
            toolbar.navigationIcon?.let {
                val tinted = it.mutate()
                DrawableCompat.setTint(tinted, primaryTextColor)
                toolbar.navigationIcon = tinted
            }
            toolbar.setNavigationOnClickListener {
                requireActivity().finish()
            }
        }

        // 纯白 / 浅灰 / 纯黑三套特殊主题：标题、Tab 与菜单图标统一走 chrome 文本色；
        // 其余 26 套预设与自定义主题沿用各自的 tab attr。
        // 背景一律由下方 UiChrome.apply / toolbar 透明 / bg_minimal_segment 接管，
        // 这里的分支只负责前景色。
        if (Theme.isWhiteTheme() || Theme.isLightGrayTheme() || Theme.isBlackTheme()) {
            val textPrimary = Theme.chromeTextColor(requireContext())
            val textSecondary = requireContext().getColorAttr(android.R.attr.textColorSecondary)
            toolbar.setTitleTextColor(textPrimary)
            tabLayout.setSelectedTabIndicatorColor(textPrimary)
            tabLayout.setTabTextColors(textSecondary, textPrimary)
            toolbar.navigationIcon?.let {
                val tinted = it.mutate()
                DrawableCompat.setTint(tinted, textPrimary)
                toolbar.navigationIcon = tinted
            }
            toolbar.overflowIcon?.let {
                val tinted = it.mutate()
                DrawableCompat.setTint(tinted, textPrimary)
                toolbar.overflowIcon = tinted
            }
            tintMenuIcons(toolbar.menu, textPrimary)
        } else {
            val tabIndicatorColor = requireContext().getColorAttr(R.attr.tabIndicatorColor)
            val tabSelectedTextColor = requireContext().getColorAttr(R.attr.tabSelectedTextColor)
            val tabUnselectedTextColor = requireContext().getColorAttr(R.attr.tabTextColor)
            tabLayout.setSelectedTabIndicatorColor(tabIndicatorColor)
            tabLayout.setTabTextColors(tabUnselectedTextColor, tabSelectedTextColor)
        }

        // @author 雾晚: share surface treatment while preserving the selected theme's tab/icon colors.
        view.findViewById<View>(R.id.appbar)?.let(UiChrome::apply)
        toolbar.setBackgroundColor(Color.TRANSPARENT)
        tabLayout.setBackgroundResource(R.drawable.bg_minimal_segment)

        val searchItem = toolbar.menu.findItem(R.id.action_search)
        val searchView = (searchItem?.actionView as? SearchView) ?: toolbar.findViewById<SearchView>(R.id.action_search)
        if (searchView != null) {
            styleSearchView(searchView)
            updateSearchMaxWidth(searchView)
            searchView.setOnQueryTextListener(this)

            searchView.setOnSearchClickListener {
                moreMenuOpenJob?.cancel()
                moreMenuOpenJob = null
                toolbar.menu.findItem(R.id.action_add)?.isVisible = false
                toolbar.title = ""
                updateSearchMaxWidth(searchView)
                updateToolbarMenuTitles()

                // Show back navigation arrow on the toolbar for clear exit path
                if (!select) {
                    toolbar.setNavigationIcon(R.drawable.baseline_arrow_back_24)
                    val primaryColor = Theme.chromeTextColor(requireContext())
                    toolbar.navigationIcon?.let {
                        val tinted = it.mutate()
                        DrawableCompat.setTint(tinted, primaryColor)
                        toolbar.navigationIcon = tinted
                    }
                    toolbar.setNavigationOnClickListener {
                        cancelSearch(searchView)
                    }
                }

                val editText = searchView.findViewById<SearchView.SearchAutoComplete>(androidx.appcompat.R.id.search_src_text)
                val closeBtn = searchView.findViewById<ImageView>(androidx.appcompat.R.id.search_close_btn)
                closeBtn?.visibility = View.VISIBLE
                showSoftKeyboard(editText)
            }

            searchView.setOnCloseListener {
                if (!isCancelingSearch) {
                    cancelSearch(searchView)
                }
                false
            }
        }

        toolbar.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            val newWidth = right - left
            val oldWidth = oldRight - oldLeft
            if (newWidth != oldWidth && newWidth > 0) {
                val sItem = toolbar.menu.findItem(R.id.action_search)
                val sv = (sItem?.actionView as? SearchView) ?: toolbar.findViewById<SearchView>(R.id.action_search)
                if (sv != null) {
                    if (!sv.isIconified) {
                        val targetW = (newWidth - dp2px(112)).coerceAtLeast(dp2px(160))
                        if (sv.maxWidth != targetW) {
                            sv.maxWidth = targetW
                        }
                    } else {
                        sv.maxWidth = dp2px(48)
                    }
                }
            }
        }

        val touchSlop = ViewConfiguration.get(requireContext()).scaledTouchSlop
        tabMediator = TabLayoutMediator(tabLayout, groupPager) { tab, position ->
            if (adapter.groupList.size > position) {
                val group = adapter.groupList[position]
                tab.text = if (group.id == ALL_GROUPS_SENTINEL_ID) {
                    group.displayName()
                } else {
                    groupTabLabels()[group.id] ?: group.displayName()
                }
            }
            tab.view.setOnLongClickListener { // clear toast
                true
            }

            var downX = 0f
            var downY = 0f
            var longPressRunnable: Runnable? = null

            tab.view.setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = event.rawX
                        downY = event.rawY
                        longPressRunnable?.let { v.removeCallbacks(it) }

                        val runnable = Runnable {
                            if (!isAdded || isDetached || viewLifecycleOwnerLiveData.value == null) return@Runnable
                            val pos = tab.position
                            if (pos in 0 until adapter.groupList.size) {
                                val group = adapter.groupList[pos]
                                // Skip "All" sentinel tab and ungrouped tabs
                                if (!group.ungrouped && group.id != ALL_GROUPS_SENTINEL_ID) {
                                    if (ProfileListPrefs.haptic) {
                                        v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                    }
                                    showGroupSettingsConfirmDialog(group)
                                }
                            }
                        }
                        longPressRunnable = runnable
                        v.postDelayed(runnable, 900L) // 800ms ~ 1000ms 黄金时阈
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = Math.abs(event.rawX - downX)
                        val dy = Math.abs(event.rawY - downY)
                        if (dx > touchSlop || dy > touchSlop) {
                            longPressRunnable?.let { v.removeCallbacks(it) }
                            longPressRunnable = null
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        longPressRunnable?.let { v.removeCallbacks(it) }
                        longPressRunnable = null
                    }
                }
                false
            }
        }.also { it.attach() }

        toolbar.setOnClickListener {
            val fragment = getCurrentGroupFragment()

            if (fragment != null) {
                val selectedProxy = selectedItem?.id ?: DataStore.selectedProxy
                val selectedProfileIndex =
                    fragment.adapter!!.configurationIdList.indexOf(selectedProxy)
                if (selectedProfileIndex != -1) {
                    val layoutManager = fragment.layoutManager
                    if (layoutManager is LinearLayoutManager) {
                        val first = layoutManager.findFirstVisibleItemPosition()
                        val last = layoutManager.findLastVisibleItemPosition()

                        if (selectedProfileIndex !in first..last) {
                            fragment.configurationListView.scrollTo(selectedProfileIndex, true)
                            return@setOnClickListener
                        }
                    } else {
                        fragment.configurationListView.scrollTo(selectedProfileIndex, true)
                        return@setOnClickListener
                    }

                }

                fragment.configurationListView.scrollTo(0)
            }

        }

        DataStore.profileCacheStore.registerChangeListener(this)
        DataStore.configurationStore.registerChangeListener(this)
        testPanel = NodeTestPanel(view.findViewById(R.id.node_test_panel), testPanelActions).also { panel ->
            panel.root.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
                if (bottom - top != oldBottom - oldTop) updateTestPanelInset()
            }
        }
        nodeTests.addListener(nodeTestListener)
        view.findViewById<View>(R.id.node_batch_select_all).setOnClickListener { nodeBatchBulk { nodeBatch.selectAll(it) } }
        view.findViewById<View>(R.id.node_batch_clear_visible).setOnClickListener { nodeBatchBulk { nodeBatch.clearVisible(it) } }
        view.findViewById<View>(R.id.node_batch_invert).setOnClickListener { nodeBatchBulk { nodeBatch.invert(it) } }
        view.findViewById<View>(R.id.node_batch_exit).setOnClickListener { exitNodeBatchMode() }
        // 旋转/切页回来后恢复面板与进度。
        renderTestPanel()
    }

    override fun onPrepareOptionsMenu(menu: Menu) {
        menu.findItem(R.id.action_hide_unavailable)?.isChecked = DataStore.hideUnavailableProfiles
        updateToolbarMenuTitles()
        super.onPrepareOptionsMenu(menu)
    }

    override fun onPreferenceDataStoreChanged(store: PreferenceDataStore, key: String) {
        runOnMainDispatcher {
            // 只响应外部设置显式更改 editingGroup 的事件，阻断 configurationStore 的自触发，且用户正在拖拽时不打断
            if (store === DataStore.profileCacheStore && key == Key.PROFILE_GROUP) {
                if (isUserInteractingWithPager) return@runOnMainDispatcher
                val targetId = DataStore.editingGroup
                if (targetId > 0 && targetId != DataStore.selectedGroup) {
                    DataStore.selectedGroup = targetId
                    val targetIndex = adapter.groupList.indexOfFirst { it.id == targetId }
                    if (targetIndex >= 0) {
                        adapter.selectedGroupIndex = targetIndex
                        groupPager.setCurrentItem(targetIndex, false)
                    } else {
                        adapter.reload()
                    }
                }
            } else if (key == Key.HIDE_UNAVAILABLE_PROFILES) {
                adapter.groupFragments.values.forEach { it.adapter?.reloadProfiles() }
            }
        }
    }

    override fun onDestroyView() {
        cancelPendingSoftKeyboardShow()
        moreMenuOpenJob?.cancel()
        moreMenuOpenJob = null
        dispatchingStabilizedMoreMenu = false
        restoreSuppressedMoreSubmenu()
        cancelViewTests()
        cancelLocateHighlight()
        // 批 B-1：多选状态属于这一份视图（顶栏与批量条随视图销毁），不跨重建保留。
        isNodeBatchMode = false
        nodeBatch.clear()
        testPanel = null
        testPanelInset = 0
        searchJob?.cancel()
        searchJob = null
        tabMediator?.detach()
        tabMediator = null
        groupPagerView?.unregisterOnPageChangeCallback(updateSelectedCallback)
        groupPagerView?.adapter = null
        groupPagerAligner = null
        groupPagerView = null
        tabLayoutView = null
        if (pagerAdapter != null) {
            GroupManager.removeListener(adapter)
            ProfileManager.removeListener(adapter)
            adapter.groupFragments.clear()
            pagerAdapter = null
        }
        super.onDestroyView()
    }

    private fun cancelViewTests() {
        // 批 A-2：视图销毁（旋转/切页）不再取消批量测速，只停止接收它的进度。
        nodeTests.removeListener(nodeTestListener)
        if (speedTestJob != null) {
            speedTestRunner?.cancel()
            speedTestJob?.cancel()
            speedTestDialog?.dismiss()
            speedTestDialog = null
            speedTestHidden = false
            speedTestRunner = null
            speedTestJob = null
            DataStore.runningTest = false
        }
    }

    override fun onDestroy() {
        cancelViewTests()
        // 只有退出应用（Activity finishing）才取消批量测速；ViewModel.onCleared 也会兜底取消。
        if (activity?.isFinishing == true) nodeTests.stop()
        DataStore.profileCacheStore.unregisterChangeListener(this)
        DataStore.configurationStore.unregisterChangeListener(this)

        if (pagerAdapter != null) {
            GroupManager.removeListener(adapter)
            ProfileManager.removeListener(adapter)
        }

        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        refreshListPrefs()
        // F2: re-read the dashboard's existing landing-IP result for the current node card.
        if (pagerAdapter != null && currentProfileSnapshot > 0L) {
            adapter.groupFragments.values.forEach { fragment ->
                fragment.adapter?.refreshProfileState(setOf(currentProfileSnapshot))
            }
        }
        if (speedTestHidden && speedTestJob != null) {
            speedTestHidden = false
            speedTestDialog?.show()
        }
        // 节点选择器（其他 Activity）不持有主页的批次，不在那里兜底，免得误放主页正在用的锁。
        if (!select) nodeTests.reconcileLock(otherOwner = speedTestJob != null)
    }

    override fun onBackPressed(): Boolean {
        // 批 B-1：多选中返回键先退出多选。
        if (isNodeBatchMode) {
            exitNodeBatchMode()
            return true
        }
        // 批 A-2：展开的测速面板先收起（批次继续）；已收起则交给正常导航。
        if (testPanel?.root?.isVisible == true && nodeTests.expanded) {
            nodeTests.expanded = false
            renderTestPanel()
            return true
        }
        val searchItem = toolbar.menu.findItem(R.id.action_search)
        val searchView = (searchItem?.actionView as? SearchView) ?: toolbar.findViewById<SearchView>(R.id.action_search)
        if (searchView != null && !searchView.isIconified) {
            cancelSearch(searchView)
            return true
        }
        return super.onBackPressed()
    }

    override fun onKeyDown(ketCode: Int, event: KeyEvent): Boolean {
        val searchItem = if (isToolbarInitialized) toolbar.menu.findItem(R.id.action_search) else null
        val searchView = (searchItem?.actionView as? SearchView) ?: (if (isToolbarInitialized) toolbar.findViewById<SearchView>(R.id.action_search) else null)
        if (searchView != null && (!searchView.isIconified || searchView.hasFocus())) {
            return false
        }
        if (ketCode == KeyEvent.KEYCODE_DPAD_UP || ketCode == KeyEvent.KEYCODE_DPAD_DOWN) {
            val fragment = getCurrentGroupFragment()
            fragment?.configurationListView?.apply {
                if (!hasFocus()) requestFocus()
            }
        }
        return super.onKeyDown(ketCode, event)
    }

    private val importCoordinator = ConfigurationImportCoordinator()

    private val importFile =
        registerForActivityResult(ActivityResultContracts.GetContent()) { file ->
            if (file != null) runOnDefaultDispatcher {
                try {
                    val fileName =
                        requireContext().contentResolver.query(file, null, null, null, null)
                            ?.use { cursor ->
                                cursor.moveToFirst()
                                cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)
                                    .let(cursor::getString)
                            }
                    // L5: parsing, per-entry isolation, dedupe and profile
                    // creation live in ConfigurationImportCoordinator; this
                    // fragment only reads the file and displays the outcome.
                    val noSupportedItems = getString(R.string.import_report_file_no_supported_items)
                    val outcome = if (fileName != null && fileName.endsWith(".zip")) {
                        // try parse wireguard zip
                        val entries = mutableListOf<Pair<String, String>>()
                        requireContext().contentResolver.openInputStream(file)!!.use { input ->
                            BoundedInput.zip(input) { name, bytes ->
                                if (bytes.size > BoundedInput.JSON_BYTES) throw BoundedInput.LimitExceeded(BoundedInput.JSON_BYTES)
                                entries.add(name to bytes.toString(Charsets.UTF_8))
                            }
                        }
                        importCoordinator.importZipEntries(fileName, entries, noSupportedItems)
                    } else {
                        val fileText =
                            requireContext().contentResolver.openInputStream(file)!!.use {
                                BoundedInput.text(it)
                            }
                        importCoordinator.importText(fileText, fileName, noSupportedItems)
                    }
                    when {
                        outcome.subscriptions.isNotEmpty() -> {
                            // E1：跳转订阅前必须先展示同一份导入报告——ZIP 里其他条目
                            // 新建的节点与失败不得被吞掉。修复前这里直接跳转，
                            // 用户只看到跳到订阅页，既不知道新增了几个也不知道哪些失败了。
                            val plan = io.nekohasekai.sagernet.group.ImportOutcomeReport.plan(outcome)
                            // onDismiss 必须是 () -> Unit，且 MainActivity.importSubscription
                            // 是 suspend——因此这里显式声明返回 Unit，并在生命周期绑定的
                            // dispatcher 里启动跳转，不在 lambda 里直接调 suspend。
                            val jump: () -> Unit = {
                                plan.subscriptionLink?.let { link ->
                                    val activity = (activity as? MainActivity)
                                        ?: (MessageStore.getCurrentActivity() as? MainActivity)
                                    if (activity != null) {
                                        runOnDefaultDispatcher {
                                            activity.importSubscription(link.toUri())
                                        }
                                    }
                                }
                                Unit
                            }
                            onMainDispatcher {
                                val ctx = context
                                if (ctx == null || !ImportReportDialog.showIfFailed(
                                        ctx, plan.addedCount, outcome.failures, onDismiss = jump,
                                    )) {
                                    jump()
                                }
                            }
                        }
                        outcome.createdCount == 0 -> onMainDispatcher {
                            val ctx = context
                            if (ctx == null || !ImportReportDialog.showIfFailed(ctx, 0, outcome.failures)) {
                                safeSnackbar(R.string.no_proxies_found_in_file)
                            }
                        }
                        else -> onMainDispatcher {
                            outcome.targetGroupId?.let { DataStore.editingGroup = it }
                            val res = (context ?: SagerNet.application).resources
                            val ctx = context
                            if (ctx == null || !ImportReportDialog.showIfFailed(ctx, outcome.createdCount, outcome.failures)) {
                                val msg = res.getQuantityString(R.plurals.added, outcome.createdCount, outcome.createdCount)
                                safeSnackbar(msg)
                            }
                        }
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: SubscriptionFoundException) {
                    ((activity as? MainActivity) ?: (MessageStore.getCurrentActivity() as? MainActivity))?.importSubscription(e.link.toUri())
                } catch (e: Exception) {
                    Logs.w(e)
                    onMainDispatcher {
                        safeSnackbar(e.readableMessage)
                    }
                }
            }
        }

    suspend fun import(
        proxies: List<AbstractBean>,
        failures: List<ImportFailure> = emptyList(),
    ) {
        val outcome = importCoordinator.create(proxies, failures)
        onMainDispatcher {
            outcome.targetGroupId?.let { DataStore.editingGroup = it }
            val res = (context ?: SagerNet.application).resources
            val ctx = context
            if (ctx == null || !ImportReportDialog.showIfFailed(ctx, outcome.createdCount, outcome.failures)) {
                val msg = res.getQuantityString(R.plurals.added, outcome.createdCount, outcome.createdCount)
                safeSnackbar(msg)
            }
        }

    }

    private fun previewFailures(failures: List<ImportFailure>): String {
        val ctx = context ?: return ""
        if (failures.isEmpty()) return ""
        return "\n\n" + ctx.getString(R.string.import_report_failed_count, failures.size) +
            "\n" + ImportReportDialog.failureLines(ctx, failures)
    }

    private var locateJob: Job? = null
    private var locateHighlight: android.animation.Animator? = null

    /**
     * 批 A-1「定位当前节点」：滚到选中节点并短暂高亮（≤1.2s）。只动滚动位置与一次性覆盖层，
     * 不改选中态、排序或任何持久状态。「全部」页签直接在全部列表里定位；单个分组页里找不到时切到所属分组。
     */
    private fun locateSelectedNode() {
        val selectedId = selectedItem?.id ?: DataStore.selectedProxy
        if (selectedId <= 0L) {
            snackbar(getString(R.string.locate_selected_unavailable)).show()
            return
        }
        locateJob?.cancel()
        locateJob = viewLifecycleOwner.lifecycleScope.launch {
            var searchCleared = false
            if (locateIndex(selectedId) < 0 && currentSearchQuery.isNotBlank()) {
                val searchView = (toolbar.menu.findItem(R.id.action_search)?.actionView as? SearchView)
                    ?: toolbar.findViewById<SearchView>(R.id.action_search)
                if (searchView != null) cancelSearch(searchView) else {
                    currentSearchQuery = ""
                    getCurrentGroupFragment()?.adapter?.filter("")
                }
                searchCleared = true
                awaitLocateIndex(selectedId)
            }
            if (locateIndex(selectedId) < 0 && !isCurrentAllGroups()) {
                val groupId = withContext(Dispatchers.IO) { SagerDatabase.proxyDao.getById(selectedId)?.groupId }
                val target = adapter.groupList.indexOfFirst { it.id == groupId }
                if (target >= 0 && target != groupPager.currentItem) {
                    groupPager.setCurrentItem(target, false)
                    awaitLocateIndex(selectedId)
                }
            }
            val fragment = getCurrentGroupFragment()
            val index = locateIndex(selectedId)
            val list = fragment?.configurationListView
            val layoutManager = list?.layoutManager as? LinearLayoutManager
            val plan = NodeLocate.plan(
                hasSelection = true,
                indexInVisibleList = index,
                firstVisible = layoutManager?.findFirstVisibleItemPosition() ?: -1,
                lastVisible = layoutManager?.findLastVisibleItemPosition() ?: -1,
            )
            if (plan is NodeLocatePlan.Unavailable || list == null) {
                snackbar(getString(R.string.locate_selected_unavailable)).show()
                return@launch
            }
            if (plan is NodeLocatePlan.ScrollTo) {
                list.stopScroll()
                // 目标落在视口约 1/3 处，而不是贴边。
                layoutManager?.scrollToPositionWithOffset(plan.index, list.height / 3) ?: list.scrollToPosition(plan.index)
                awaitFrame()
                awaitFrame()
            }
            list.findViewHolderForAdapterPosition(index)?.itemView?.let(::highlightLocatedRow)
            if (searchCleared) snackbar(getString(R.string.locate_selected_search_cleared)).show()
        }
    }

    private fun locateIndex(profileId: Long): Int =
        getCurrentGroupFragment()?.adapter?.configurationIdList?.indexOf(profileId) ?: -1

    /** 等目标页/搜索清空后的重载把节点放进列表（条件等待，最多约 2 秒）。 */
    private suspend fun awaitLocateIndex(profileId: Long) {
        repeat(40) {
            if (locateIndex(profileId) >= 0) return
            delay(50)
        }
    }

    private fun highlightLocatedRow(row: View) {
        // 只结束上一次高亮；不取消正在执行本函数的定位协程。
        locateHighlight?.end()
        val flash = android.graphics.drawable.ColorDrawable(
            androidx.core.graphics.ColorUtils.setAlphaComponent(
                ContextCompat.getColor(row.context, R.color.wb_action_primary), 0x29
            )
        ).apply { setBounds(0, 0, row.width, row.height) }
        row.overlay.add(flash)
        locateHighlight = android.animation.ObjectAnimator.ofInt(flash, "alpha", 255, 0).apply {
            duration = 1100L
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    row.overlay.remove(flash)
                }
            })
            start()
        }
    }

    private fun cancelLocateHighlight() {
        locateJob?.cancel()
        locateJob = null
        locateHighlight?.end()
        locateHighlight = null
    }

    fun isCurrentAllGroups(): Boolean {
        if (pagerAdapter == null) return false
        val pos = if (groupPagerView != null) groupPager.currentItem else adapter.selectedGroupIndex
        val group = adapter.groupList.getOrNull(pos) ?: return false
        return group.id == ALL_GROUPS_SENTINEL_ID
    }

    override fun onMenuItemClick(item: MenuItem): Boolean {
        if (!select && item.itemId == R.id.action_misc && !dispatchingStabilizedMoreMenu) {
            onMoreMenuTapped(item, toolbar.findViewById<View>(R.id.action_misc) ?: toolbar)
            return true
        }
        when (item.itemId) {
            R.id.action_scan_qr_code -> {
                startActivity(Intent(context, ScannerActivity::class.java))
            }

            R.id.action_import_clipboard -> {
                val text = SagerNet.getClipboardText()
                if (text.isBlank()) {
                    snackbar(getString(R.string.clipboard_empty)).show()
                } else runOnDefaultDispatcher {
                    try {
                        val report = RawUpdater.parseRawReport(text)
                        val rawProxies = report.proxies
                        val currentGroup = DataStore.currentGroup()
                        val targetId = DataStore.selectedGroupForImport()
                        val targetGroup = SagerDatabase.groupDao.getById(targetId)
                        val shouldDeduplicate = (targetGroup?.subscription?.deduplication == true) || (currentGroup.subscription?.deduplication == true)
                        val proxies = if (shouldDeduplicate) rawProxies.deduplicateProxies() else rawProxies
                        if (proxies.isEmpty()) {
                            onMainDispatcher {
                                val ctx = context
                                if (ctx == null || !ImportReportDialog.showIfFailed(ctx, 0, report.failures)) {
                                    safeSnackbar(R.string.no_proxies_found_in_clipboard)
                                }
                            }
                        } else {
                            onMainDispatcher {
                                val previewList = proxies.take(8).joinToString("\n") {
                                    val proto = it.javaClass.simpleName.removeSuffix("Bean")
                                    "• [$proto] ${it.displayName()}"
                                } + (if (proxies.size > 8) "\n... (+${proxies.size - 8})" else "") +
                                    previewFailures(report.failures)

                                val ctx = context ?: MessageStore.getCurrentActivity()
                                if (ctx != null) {
                                    com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
                                        .setTitle(ctx.getString(R.string.import_preview_title, proxies.size))
                                        .setMessage(previewList)
                                        .setPositiveButton(R.string.import_preview_confirm) { _, _ ->
                                            runOnDefaultDispatcher {
                                                import(
                                                    proxies,
                                                    report.failures,
                                                )
                                            }
                                        }
                                        .setNegativeButton(android.R.string.cancel, null)
                                        .show()
                                }
                            }
                        }
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: SubscriptionFoundException) {
                        onMainDispatcher {
                            if (e.link.startsWith("sn://")) {
                                ((activity as? MainActivity) ?: (MessageStore.getCurrentActivity() as? MainActivity))?.importSubscription(e.link.toUri())
                            } else {
                                val subscriptionLink = Uri.parse(e.link).getQueryParameter("url") ?: e.link

                                val group = ProxyGroup(type = GroupType.SUBSCRIPTION)
                                val subscription = SubscriptionBean()
                                group.subscription = subscription
                                subscription.link = subscriptionLink
                                subscription.autoUpdate = false
                                group.name = ""
                                val ctx = context ?: MessageStore.getCurrentActivity() ?: SagerNet.application
                                ctx.startActivity(Intent(ctx, GroupSettingsActivity::class.java).apply {
                                    putExtra(GroupSettingsActivity.EXTRA_FROM_CLIPBOARD, true)
                                    putExtra(GroupSettingsActivity.EXTRA_GROUP_SUBSCRIPTION_LINK, subscriptionLink)
                                    if (ctx == SagerNet.application) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                })
                            }
                        }
                    } catch (e: Exception) {
                        Logs.w(e)
                        onMainDispatcher {
                            safeSnackbar(e.readableMessage)
                        }
                    }
                }
            }

            R.id.action_update_current_subscription -> {
                updateCurrentSubscription()
            }

            R.id.action_update_selected_subscriptions -> {
                updateSelectedSubscriptions()
            }

            R.id.action_update_all_subscriptions -> {
                updateAllSubscriptions()
            }

            R.id.action_import_file -> {
                startFilesForResult(importFile, "*/*")
            }

            R.id.action_new_socks -> {
                startActivity(Intent(requireActivity(), SocksSettingsActivity::class.java))
            }

            R.id.action_new_http -> {
                startActivity(Intent(requireActivity(), HttpSettingsActivity::class.java))
            }

            R.id.action_new_ss -> {
                startActivity(Intent(requireActivity(), ShadowsocksSettingsActivity::class.java))
            }

            R.id.action_new_ssr -> {
                startActivity(Intent(requireActivity(), ShadowsocksRSettingsActivity::class.java))
            }

            R.id.action_new_vmess -> {
                startActivity(Intent(requireActivity(), VMessSettingsActivity::class.java))
            }

            R.id.action_new_vless -> {
                startActivity(Intent(requireActivity(), VMessSettingsActivity::class.java).apply {
                    putExtra("vless", true)
                })
            }

            R.id.action_new_xhttp -> {
                startActivity(Intent(requireActivity(), VMessSettingsActivity::class.java).apply {
                    putExtra("vless", true)
                    putExtra("xhttp", true)
                })
            }

            R.id.action_new_trojan -> {
                startActivity(Intent(requireActivity(), TrojanSettingsActivity::class.java))
            }

            R.id.action_new_trojan_go -> {
                startActivity(Intent(requireActivity(), TrojanGoSettingsActivity::class.java))
            }

            R.id.action_new_mieru -> {
                startActivity(Intent(requireActivity(), MieruSettingsActivity::class.java))
            }

            R.id.action_new_naive -> {
                startActivity(Intent(requireActivity(), NaiveSettingsActivity::class.java))
            }

            R.id.action_new_hysteria -> {
                startActivity(Intent(requireActivity(), HysteriaSettingsActivity::class.java))
            }

            R.id.action_new_tuic -> {
                startActivity(Intent(requireActivity(), TuicSettingsActivity::class.java))
            }

            R.id.action_new_juicity -> {
                startActivity(Intent(requireActivity(), JuicitySettingsActivity::class.java))
            }

            R.id.action_new_ssh -> {
                startActivity(Intent(requireActivity(), SSHSettingsActivity::class.java))
            }

            R.id.action_new_snell -> {
                startActivity(Intent(requireActivity(), SnellSettingsActivity::class.java))
            }

            R.id.action_new_wg -> {
                startActivity(Intent(requireActivity(), WireGuardSettingsActivity::class.java))
            }

            R.id.action_new_shadowtls -> {
                startActivity(Intent(requireActivity(), ShadowTLSSettingsActivity::class.java))
            }

            R.id.action_new_anytls -> {
                startActivity(Intent(requireActivity(), AnyTLSSettingsActivity::class.java))
            }

            R.id.action_new_config -> {
                startActivity(Intent(requireActivity(), ConfigSettingActivity::class.java))
            }

            R.id.action_new_chain -> {
                startActivity(Intent(requireActivity(), ChainSettingsActivity::class.java))
            }

            R.id.action_new_balancer -> {
                startActivity(Intent(requireActivity(), BalancerSettingsActivity::class.java))
            }

            R.id.action_clear_traffic_statistics -> {
                val trafficService = (activity as? MainActivity)?.connection?.service
                val isAll = isCurrentAllGroups()
                runOnDefaultDispatcher {
                    val profiles = if (isAll) {
                        SagerDatabase.proxyDao.getAll().filter { !DataStore.isGroupDisabled(it.groupId) }
                    } else {
                        SagerDatabase.proxyDao.getByGroup(DataStore.currentGroupId())
                    }
                    val toClear = mutableListOf<ProxyEntity>()
                    if (profiles.isNotEmpty()) for (profile in profiles) {
                        if (profile.tx != 0L || profile.rx != 0L) {
                            profile.tx = 0
                            profile.rx = 0
                            toClear.add(profile)
                        }
                    }
                    if (toClear.isNotEmpty()) {
                        ProfileManager.updateProfile(toClear)
                    }
                    try {
                        trafficService?.resetTraffic(profiles.map { it.id }.toLongArray())
                    } catch (e: Exception) {
                        Logs.w(e)
                    }
                    onMainDispatcher {
                        adapter.groupFragments.values.forEach { it.adapter?.clearTrafficStatistics() }
                    }
                }
            }

            R.id.action_connection_test_clear_results -> {
                val isAll = isCurrentAllGroups()
                runOnDefaultDispatcher {
                    if (isAll) {
                        SagerDatabase.proxyDao.clearAllTestResults()
                    } else {
                        SagerDatabase.proxyDao.clearTestResults(DataStore.currentGroupId())
                    }
                    onMainDispatcher {
                        adapter.groupFragments.values.forEach { it.adapter?.clearTestResults() }
                    }
                }
            }

            R.id.action_connection_test_delete_unavailable -> {
                val isAll = isCurrentAllGroups()
                runOnDefaultDispatcher {
                    val profiles = if (isAll) {
                        SagerDatabase.proxyDao.getAll().filter { !DataStore.isGroupDisabled(it.groupId) }
                    } else {
                        SagerDatabase.proxyDao.getByGroup(DataStore.currentGroupId())
                    }
                    val toClear = mutableListOf<ProxyEntity>()
                    if (profiles.isNotEmpty()) for (profile in profiles) {
                        if (profile.status != 0 && profile.status != 1) {
                            toClear.add(profile)
                        }
                    }
                    if (toClear.isNotEmpty()) {
                        val scope = if (isAll) getString(R.string.group_tab_all) else DataStore.currentGroup().displayName()
                        onMainDispatcher {
                            DangerConfirm.show(
                                requireContext(),
                                getString(R.string.danger_delete_unavailable_title, toClear.size),
                                getString(R.string.danger_delete_unavailable_message, scope),
                                R.string.delete,
                            ) {
                                    for (profile in toClear) {
                                        adapter.groupFragments.values.forEach { groupFragment ->
                                            groupFragment.adapter?.apply {
                                                val index = configurationIdList.indexOf(profile.id)
                                                if (index >= 0) {
                                                    configurationIdList.removeAt(index)
                                                    configurationList.remove(profile.id)
                                                    notifyItemRemoved(index)
                                                }
                                            }
                                        }
                                    }
                                    runOnDefaultDispatcher {
                                        for (profile in toClear) {
                                            ProfileManager.deleteProfile2(
                                                profile.groupId, profile.id
                                            )
                                        }
                                    }
                            }
                        }
                    }
                }
            }

            R.id.action_remove_duplicate -> {
                val isAll = isCurrentAllGroups()
                runOnDefaultDispatcher {
                    val targetGroupId = if (isAll) ALL_GROUPS_SENTINEL_ID else (DataStore.selectedGroup.takeIf { it > 0 } ?: DataStore.currentGroupId())
                    val profiles = if (isAll) {
                        SagerDatabase.proxyDao.getAll().filter { !DataStore.isGroupDisabled(it.groupId) }
                    } else {
                        SagerDatabase.proxyDao.getByGroup(targetGroupId)
                    }
                    val grouped = profiles.groupBy { pf ->
                        runCatching {
                            Protocols.Deduplication(pf.requireBean(), pf.displayType()).hash()
                        }.getOrElse { "id_${pf.id}" }
                    }
                    val toClear = mutableListOf<ProxyEntity>()
                    val keptMapping = mutableMapOf<Long, Long>()

                    for ((_, group) in grouped) {
                        if (group.size > 1) {
                            // 保留首个节点；若当前选中的节点也在该重复组内，则优先保留当前选中节点
                            val kept = group.find { it.id == DataStore.selectedProxy } ?: group.first()
                            for (pf in group) {
                                if (pf.id != kept.id) {
                                    toClear.add(pf)
                                    keptMapping[pf.id] = kept.id
                                }
                            }
                        }
                    }

                    onMainDispatcher {
                        if (toClear.isEmpty()) {
                            safeSnackbar(R.string.no_duplicate_profiles)
                        } else {
                            val ctx = context ?: MessageStore.getCurrentActivity()
                            if (ctx != null) {
                                val listText = toClear.mapIndexedNotNull { index, proxyEntity ->
                                    if (index < 20) {
                                        proxyEntity.displayName()
                                    } else if (index == 20) {
                                        "......"
                                    } else {
                                        null
                                    }
                                }.joinToString("\n")
                                // preview.6 复审 P3-4：标题写对象、正文写后果、按钮用「删除」；删除逻辑原样保留。
                                DangerConfirm.show(
                                    ctx,
                                    ctx.getString(R.string.danger_dedupe_title, toClear.size),
                                    ctx.getString(R.string.danger_dedupe_message, toClear.size, listText),
                                    R.string.delete,
                                ) {
                                    val count = toClear.size
                                    runOnDefaultDispatcher {
                                        // 平滑迁移选中项：若当前选中的节点在删除列表中，无缝迁移至保留节点
                                        val currentSelected = DataStore.selectedProxy
                                        if (keptMapping.containsKey(currentSelected)) {
                                            DataStore.selectedProxy = keptMapping[currentSelected] ?: 0L
                                        }

                                        SagerDatabase.proxyDao.deleteProxy(toClear)
                                        io.nekohasekai.sagernet.group.editor.GroupEditorStore.removeDeletedMembers(toClear.map { it.id }.toSet())
                                        val affectedGroupIds = toClear.map { it.groupId }.distinct().filter { it > 0L }
                                        if (isAll) {
                                            affectedGroupIds.forEach { gid ->
                                                GroupManager.rearrange(gid)
                                                GroupManager.postReload(gid)
                                            }
                                        } else {
                                            GroupManager.rearrange(targetGroupId)
                                            GroupManager.postReload(targetGroupId)
                                        }

                                        onMainDispatcher {
                                            adapter.groupFragments.values.forEach { it.adapter?.reloadProfiles() }
                                            val res = (context ?: SagerNet.application).resources
                                            safeSnackbar(res.getString(R.string.duplicate_profiles_removed, count))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                return true
            }

            R.id.action_export_clipboard -> {
                val isSearching = currentSearchQuery.isNotBlank()
                val isAll = isCurrentAllGroups()
                runOnDefaultDispatcher {
                    val (profiles, _) = getProfilesForExport()
                    if (profiles.isEmpty()) {
                        onMainDispatcher {
                            if (isSearching) safeSnackbar(getString(R.string.config_search_no_match)) else safeSnackbar(R.string.no_proxies_found_in_subscription)
                        }
                        return@runOnDefaultDispatcher
                    }
                    exportLinksToClipboard(profiles) { count ->
                        if (isSearching) {
                            getString(R.string.config_export_search_results, count)
                        } else if (isAll) {
                            getString(R.string.config_export_all, count)
                        } else {
                            getString(R.string.config_export_group, count)
                        }
                    }
                }
                return true
            }

            R.id.action_export_file -> {
                val isSearching = currentSearchQuery.isNotBlank()
                val isAll = isCurrentAllGroups()
                runOnDefaultDispatcher {
                    val (profiles, name) = getProfilesForExport()
                    if (profiles.isEmpty()) {
                        onMainDispatcher {
                            if (isSearching) safeSnackbar(getString(R.string.config_search_no_match)) else safeSnackbar(R.string.no_proxies_found_in_subscription)
                        }
                        return@runOnDefaultDispatcher
                    }
                    exportLinksToFile(profiles, name)
                }
                return true
            }

            R.id.action_export_qr -> {
                val isSearching = currentSearchQuery.isNotBlank()
                runOnDefaultDispatcher {
                    val (profiles, _) = getProfilesForExport()
                    if (profiles.isEmpty()) {
                        onMainDispatcher {
                            if (isSearching) safeSnackbar(getString(R.string.config_search_no_match)) else safeSnackbar(R.string.no_proxies_found_in_subscription)
                        }
                        return@runOnDefaultDispatcher
                    }
                    exportFirstAsQr(profiles)
                }
                return true
            }

            R.id.action_speed_test_group -> {
                confirmSpeedTest()
            }

            R.id.action_connection_url_test -> {
                urlTest()
            }

            R.id.action_locate_selected -> {
                locateSelectedNode()
            }

            R.id.action_batch_multiselect -> {
                enterNodeBatchMode()
            }

            R.id.action_batch_exit -> {
                exitNodeBatchMode()
            }

            R.id.action_batch_export_clipboard -> {
                launchNodeBatch { profiles ->
                    exportLinksToClipboard(profiles) { count -> getString(R.string.node_batch_export_done, count) }
                }
            }

            R.id.action_batch_export_file -> {
                launchNodeBatch { profiles -> exportLinksToFile(profiles, "selected") }
            }

            R.id.action_batch_export_qr -> {
                launchNodeBatch { profiles -> exportFirstAsQr(profiles) }
            }

            R.id.action_batch_url_test -> {
                val targets = nodeBatch.orderedSelected(visibleNodeIds())
                if (targets.isEmpty()) safeSnackbar(R.string.node_batch_empty)
                else urlTest(targets, getString(R.string.node_batch_test_label, targets.size))
            }

            R.id.action_batch_clear_test_results -> {
                launchNodeBatch { profiles ->
                    withContext(Dispatchers.IO) {
                        SagerDatabase.instance.runInTransaction(Runnable {
                            for (profile in profiles) {
                                // 与 clearTestResults(groupId) 清理的字段相同，只作用于所选（不改 schema）。
                                SagerDatabase.proxyDao.updatePingResult(profile.id, 0, 0, null, null)
                                SagerDatabase.proxyDao.updateSpeedTestResult(profile.id, "", 0L, 0L)
                            }
                        })
                    }
                    onMainDispatcher { reloadAllNodePages() }
                }
            }

            R.id.action_batch_clear_traffic -> {
                val trafficService = (activity as? MainActivity)?.connection?.service
                launchNodeBatch { profiles ->
                    // 与「清空流量统计」相同：库里清零 + 通知服务重置计数，只作用于所选。
                    val toClear = profiles.filter { it.tx != 0L || it.rx != 0L }
                    toClear.forEach { it.tx = 0; it.rx = 0 }
                    if (toClear.isNotEmpty()) ProfileManager.updateProfile(toClear)
                    try {
                        trafficService?.resetTraffic(profiles.map { it.id }.toLongArray())
                    } catch (e: Exception) {
                        Logs.w(e)
                    }
                    onMainDispatcher { reloadAllNodePages() }
                }
            }

            R.id.action_batch_delete -> {
                confirmNodeBatchDelete()
            }

            R.id.action_test_progress -> {
                nodeTests.expanded = true
                renderTestPanel()
            }

            R.id.action_hide_unavailable -> {
                item.isChecked = !item.isChecked
                DataStore.hideUnavailableProfiles = item.isChecked
                adapter.groupFragments.values.forEach { it.adapter?.reloadProfiles() }
                return true
            }

        }
        return false
    }

    private fun confirmSpeedTest() {
        if (DataStore.runningTest) return
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.speed_test_confirm_title)
            .setMessage(R.string.speed_test_confirm_message)
            .setPositiveButton(R.string.speed_test_group) { _, _ -> speedTest() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun speedTest() {
        if (DataStore.runningTest) return else DataStore.runningTest = true
        val isAll = isCurrentAllGroups()
        val group = DataStore.currentGroup()
        val displayName = if (isAll) getString(R.string.group_tab_all) else group.displayName()
        val binding = LayoutProgressListBinding.inflate(layoutInflater)
        binding.progressCircular.isGone = true
        binding.progressLinear.isVisible = true
        binding.progressLinear.max = 1
        binding.progressLinear.setProgressCompat(0, false)
        val builder = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.speed_test_group)
            .setView(binding.root)
            .setPositiveButton(R.string.minimize, null)
            .setNegativeButton(android.R.string.cancel, null)
            .setCancelable(false)
        val dialog = builder.show()
        speedTestDialog = dialog

        val runner = SpeedTestQueueRunner(
            sessionFactory = ::AndroidSpeedTestSession,
            failureSnapshot = { profile, error ->
                SpeedTestSnapshot(
                    profileId = profile.id,
                    profileName = profile.displayName(),
                    mode = DataStore.speedTestMode,
                    stage = SpeedTestQueueRunner.STAGE_ERROR,
                    error = error.readableMessage,
                    done = true,
                )
            },
        )
        speedTestRunner = runner

        fun stop() {
            runner.cancel()
            speedTestJob?.cancel()
        }

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            speedTestHidden = true
            dialog.hide()
        }
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener {
            stop()
            dialog.dismiss()
        }

        speedTestJob = runOnDefaultDispatcher {
            try {
                val profiles = if (isAll) {
                    SagerDatabase.proxyDao.getAll().filter { !DataStore.isGroupDisabled(it.groupId) }
                } else {
                    if (DataStore.isGroupDisabled(group.id)) emptyList() else SagerDatabase.proxyDao.getByGroup(group.id)
                }
                if (profiles.isEmpty()) {
                    onMainDispatcher {
                        dialog.dismiss()
                    }
                    return@runOnDefaultDispatcher
                }
                onMainDispatcher {
                    binding.progressLinear.max = profiles.size
                    binding.progressLinear.setProgressCompat(0, false)
                    binding.progress.text = "0 / ${profiles.size}"
                }
                runner.run(profiles) { index, total, sample ->
                    val rxBytes = sample.downloadBitsPerSecond / 8
                    val txBytes = sample.uploadBitsPerSecond / 8
                    runOnMainDispatcher {
                    if (speedTestRunner !== runner) return@runOnMainDispatcher
                        try {
                            (activity as? MainActivity)?.connection?.service?.postNotificationSpeed(
                                io.nekohasekai.sagernet.aidl.SpeedDisplayData(
                                    txRateProxy = txBytes,
                                    rxRateProxy = rxBytes,
                                    txTotal = sample.uploadBytes,
                                    rxTotal = sample.downloadBytes,
                                )
                            )
                        } catch (_: Exception) {}
                        adapter.groupFragments.values.forEach { fragment ->
                            fragment.adapter?.updateSpeedTestLive(sample.profileId, sample)
                        }
                    }
                    val outcome = SpeedTestOutcome.completedOrNull(
                        mode = sample.mode,
                        stage = sample.stage,
                        done = sample.done,
                        cancelled = sample.cancelled,
                        error = sample.error,
                        downloadBitsPerSecond = sample.downloadBitsPerSecond,
                        uploadBitsPerSecond = sample.uploadBitsPerSecond,
                    )
                    if (outcome != null) {
                        if (SagerDatabase.proxyDao.updateSpeedTestResult(
                                proxyId = sample.profileId,
                                mode = outcome.mode,
                                downloadBitsPerSecond = outcome.downloadBitsPerSecond,
                                uploadBitsPerSecond = outcome.uploadBitsPerSecond,
                            ) > 0
                        ) {
                            runOnMainDispatcher {
                    if (speedTestRunner !== runner) return@runOnMainDispatcher
                                adapter.groupFragments.values.forEach { fragment ->
                                    fragment.adapter?.updateSpeedTestResult(sample.profileId, outcome)
                                }
                            }
                        }
                    } else if (sample.done && sample.error.isNotBlank()) {
                        runOnDefaultDispatcher {
                            val p = SagerDatabase.proxyDao.getById(sample.profileId)
                            if (p != null) {
                                p.status = 3
                                p.error = sample.error
                                p.lastTestedAt = System.currentTimeMillis()
                                SagerDatabase.proxyDao.updateProxy(p)
                                ProfileManager.postUpdate(sample.profileId)
                            }
                        }
                    }
                    runOnMainDispatcher {
                    if (speedTestRunner !== runner) return@runOnMainDispatcher
                        val detail = formatSpeedTestSnapshot(sample)
                        if (!speedTestHidden && isAdded) {
                            val completed = completedSpeedTestCount(index, total, sample.done)
                            binding.nowTesting.text = detail
                            binding.progress.text = "$completed / $total"
                            binding.progressLinear.setProgressCompat(completed, true)
                        }
                    }
                }
                onMainDispatcher {
                    dialog.dismiss()
                }
            } catch (_: CancellationException) {
                runOnMainDispatcher {
                    if (speedTestRunner !== runner) return@runOnMainDispatcher
                    if (!speedTestHidden && isAdded) {
                        binding.nowTesting.text = getString(R.string.speed_test_stage_cancelled)
                    }
                }
            } finally {
                runOnMainDispatcher {
                    if (speedTestRunner !== runner) return@runOnMainDispatcher
                    try {
                        (activity as? MainActivity)?.connection?.service?.postNotificationSpeed(
                            io.nekohasekai.sagernet.aidl.SpeedDisplayData(0, 0, 0, 0, 0, 0)
                        )
                    } catch (_: Exception) {}
                    adapter.groupFragments.values.forEach { fragment ->
                        fragment.adapter?.clearSpeedTestLive()
                    }
                    speedTestDialog = null
                    speedTestHidden = false
                    speedTestRunner = null
                    speedTestJob = null
                    DataStore.runningTest = false
                }
            }
        }
    }

    fun speedTestSingle(profile: ProxyEntity) {
        if (DataStore.runningTest) return else DataStore.runningTest = true
        val binding = LayoutProgressListBinding.inflate(layoutInflater)
        binding.progressCircular.isGone = true
        binding.progressLinear.isVisible = true
        binding.progressLinear.max = 1
        binding.progressLinear.setProgressCompat(0, false)
        val builder = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.action_test_profile_speed)
            .setView(binding.root)
            .setPositiveButton(R.string.minimize, null)
            .setNegativeButton(android.R.string.cancel, null)
            .setCancelable(false)
        val dialog = builder.show()
        speedTestDialog = dialog

        val runner = SpeedTestQueueRunner(
            sessionFactory = ::AndroidSpeedTestSession,
            failureSnapshot = { p, error ->
                SpeedTestSnapshot(
                    profileId = p.id,
                    profileName = p.displayName(),
                    mode = DataStore.speedTestMode,
                    stage = SpeedTestQueueRunner.STAGE_ERROR,
                    error = error.readableMessage,
                    done = true,
                )
            },
        )
        speedTestRunner = runner

        fun stop() {
            runner.cancel()
            speedTestJob?.cancel()
        }

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            speedTestHidden = true
            dialog.hide()
        }
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener {
            stop()
            dialog.dismiss()
        }

        speedTestJob = runOnDefaultDispatcher {
            try {
                val profiles = listOf(profile)
                onMainDispatcher {
                    binding.progressLinear.max = 1
                    binding.progressLinear.setProgressCompat(0, false)
                    binding.progress.text = "0 / 1"
                }
                runner.run(profiles) { index, total, sample ->
                    val rxBytes = sample.downloadBitsPerSecond / 8
                    val txBytes = sample.uploadBitsPerSecond / 8
                    runOnMainDispatcher {
                    if (speedTestRunner !== runner) return@runOnMainDispatcher
                        try {
                            (activity as? MainActivity)?.connection?.service?.postNotificationSpeed(
                                io.nekohasekai.sagernet.aidl.SpeedDisplayData(
                                    txRateProxy = txBytes,
                                    rxRateProxy = rxBytes,
                                    txTotal = sample.uploadBytes,
                                    rxTotal = sample.downloadBytes,
                                )
                            )
                        } catch (_: Exception) {}
                        adapter.groupFragments.values.forEach { fragment ->
                            fragment.adapter?.updateSpeedTestLive(sample.profileId, sample)
                        }
                    }
                    val outcome = SpeedTestOutcome.completedOrNull(
                        mode = sample.mode,
                        stage = sample.stage,
                        done = sample.done,
                        cancelled = sample.cancelled,
                        error = sample.error,
                        downloadBitsPerSecond = sample.downloadBitsPerSecond,
                        uploadBitsPerSecond = sample.uploadBitsPerSecond,
                    )
                    if (outcome != null) {
                        if (SagerDatabase.proxyDao.updateSpeedTestResult(
                                proxyId = sample.profileId,
                                mode = outcome.mode,
                                downloadBitsPerSecond = outcome.downloadBitsPerSecond,
                                uploadBitsPerSecond = outcome.uploadBitsPerSecond,
                            ) > 0
                        ) {
                            runOnMainDispatcher {
                    if (speedTestRunner !== runner) return@runOnMainDispatcher
                                adapter.groupFragments.values.forEach { fragment ->
                                    fragment.adapter?.updateSpeedTestResult(sample.profileId, outcome)
                                }
                            }
                        }
                    } else if (sample.done && sample.error.isNotBlank()) {
                        runOnDefaultDispatcher {
                            val p = SagerDatabase.proxyDao.getById(sample.profileId)
                            if (p != null) {
                                p.status = 3
                                p.error = sample.error
                                p.lastTestedAt = System.currentTimeMillis()
                                SagerDatabase.proxyDao.updateProxy(p)
                                ProfileManager.postUpdate(sample.profileId)
                            }
                        }
                    }
                    runOnMainDispatcher {
                    if (speedTestRunner !== runner) return@runOnMainDispatcher
                        val detail = formatSpeedTestSnapshot(sample)
                        if (!speedTestHidden && isAdded) {
                            val completed = completedSpeedTestCount(index, total, sample.done)
                            binding.nowTesting.text = detail
                            binding.progress.text = "$completed / $total"
                            binding.progressLinear.setProgressCompat(completed, true)
                        }
                    }
                }
                onMainDispatcher {
                    dialog.dismiss()
                }
            } catch (_: CancellationException) {
                runOnMainDispatcher {
                    if (speedTestRunner !== runner) return@runOnMainDispatcher
                    dialog.dismiss()
                }
            } catch (e: Exception) {
                Logs.w(e)
                runOnMainDispatcher {
                    if (speedTestRunner !== runner) return@runOnMainDispatcher
                    snackbar(e.readableMessage).show()
                    dialog.dismiss()
                }
            } finally {
                runOnMainDispatcher {
                    if (speedTestRunner !== runner) return@runOnMainDispatcher
                    try {
                        (activity as? MainActivity)?.connection?.service?.postNotificationSpeed(
                            io.nekohasekai.sagernet.aidl.SpeedDisplayData(0, 0, 0, 0, 0, 0)
                        )
                    } catch (_: Exception) {}
                    adapter.groupFragments.values.forEach { fragment ->
                        fragment.adapter?.clearSpeedTestLive()
                    }
                    if (speedTestDialog === dialog) {
                        speedTestDialog = null
                    }
                    speedTestHidden = false
                    speedTestRunner = null
                    speedTestJob = null
                    DataStore.runningTest = false
                }
            }
        }
    }

    private fun formatSpeedTestSnapshot(snapshot: SpeedTestSnapshot): String {
        val stage = when (snapshot.stage) {
            SpeedTestQueueRunner.STAGE_DISCOVERY -> getString(R.string.speed_test_stage_discovery)
            SpeedTestQueueRunner.STAGE_LATENCY -> getString(R.string.speed_test_stage_latency)
            SpeedTestQueueRunner.STAGE_DOWNLOAD -> getString(R.string.speed_test_stage_download)
            SpeedTestQueueRunner.STAGE_UPLOAD -> getString(R.string.speed_test_stage_upload)
            SpeedTestQueueRunner.STAGE_COMPLETE -> getString(R.string.speed_test_stage_complete)
            SpeedTestQueueRunner.STAGE_CANCELLED -> getString(R.string.speed_test_stage_cancelled)
            SpeedTestQueueRunner.STAGE_ERROR -> getString(R.string.speed_test_stage_error)
            else -> getString(R.string.speed_test_stage_pending)
        }
        return buildString {
            append(snapshot.profileName).append(" — ").append(stage)
            if (snapshot.downloadBitsPerSecond > 0) append('\n').append(
                getString(
                    R.string.speed_test_download_format,
                    getString(R.string.speed_test_rate_mbps, snapshot.downloadBitsPerSecond / 1_000_000.0),
                    Formatter.formatFileSize(requireContext(), snapshot.downloadBytes),
                )
            )
            if (snapshot.uploadBitsPerSecond > 0) append('\n').append(
                getString(
                    R.string.speed_test_upload_format,
                    getString(R.string.speed_test_rate_mbps, snapshot.uploadBitsPerSecond / 1_000_000.0),
                    Formatter.formatFileSize(requireContext(), snapshot.uploadBytes),
                )
            )
            if (snapshot.latencyMs > 0) append('\n').append(
                getString(R.string.speed_test_latency_format, snapshot.latencyMs)
            )
            val server = listOf(snapshot.serverName, snapshot.serverCountry)
                .filter { it.isNotBlank() }
                .joinToString(", ")
            if (server.isNotBlank()) append('\n').append(getString(R.string.speed_test_server_format, server))
            if (snapshot.error.isNotBlank()) append('\n').append(snapshot.error)
        }
    }

    fun urlTestSingle(profile: ProxyEntity) {
        val targetUrl = DataStore.resolvedGroupUrlTestUrl(profile.groupId)
        runOnDefaultDispatcher {
            profile.status = 0
            profile.ping = 0
            profile.error = null
            ProfileManager.postUpdate(profile, false)
            try {
                val urlTest = UrlTest(targetUrl)
                val result = urlTest.doTest(profile)
                profile.status = 1
                profile.ping = result
                profile.error = null
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (e: PluginManager.PluginNotFoundException) {
                profile.status = 2
                profile.error = e.readableMessage
            } catch (e: Exception) {
                profile.status = 3
                profile.error = e.readableMessage
            }
            try {
                profile.lastTestedAt = System.currentTimeMillis()
                SagerDatabase.proxyDao.updatePingResult(profile.id, profile.status, profile.ping, profile.error, profile.lastTestedAt)
                ProfileManager.postUpdate(profile, false)
            } catch (e: Exception) {
                Logs.w(e)
            }
        }
    }

    /** 当前页签的批量 URL 测试；[targetIds] 非空时只测这些节点（供批 B 复用）。 */
    fun urlTest(targetIds: List<Long>? = null, label: String? = null) = startBatchTest(NodeTestBatch.Kind.URL_TEST, targetIds, label)

    /** 当前页签的批量 TCP Ping。 */
    fun tcpPingTest(targetIds: List<Long>? = null) = startBatchTest(NodeTestBatch.Kind.TCP_PING, targetIds)

    private fun startBatchTest(kind: NodeTestBatch.Kind, targetIds: List<Long>?, customLabel: String? = null) {
        if (nodeTests.isRunning) {
            showBatchTestProgress()
            return
        }
        val isAll = isCurrentAllGroups()
        val group = DataStore.currentGroup()
        val label = customLabel ?: if (isAll) getString(R.string.group_tab_all) else group.displayName()
        val started = if (kind == NodeTestBatch.Kind.URL_TEST) {
            nodeTests.startUrlTest(label, isAll, group.id, targetIds)
        } else {
            nodeTests.startTcpPing(label, isAll, group.id, targetIds)
        }
        if (started) showBatchTestProgress()
    }

    private fun showBatchTestProgress() {
        nodeTests.expanded = true
        renderTestPanel()
    }

    private val testPanelActions = object : NodeTestPanel.Actions {
        override fun onToggle() {
            nodeTests.expanded = !nodeTests.expanded
            renderTestPanel()
        }

        override fun onMinimize() {
            nodeTests.expanded = false
            renderTestPanel()
        }

        override fun onStop() = nodeTests.stop()

        override fun onRetryFailed() {
            nodeTests.retryFailed()
        }

        override fun onSortByDelay() {
            sortByDelayOnce = true
            getCurrentGroupFragment()?.adapter?.reloadProfiles()
        }

        override fun onClose() = nodeTests.dismissFinished()
    }

    /**
     * 批 B-1：对所选节点执行一个批量动作。目标顺序 = 当前列表顺序，其他分组的已选追加在后（按 id）；
     * 读库在后台，[block] 在 Default 线程执行，界面更新自行切回主线程。
     */
    private fun launchNodeBatch(block: suspend (List<ProxyEntity>) -> Unit) {
        val ordered = nodeBatch.orderedSelected(visibleNodeIds())
        if (ordered.isEmpty()) {
            safeSnackbar(R.string.node_batch_empty)
            return
        }
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.Default) {
            val profiles = loadProfilesInOrder(ordered)
            if (profiles.isEmpty()) onMainDispatcher { safeSnackbar(R.string.node_batch_empty) }
            else block(profiles)
        }
    }

    /** 按给定顺序读出节点（分块查询，避免超过 SQLite 变量上限），不存在的跳过。 */
    private suspend fun loadProfilesInOrder(ids: List<Long>): List<ProxyEntity> = withContext(Dispatchers.IO) {
        val byId = ids.distinct().chunked(500).flatMap { SagerDatabase.proxyDao.getEntities(it) }.associateBy { it.id }
        ids.mapNotNull { byId[it] }
    }

    private fun reloadAllNodePages() {
        if (pagerAdapter != null) adapter.groupFragments.values.forEach { it.adapter?.reloadProfiles() }
    }

    /** 「删除所选」：正在使用的节点按现有规则不可删；其余弹统一的危险确认（标题写数量、正文写不可撤销）。 */
    internal fun confirmNodeBatchDelete(): AlertDialog? {
        val ordered = nodeBatch.orderedSelected(visibleNodeIds())
        if (ordered.isEmpty()) {
            safeSnackbar(R.string.node_batch_empty)
            return null
        }
        if (DataStore.serviceState.started && DataStore.currentProfile in ordered) {
            safeSnackbar(R.string.node_batch_delete_blocked_in_use)
            return null
        }
        val count = ordered.size
        return DangerConfirm.show(
            requireContext(),
            getString(R.string.danger_delete_selected_title, count),
            getString(R.string.danger_delete_selected_message, count),
            R.string.delete,
        ) { deleteNodeBatch(ordered) }
    }

    /** 确认后删除所选并退出多选；与「清理重复节点」相同的批量删除路径（删库、编辑器成员清理、重排、重载）。 */
    private fun deleteNodeBatch(ids: List<Long>) {
        exitNodeBatchMode()
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.Default) {
            val profiles = loadProfilesInOrder(ids)
            if (profiles.isEmpty()) return@launch
            if (DataStore.serviceState.started && profiles.any { it.id == DataStore.currentProfile }) {
                onMainDispatcher { safeSnackbar(R.string.node_batch_delete_blocked_in_use) }
                return@launch
            }
            val removed = profiles.map { it.id }.toSet()
            withContext(Dispatchers.IO) {
                if (DataStore.selectedProxy in removed) DataStore.selectedProxy = 0L
                SagerDatabase.proxyDao.deleteProxy(profiles)
                io.nekohasekai.sagernet.group.editor.GroupEditorStore.removeDeletedMembers(removed)
            }
            profiles.map { it.groupId }.distinct().filter { it > 0L }.forEach { gid ->
                GroupManager.rearrange(gid)
                GroupManager.postReload(gid)
            }
            onMainDispatcher {
                reloadAllNodePages()
                safeSnackbar((context ?: SagerNet.application).getString(R.string.node_batch_deleted, profiles.size))
            }
        }
    }

    /** 当前页签可见的节点 id（当前分组 + 搜索过滤 + 隐藏不可用之后，按列表顺序）。 */
    internal fun visibleNodeIds(): List<Long> = getCurrentGroupFragment()?.adapter?.configurationIdList?.toList().orEmpty()

    /** 批 B-1：进入多选。不改当前页签、搜索词与滚动位置；只换顶栏动作、显示批量条与行勾选。 */
    internal fun enterNodeBatchMode() {
        if (select || isNodeBatchMode || !isToolbarInitialized) return
        val menu = toolbar.menu
        nodeBatchSavedVisibility = nodeBatchHiddenItems.associateWith { menu.findItem(it)?.isVisible ?: false }
        isNodeBatchMode = true
        nodeBatch.clear()
        toolbar.inflateMenu(R.menu.node_batch_menu)
        renderNodeBatchChrome()
        rebindAllNodeRows()
    }

    /** 批 B-1：退出多选。清空已选，顶栏菜单项与可见性、标题、nodes_summary 恢复为进入前的样子。 */
    internal fun exitNodeBatchMode() {
        if (!isNodeBatchMode) return
        isNodeBatchMode = false
        nodeBatch.clear()
        if (isToolbarInitialized) {
            val menu = toolbar.menu
            menu.removeGroup(R.id.group_node_batch)
            nodeBatchSavedVisibility.forEach { (id, visible) -> menu.findItem(id)?.isVisible = visible }
            // 多选期间可能开合过搜索：「+」与标题跟随当前搜索状态（与 cancelSearch / 搜索展开时的规则一致）。
            menu.findItem(R.id.action_add)?.isVisible = !select && !isSearchActive
            toolbar.title = if (isSearchActive) "" else getString(R.string.tab_nodes)
        }
        nodeBatchSavedVisibility = emptyMap()
        view?.findViewById<View>(R.id.node_batch_bar)?.isVisible = false
        view?.findViewById<View>(R.id.nodes_summary)?.isVisible = true
        rebindAllNodeRows()
    }

    /** 行点击：切换勾选，只刷新该行的选择状态。 */
    internal fun toggleNodeBatch(profileId: Long) {
        if (!isNodeBatchMode) return
        nodeBatch.toggle(profileId)
        if (pagerAdapter != null) adapter.groupFragments.values.forEach { it.adapter?.refreshProfileState(setOf(profileId)) }
        renderNodeBatchChrome()
    }

    private fun nodeBatchBulk(action: (List<Long>) -> Unit) {
        if (!isNodeBatchMode) return
        val visible = visibleNodeIds()
        action(visible)
        if (pagerAdapter != null) adapter.groupFragments.values.forEach { it.adapter?.refreshProfileState(visible.toSet()) }
        renderNodeBatchChrome()
    }

    /** 列表内容变化（换页签、搜索、重载）后刷新「含其他分组 M」。 */
    internal fun onVisibleNodesChanged() {
        if (isNodeBatchMode) renderNodeBatchChrome()
    }

    private fun renderNodeBatchChrome() {
        if (!isNodeBatchMode) return
        if (isToolbarInitialized) {
            toolbar.title = getString(R.string.node_batch_selected_title, nodeBatch.size)
            nodeBatchHiddenItems.forEach { toolbar.menu.findItem(it)?.isVisible = false }
        }
        val root = view ?: return
        root.findViewById<View>(R.id.nodes_summary)?.isVisible = false
        root.findViewById<View>(R.id.node_batch_bar)?.isVisible = true
        val others = nodeBatch.otherCount(visibleNodeIds())
        root.findViewById<TextView>(R.id.node_batch_count)?.text = if (others > 0) {
            getString(R.string.node_batch_count_others, nodeBatch.size, others)
        } else getString(R.string.node_batch_count, nodeBatch.size)
    }

    /** 进入/退出多选时整行重绑（勾选图标语义与行菜单按钮可见性都变了）。 */
    private fun rebindAllNodeRows() {
        if (pagerAdapter == null) return
        adapter.groupFragments.values.forEach { fragment ->
            fragment.adapter?.let { it.notifyItemRangeChanged(0, it.itemCount) }
        }
    }

    private fun renderTestPanel() {
        val panel = testPanel ?: return
        panel.render(if (select) null else nodeTests.snapshot(), nodeTests.expanded)
        updateTestPanelInset()
        updateTestProgressMenu()
    }

    private fun updateTestPanelInset() {
        val panel = testPanel?.root
        val inset = if (panel != null && panel.isVisible && panel.height > 0) {
            panel.height + ((panel.layoutParams as? ViewGroup.MarginLayoutParams)?.bottomMargin ?: 0)
        } else 0
        if (inset == testPanelInset) return
        testPanelInset = inset
        if (pagerAdapter != null) adapter.groupFragments.values.forEach { it.updateListBottomPadding() }
    }

    /** 最小化后的重开入口：「更多」里的「查看测速进度 (N/M)」，有批次（运行中或已结束未关闭）时显示。 */
    private fun updateTestProgressMenu() {
        if (!isToolbarInitialized) return
        val item = toolbar.menu.findItem(R.id.action_test_progress) ?: return
        val snapshot = if (select) null else nodeTests.snapshot()
        item.isVisible = snapshot != null
        if (snapshot != null) item.title = getString(R.string.test_panel_menu_progress, snapshot.done, snapshot.total)
    }

    private fun clearSortByDelayOnce() {
        if (!sortByDelayOnce) return
        sortByDelayOnce = false
        if (pagerAdapter != null) adapter.groupFragments.values.forEach { it.adapter?.reloadProfiles() }
    }

    private fun onNodeTestChanged(event: NodeTestViewModel.Event) {
        if (view == null) return
        when (event) {
            NodeTestViewModel.Event.STARTED, NodeTestViewModel.Event.DISMISSED -> clearSortByDelayOnce()
            NodeTestViewModel.Event.STOPPED -> if (pagerAdapter != null) {
                adapter.groupFragments.values.forEach { it.adapter?.reloadProfiles() }
            }
            NodeTestViewModel.Event.PROGRESS, NodeTestViewModel.Event.FINISHED -> Unit
        }
        renderTestPanel()
    }

    inner class GroupPagerAdapter : FragmentStateAdapter(this),
        ProfileManager.Listener,
        GroupManager.Listener {

        private var initialGroupsLoad = true
        var selectedGroupIndex = 0
        var groupList: ArrayList<ProxyGroup> = ArrayList()
        var groupFragments: HashMap<Long, GroupFragment> = HashMap()
        private val reloadGeneration = AtomicLong()

        fun reload(now: Boolean = false) {
            if (groupPagerView == null || (!now && !isCurrentGroupPagerAdapter(this))) return
            val generation = reloadGeneration.incrementAndGet()

            if (!select) {
                groupPager.unregisterOnPageChangeCallback(updateSelectedCallback)
            }

            runOnDefaultDispatcher {
                var newGroupList = ArrayList(SagerDatabase.groupDao.allGroups())
                if (newGroupList.isEmpty()) {
                    SagerDatabase.groupDao.createGroup(ProxyGroup(ungrouped = true))
                    newGroupList = ArrayList(SagerDatabase.groupDao.allGroups())
                }
                // 彻底过滤已禁用的分组，绝不在主界面顶部 Tab 栏与轮播列表中展示
                newGroupList.removeAll { !it.ungrouped && DataStore.isGroupDisabled(it.id) }
                newGroupList.find { it.ungrouped }?.let {
                    if (SagerDatabase.proxyDao.countByGroup(it.id) == 0L) {
                        newGroupList.remove(it)
                    }
                }
                if (newGroupList.isEmpty()) {
                    // 若所有分组均被禁用，以未分组作为保底视图，避免白屏或空崩溃
                    SagerDatabase.groupDao.createGroup(ProxyGroup(ungrouped = true))
                    newGroupList = ArrayList(SagerDatabase.groupDao.allGroups().filter { it.ungrouped })
                }

                if (generation != reloadGeneration.get()) return@runOnDefaultDispatcher

                val browsingGroupId = if (selectedGroupIndex in 0 until groupList.size) {
                    groupList[selectedGroupIndex].id
                } else {
                    DataStore.selectedGroup
                }
                var selectedGroup = if (browsingGroupId > 0L && newGroupList.any { it.id == browsingGroupId }) {
                    browsingGroupId
                } else {
                    selectedItem?.groupId?.takeIf { gid -> newGroupList.any { it.id == gid } }
                        ?: newGroupList.firstOrNull { it.id > 0L }?.id
                        ?: DataStore.currentGroupId()
                }
                if (newGroupList.none { it.id == selectedGroup }) {
                    selectedGroup = newGroupList.firstOrNull()?.id ?: 0L
                }
                if (DataStore.selectedGroup != selectedGroup && selectedGroup > 0L) {
                    DataStore.selectedGroup = selectedGroup
                }
                var newSelectedGroupIndex: Int? = null
                if (selectedGroup > 0L) {
                    newSelectedGroupIndex = newGroupList.indexOfFirst { it.id == selectedGroup }.takeIf { it >= 0 }
                } else if (newGroupList.isNotEmpty()) {
                    selectedGroup = newGroupList[0].id
                    if (DataStore.selectedGroup != selectedGroup) {
                        DataStore.selectedGroup = selectedGroup
                    }
                    newSelectedGroupIndex = 0
                }

                // 校验当前选中节点是否属于已禁用的分组；若属于，则平滑降级切换至首个未禁用的可用节点
                if (DataStore.selectedProxy > 0L) {
                    val currentProxy = SagerDatabase.proxyDao.getById(DataStore.selectedProxy)
                    if (currentProxy != null && DataStore.isGroupDisabled(currentProxy.groupId)) {
                        val fallback = SagerDatabase.proxyDao.getAll().firstOrNull { !DataStore.isGroupDisabled(it.groupId) }
                        DataStore.selectedProxy = fallback?.id ?: 0L
                    }
                }

                // Inject "All" tab sentinel at position 0 when the setting is enabled
                if ((DataStore.showAllGroupsTab || !select) && newGroupList.isNotEmpty()) {
                    val sentinelGroup = ProxyGroup().apply {
                        id = ALL_GROUPS_SENTINEL_ID
                        name = app.getString(R.string.group_tab_all)
                    }
                    newGroupList.add(0, sentinelGroup)
                    // Shift the real-group index by 1 to account for sentinel at 0
                    if (newSelectedGroupIndex != null && newSelectedGroupIndex!! >= 0) {
                        newSelectedGroupIndex = newSelectedGroupIndex!! + 1
                    }
                }

                val reloadAdapter = this@GroupPagerAdapter
                // 页面在查询期间销毁时跳过投递（不再在后台线程解引用已置空的 groupPager）。
                GroupReloadHandoff.dispatch(
                    immediate = now,
                    activityPoster = activity?.let { host -> { r: Runnable -> host.runOnUiThread(r) } },
                    pagerPoster = { groupPagerView?.let { pager -> { r: Runnable -> pager.post(r); Unit } } },
                ) {
                    val viewOwner = viewLifecycleOwnerLiveData.value
                    if (generation == reloadGeneration.get() && viewOwner != null &&
                        isCurrentGroupPagerAdapter(reloadAdapter)
                    ) {
                        viewOwner.lifecycleScope.launch(Dispatchers.Main.immediate) {
                            profileStateInitialized.await()
                            if (generation != reloadGeneration.get() ||
                                viewLifecycleOwnerLiveData.value !== viewOwner ||
                                !isCurrentGroupPagerAdapter(reloadAdapter)
                            ) {
                                return@launch
                            }
                            refreshProfileState()
                            if (!select && initialGroupsLoad && newGroupList.firstOrNull()?.id == ALL_GROUPS_SENTINEL_ID) {
                                newSelectedGroupIndex = 0
                            }
                            initialGroupsLoad = false
                            newSelectedGroupIndex?.let { selectedGroupIndex = it }
                            groupFragments.keys.retainAll(newGroupList.map { it.id }.toSet())
                            groupList = newGroupList
                            notifyDataSetChanged()
                            if (!isUserInteractingWithPager && newSelectedGroupIndex != null && groupPager.currentItem != selectedGroupIndex) {
                                groupPager.setCurrentItem(selectedGroupIndex, false)
                            }
                            groupPager.post { realignGroupPager() }
                            // Show tab if there are ≥2 real groups (or ≥3 items including sentinel)
                            val realGroupCount = groupList.count { it.id != ALL_GROUPS_SENTINEL_ID }
                            val hideTab = realGroupCount < 2
                            tabLayout.isGone = hideTab
                            toolbar.elevation = 0f
                            toolbar.setTitle(R.string.tab_nodes)
                            if (isNodeBatchMode) renderNodeBatchChrome()
                            refreshNodeSummary()
                            if (!select) {
                                groupPager.registerOnPageChangeCallback(updateSelectedCallback)
                            }
                        }
                    }
                }
            }
        }

        init {
            reload(true)
        }

        override fun getItemCount(): Int {
            return groupList.size
        }

        override fun createFragment(position: Int): Fragment {
            return GroupFragment().apply {
                proxyGroup = groupList[position]
                isAllGroupsTab = (proxyGroup.id == ALL_GROUPS_SENTINEL_ID)
                groupFragments[proxyGroup.id] = this
                if (position == selectedGroupIndex) {
                    selected = true
                }
            }
        }

        override fun getItemId(position: Int): Long {
            return pagerStableIdOf(groupList[position].id)
        }

        override fun containsItem(itemId: Long): Boolean {
            return groupList.any { pagerStableIdOf(it.id) == itemId }
        }

        override suspend fun groupAdd(group: ProxyGroup) {
            tabLayoutView?.post {
                if (!isCurrentGroupPagerAdapter(this)) return@post
                groupList.add(group)
                tabLayout.isGone = groupList.count { it.id != ALL_GROUPS_SENTINEL_ID } < 2

                notifyItemInserted(groupList.size - 1)
                tabLayout.getTabAt(groupList.size - 1)?.select()
            }
        }

        override suspend fun groupRemoved(groupId: Long) {
            reload()
        }

        override suspend fun groupUpdated(group: ProxyGroup) {
            reload()
        }

        override suspend fun groupUpdated(groupId: Long) {
            reload()
        }

        override suspend fun onAdd(profile: ProxyEntity) {
            if (groupList.find { it.id == profile.groupId } == null) {
                DataStore.selectedGroup = profile.groupId
                reload()
            }
        }

        override suspend fun onUpdated(data: List<TrafficData>) = Unit

        override suspend fun onUpdated(profile: ProxyEntity, noTraffic: Boolean) = Unit

        override suspend fun onRemoved(groupId: Long, profileId: Long) {
            val group = groupList.find { it.id == groupId } ?: return
            if (group.ungrouped && kotlinx.coroutines.withContext(Dispatchers.IO) { SagerDatabase.proxyDao.countByGroup(groupId) } == 0L) {
                reload()
            }
        }
    }

    class GroupFragment : Fragment() {

        lateinit var proxyGroup: ProxyGroup
        var selected = false
        /** True when this fragment represents the synthetic "All Groups" tab. */
        var isAllGroupsTab = false

        override fun onCreateView(
            inflater: LayoutInflater,
            container: ViewGroup?,
            savedInstanceState: Bundle?,
        ): View {
            return LayoutProfileListBinding.inflate(inflater).also {
                UiChrome.applyInformationCard(it.subscriptionGlassSurface)
            }.root
        }

        private var undoManagerValue: UndoSnackbarManager<ProxyEntity>? = null
        var undoManager: UndoSnackbarManager<ProxyEntity>
            get() = requireNotNull(undoManagerValue)
            set(value) { undoManagerValue = value }
        var adapter: ConfigurationAdapter? = null

        override fun onSaveInstanceState(outState: Bundle) {
            super.onSaveInstanceState(outState)

            if (::proxyGroup.isInitialized) {
                outState.putParcelable("proxyGroup", proxyGroup)
            }
        }

        override fun onViewStateRestored(savedInstanceState: Bundle?) {
            super.onViewStateRestored(savedInstanceState)

            savedInstanceState?.getParcelable<ProxyGroup>("proxyGroup")?.also {
                proxyGroup = it
                isAllGroupsTab = (it.id == ALL_GROUPS_SENTINEL_ID)
                if (adapter == null) onViewCreated(requireView(), null)
            }
        }

        private val isEnabled: Boolean
            get() {
                return DataStore.serviceState.let { it.canStop || it == BaseService.State.Stopped }
            }

        private var layoutManagerValue: RecyclerView.LayoutManager? = null
        var layoutManager: RecyclerView.LayoutManager
            get() = requireNotNull(layoutManagerValue)
            set(value) { layoutManagerValue = value }
        private lateinit var itemTouchHelper: ItemTouchHelper
        private val alwaysShowAddress: Boolean
            get() = (parentFragment as? ConfigurationFragment)?.alwaysShowAddress == true

        private fun setupItemTouchHelper() {
            if (select) return
            
            if (::itemTouchHelper.isInitialized) {
                itemTouchHelper.attachToRecyclerView(null)
            }
            
            itemTouchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(0, 0) {
                override fun getMovementFlags(
                    recyclerView: RecyclerView,
                    viewHolder: RecyclerView.ViewHolder
                ): Int {
                    val dragFlags = if (ProfileListPrefs.gridLayout) {
                        ItemTouchHelper.UP or ItemTouchHelper.DOWN or ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT
                    } else {
                        ItemTouchHelper.UP or ItemTouchHelper.DOWN
                    }
                    return makeMovementFlags(dragFlags, 0) // No swipe flags
                }

                override fun getSwipeDirs(
                    recyclerView: RecyclerView,
                    viewHolder: RecyclerView.ViewHolder,
                ): Int {
                    return 0
                }

                override fun getDragDirs(
                    recyclerView: RecyclerView,
                    viewHolder: RecyclerView.ViewHolder,
                ): Int {
                    // 「按延迟排序（仅本次）」期间展示顺序不等于保存的顺序，禁止拖动以免写乱 userOrder。
                    return if (isEnabled && (parentFragment as? ConfigurationFragment)?.sortByDelayOnce != true) {
                        if (ProfileListPrefs.gridLayout) {
                            ItemTouchHelper.UP or ItemTouchHelper.DOWN or ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT
                        } else {
                            ItemTouchHelper.UP or ItemTouchHelper.DOWN
                        }
                    } else 0
                }

                override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
                }

                override fun onMove(
                    recyclerView: RecyclerView,
                    viewHolder: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder,
                ): Boolean {
                    val fromPosition = viewHolder.bindingAdapterPosition
                    val toPosition = target.bindingAdapterPosition
                    
                    if (fromPosition == RecyclerView.NO_POSITION || toPosition == RecyclerView.NO_POSITION) {
                        return false
                    }
                    
                    adapter?.move(fromPosition, toPosition)
                    return true
                }

                override fun clearView(
                    recyclerView: RecyclerView,
                    viewHolder: RecyclerView.ViewHolder,
                ) {
                    super.clearView(recyclerView, viewHolder)
                    adapter?.commitMove()
                }

            })
            itemTouchHelper.attachToRecyclerView(configurationListView)
        }
        private var listView: RecyclerView? = null
        var configurationListView: RecyclerView
            get() = requireNotNull(listView)
            set(value) { listView = value }
        private fun runOnDefaultDispatcher(block: suspend kotlinx.coroutines.CoroutineScope.() -> Unit): kotlinx.coroutines.Job =
            viewLifecycleOwner.lifecycleScope.launch(kotlinx.coroutines.Dispatchers.Default, block = block)

        val select by lazy {
            try {
                (parentFragment as ConfigurationFragment).select
            } catch (e: Exception) {
                Logs.e(e)
                false
            }
        }
        val selectedItem by lazy {
            try {
                (parentFragment as ConfigurationFragment).selectedItem
            } catch (e: Exception) {
                Logs.e(e)
                null
            }
        }

        /**
         * preview.6 复审 P3-3：行上最近一次绑定显示的「已过期」与否（只记有测速结果的行）。
         * 30 秒轻量巡检只对翻转的行 notifyItemChanged，不全量刷新、不写数据库。
         */
        private val shownStale = HashMap<Long, Boolean>()
        private var staleTicker: Job? = null

        fun recordShownStale(id: Long, label: NodeTestLabel) {
            when (label) {
                is NodeTestLabel.LastOk -> shownStale[id] = label.stale
                is NodeTestLabel.LastFailed -> shownStale[id] = label.stale
                NodeTestLabel.Untested -> shownStale.remove(id)
            }
        }

        private fun refreshStaleRows(now: Long = System.currentTimeMillis()) {
            val adapter = adapter ?: return
            if (listView == null) return
            val entries = shownStale.entries.iterator()
            while (entries.hasNext()) {
                val (id, shown) = entries.next()
                val entity = adapter.configurationList[id]
                if (entity == null) {
                    entries.remove()
                    continue
                }
                if (NodeRowState.isStale(entity.lastTestedAt, now) != shown) {
                    val index = adapter.configurationIdList.indexOf(id)
                    if (index >= 0) adapter.notifyItemChanged(index) else entries.remove()
                }
            }
        }

        override fun onPause() {
            staleTicker?.cancel()
            staleTicker = null
            super.onPause()
        }

        override fun onResume() {
            super.onResume()
            if (view != null) {
                staleTicker?.cancel()
                staleTicker = viewLifecycleOwner.lifecycleScope.launch {
                    while (isActive) {
                        refreshStaleRows()
                        delay(30_000)
                    }
                }
            }

            if ((listView != null) && configurationListView.size == 0) {
                configurationListView.adapter = adapter
                runOnDefaultDispatcher {
                    adapter?.reloadProfiles()
                }
            } else if (!(listView != null)) {
                if (adapter == null) onViewCreated(requireView(), null)
            }
            checkOrderMenu()
            updateSubscriptionInfoCard()
            val pf = parentFragment as? ConfigurationFragment
            if (pf == null || (!pf.isSearchActive && pf.currentSearchQuery.isBlank())) {
                configurationListView.requestFocus()
            }
        }

        fun checkOrderMenu() {
            if (select) return

            val pf = requireParentFragment() as? ToolbarFragment ?: return
            val menu = pf.toolbar.menu
            menu.findItem(R.id.action_hide_unavailable)?.isChecked = DataStore.hideUnavailableProfiles
            val origin = menu.findItem(R.id.action_order_origin)
            val byName = menu.findItem(R.id.action_order_by_name)
            val byDelay = menu.findItem(R.id.action_order_by_delay)
            val currentOrder = if (isAllGroupsTab) DataStore.allGroupsOrder else proxyGroup.order
            when (currentOrder) {
                GroupOrder.ORIGIN -> {
                    origin.isChecked = true
                }

                GroupOrder.BY_NAME -> {
                    byName.isChecked = true
                }

                GroupOrder.BY_DELAY -> {
                    byDelay.isChecked = true
                }
            }

            fun updateTo(order: Int) {
                if (isAllGroupsTab) {
                    DataStore.allGroupsOrder = order
                    runOnDefaultDispatcher {
                        onMainDispatcher {
                            adapter?.reloadProfiles()
                        }
                    }
                } else {
                    val needUpdateDb = proxyGroup.order != order
                    proxyGroup.order = order
                    runOnDefaultDispatcher {
                        if (needUpdateDb) {
                            GroupManager.updateGroup(proxyGroup)
                        }
                        onMainDispatcher {
                            adapter?.reloadProfiles()
                        }
                    }
                }
            }

            origin.setOnMenuItemClickListener {
                it.isChecked = true
                updateTo(GroupOrder.ORIGIN)
                true
            }
            byName.setOnMenuItemClickListener {
                it.isChecked = true
                updateTo(GroupOrder.BY_NAME)
                true
            }
            byDelay.setOnMenuItemClickListener {
                it.isChecked = true
                updateTo(GroupOrder.BY_DELAY)
                true
            }

            // preview.18 UI 改造：显示设置
            menu.findItem(R.id.action_display_settings)?.setOnMenuItemClickListener {
                (parentFragment as? ConfigurationFragment)?.toggleDisplayPanel()
                true
            }
        }

        private val nodeSections = NodeSectionLayout()
        private val sectionDecoration = object : RecyclerView.ItemDecoration() {
            private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            override fun getItemOffsets(outRect: android.graphics.Rect, child: View, parent: RecyclerView, state: RecyclerView.State) {
                val item = nodeSections.item(parent.getChildAdapterPosition(child)) ?: return
                val columns = (parent.layoutManager as? androidx.recyclerview.widget.GridLayoutManager)?.spanCount ?: 1
                if (item.offset < columns) outRect.top = dp2px(30)
            }
            override fun onDraw(canvas: android.graphics.Canvas, parent: RecyclerView, state: RecyclerView.State) {
                if (!ProfileListPrefs.gridLayout) {
                    // UI 重设计批次 3：单列密集行之间画 1dp 分隔线，代替卡片描边。
                    paint.color = requireContext().getColor(R.color.minimal_line)
                    val left = parent.paddingLeft.toFloat() + dp2px(16)
                    val right = (parent.width - parent.paddingRight).toFloat()
                    for (index in 0 until parent.childCount) {
                        val child = parent.getChildAt(index)
                        val bottom = child.bottom.toFloat() + child.translationY
                        canvas.drawRect(left, bottom - 1f, right, bottom, paint)
                    }
                }
                paint.color = requireContext().getColor(R.color.minimal_secondary)
                paint.textSize = 12 * resources.displayMetrics.scaledDensity
                for (index in 0 until parent.childCount) {
                    val child = parent.getChildAt(index)
                    val item = nodeSections.item(parent.getChildAdapterPosition(child)) ?: continue
                    if (item.offset != 0) continue
                    val name = (parentFragment as? ConfigurationFragment)?.pagerAdapter?.groupList?.find { it.id == item.groupId }?.displayName()
                        ?: proxyGroup.displayName()
                    val text = getString(R.string.minimal_node_section, name, item.count)
                    val clipped = android.text.TextUtils.ellipsize(text, android.text.TextPaint(paint), (parent.width - parent.paddingLeft - parent.paddingRight).toFloat(), android.text.TextUtils.TruncateAt.END).toString()
                    canvas.drawText(clipped, parent.paddingLeft.toFloat() + dp2px(4), child.top.toFloat() - dp2px(8), paint)
                }
            }
        }

        private fun setupLayoutManager() {
            layoutManager = if (ProfileListPrefs.gridLayout) {
                // @author 雾晚: Honor manual double-column selection at every width/font size.
                FixedGridLayoutManager(configurationListView, ProfileListPrefs.columnCount).apply {
                    spanSizeLookup = object : androidx.recyclerview.widget.GridLayoutManager.SpanSizeLookup() {
                        override fun getSpanSize(position: Int) = nodeSections.span(position, spanCount)
                    }
                }
            } else {
                FixedLinearLayoutManager(configurationListView)
            }
        }
        
        fun rebuildNodeSections() {
            val current = adapter ?: return
            nodeSections.update(current.configurationIdList.map { current.configurationList[it]?.groupId ?: proxyGroup.id })
            configurationListView.invalidateItemDecorations()
            (parentFragment as? ConfigurationFragment)?.refreshNodeSummary()
        }

        fun switchLayoutMode() {
            setupLayoutManager()
            configurationListView.layoutManager = layoutManager
            
            setupItemTouchHelper()
            
            adapter?.notifyDataSetChanged()
        }

        override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
            if (!::proxyGroup.isInitialized) return
            (parentFragment as? ConfigurationFragment)?.pagerAdapter?.groupFragments?.set(proxyGroup.id, this)

            configurationListView = view.findViewById(R.id.configuration_list)
            configurationListView.setHasFixedSize(true)
            configurationListView.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
            setupLayoutManager()
            configurationListView.layoutManager = layoutManager
            adapter = ConfigurationAdapter()
            configurationListView.addItemDecoration(sectionDecoration)
            adapter?.registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
                // @author 雾晚：DiffUtil 批量派发期间跳过，批次结束后统一重建一次分节信息
                private fun rebuild() {
                    if (adapter?.batchUpdating == true) return
                    rebuildNodeSections()
                }
                override fun onChanged() = rebuild()
                override fun onItemRangeInserted(positionStart: Int, itemCount: Int) = rebuild()
                override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) = rebuild()
                override fun onItemRangeMoved(fromPosition: Int, toPosition: Int, itemCount: Int) = rebuild()
            })
            ProfileManager.addListener(adapter!!)
            GroupManager.addListener(adapter!!)
            configurationListView.adapter = adapter
            configurationListView.setItemViewCacheSize(20)
            // @author 雾晚：延迟/测速结果逐行刷新时不做交叉淡入，批量测试期间列表不再闪烁
            (configurationListView.itemAnimator as? androidx.recyclerview.widget.SimpleItemAnimator)
                ?.supportsChangeAnimations = false
            setupAdaptiveListChrome()
            configurationListView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                    if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                        adapter?.flushPendingTrafficUpdates()
                    }
                }
            })

            if (!select) {
                undoManager = UndoSnackbarManager(activity as MainActivity, adapter!!)
                setupItemTouchHelper()
            }
            updateSubscriptionInfoCard(view)
        }

        fun updateSubscriptionInfoCard(targetView: View? = this.view) {
            val root = targetView ?: return
            val card = root.findViewById<MaterialCardView>(R.id.card_subscription_info) ?: return

            if (select || !::proxyGroup.isInitialized || !DataStore.showSubscriptionInfoCard) {
                card.isGone = true
                return
            }

            val currentGroup = io.nekohasekai.sagernet.database.DatabaseThreads.blockingOffMain { SagerDatabase.groupDao.getById(proxyGroup.id) } ?: proxyGroup
            proxyGroup = currentGroup

            val tvTitle = root.findViewById<TextView>(R.id.tv_subscription_title)
            val tvExpire = root.findViewById<TextView>(R.id.tv_expire_date)
            val layoutTraffic = root.findViewById<View>(R.id.layout_traffic_details)
            val tvTrafficStat = root.findViewById<TextView>(R.id.tv_traffic_stat)
            val tvTrafficRemaining = root.findViewById<TextView>(R.id.tv_traffic_remaining)
            val tvNodeCount = root.findViewById<TextView>(R.id.tv_node_count)
            val tvLastUpdated = root.findViewById<TextView>(R.id.tv_last_updated)

            if (isAllGroupsTab || currentGroup.type != GroupType.SUBSCRIPTION || currentGroup.subscription == null) {
                val groupName = if (isAllGroupsTab) {
                    getString(R.string.group_tab_all)
                } else {
                    currentGroup.displayName()
                }
                tvTitle?.text = groupName
                tvExpire?.isGone = true
                layoutTraffic?.isGone = true
                tvLastUpdated?.isGone = true
                val count = adapter?.configurationIdList?.size ?: 0
                tvNodeCount?.text = resources.getQuantityString(R.plurals.ui_subscription_node_count, count, count)
                card.isVisible = true
                return
            }

            layoutTraffic?.isVisible = true
            val sub = currentGroup.subscription!!
            tvTitle?.text = currentGroup.name ?: getString(R.string.subscription_info)

            var usedBytes = 0L
            var totalBytes = 0L
            var expireMillis = 0L

            if (!sub.subscriptionUserinfo.isNullOrBlank()) {
                val info = sub.subscriptionUserinfo
                fun extract(pattern: String): Long {
                    return Regex(pattern, RegexOption.IGNORE_CASE).find(info)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
                }
                val up = extract("upload=([0-9]+)")
                val down = extract("download=([0-9]+)")
                usedBytes = up + down
                totalBytes = extract("total=([0-9]+)")
                val exp = extract("expire=([0-9]+)")
                if (exp > 0L) {
                    expireMillis = if (exp > 100_000_000_000L) exp else exp * 1000L
                }
            } else if (sub.bytesUsed != null || sub.bytesRemaining != null) {
                usedBytes = sub.bytesUsed ?: 0L
                totalBytes = (sub.bytesUsed ?: 0L) + (sub.bytesRemaining ?: 0L)
                if (sub.expiryDate != null && sub.expiryDate > 0) {
                    val exp = sub.expiryDate.toLong()
                    expireMillis = if (exp > 100_000_000_000L) exp else exp * 1000L
                }
            }

            // 仅在完全没有提取到任何流量信息时，尝试从节点名称回退
            var fallbackExpireStr: String? = null
            var fallbackTrafficStr: String? = null
            var fallbackUsedStr: String? = null
            var isUnlimited = false
            if (usedBytes == 0L && totalBytes == 0L && expireMillis <= 0L) {
                val expireRegex = Regex(".*(?:套餐到期|到期时间|过期时间|到期)[：:]\\s*([0-9]{4}[-/][0-9]{2}[-/][0-9]{2})", RegexOption.IGNORE_CASE)
                val trafficRegex = Regex(".*(?:剩余流量|可用流量|剩余)[：:]\\s*([0-9.]+\\s*[KMGT]?B|无限|不限|不限量)", RegexOption.IGNORE_CASE)
                val usedRegex = Regex(".*(?:已用流量|已用|已使用)[：:]\\s*([0-9.]+\\s*[KMGT]?B)", RegexOption.IGNORE_CASE)
                val allGroupProfiles = io.nekohasekai.sagernet.database.DatabaseThreads.blockingOffMain { SagerDatabase.proxyDao.getByGroup(currentGroup.id) }
                for (p in allGroupProfiles) {
                    val name = p.displayName()
                    if (expireMillis <= 0L && fallbackExpireStr == null) {
                        val m = expireRegex.find(name)
                        if (m != null) {
                            fallbackExpireStr = m.groupValues[1]
                            try {
                                val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
                                expireMillis = sdf.parse(fallbackExpireStr.replace('/', '-'))?.time ?: 0L
                            } catch (_: Throwable) {}
                        }
                    }
                    if (fallbackTrafficStr == null) {
                        val m = trafficRegex.find(name)
                        if (m != null) {
                            val candidate = m.groupValues[1].trim()
                            if (candidate.contains("无限") || candidate.contains("不限")) {
                                isUnlimited = true
                            } else {
                                fallbackTrafficStr = candidate
                            }
                        }
                    }
                    if (fallbackUsedStr == null) {
                        val m = usedRegex.find(name)
                        if (m != null) {
                            fallbackUsedStr = m.groupValues[1].trim()
                        }
                    }
                }
            }

            if (totalBytes > 0L) {
                val remainBytes = (totalBytes - usedBytes).coerceAtLeast(0L)
                val usedStr = usedBytes.toBytesString()
                val remainStr = remainBytes.toBytesString()
                tvTrafficStat?.text = getString(R.string.traffic_available, remainStr)
                tvTrafficRemaining?.text = getString(R.string.traffic_used, usedStr)
                tvTrafficRemaining?.isVisible = true
            } else if (usedBytes > 0L) {
                val usedStr = usedBytes.toBytesString()
                tvTrafficStat?.text = getString(R.string.traffic_available, getString(R.string.traffic_unlimited))
                tvTrafficRemaining?.text = getString(R.string.traffic_used, usedStr)
                tvTrafficRemaining?.isVisible = true
            } else if (fallbackTrafficStr != null) {
                tvTrafficStat?.text = getString(R.string.traffic_available, fallbackTrafficStr)
                if (fallbackUsedStr != null) {
                    tvTrafficRemaining?.text = getString(R.string.traffic_used, fallbackUsedStr)
                    tvTrafficRemaining?.isVisible = true
                } else {
                    tvTrafficRemaining?.isGone = true
                }
            } else if (isUnlimited) {
                tvTrafficStat?.text = getString(R.string.traffic_available, getString(R.string.traffic_unlimited))
                tvTrafficRemaining?.isGone = true
            } else {
                tvTrafficStat?.text = getString(R.string.traffic_available, getString(R.string.traffic_unlimited))
                tvTrafficRemaining?.isGone = true
            }

            if (expireMillis > 0L) {
                val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(expireMillis))
                tvExpire?.text = getString(R.string.subscription_expire, dateStr)
                tvExpire?.isVisible = true
            } else if (fallbackExpireStr != null) {
                tvExpire?.text = getString(R.string.subscription_expire, fallbackExpireStr)
                tvExpire?.isVisible = true
            } else {
                tvExpire?.text = getString(R.string.ui_subscription_no_expiry)
                tvExpire?.isVisible = true
            }

            val count = adapter?.configurationIdList?.size ?: 0
            tvNodeCount?.text = resources.getQuantityString(R.plurals.ui_subscription_node_count, count, count)

            if (sub.lastUpdated != null && sub.lastUpdated > 0) {
                val updatedStr = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(sub.lastUpdated.toLong() * 1000L))
                tvLastUpdated?.text = getString(R.string.ui_subscription_updated, updatedStr)
                tvLastUpdated?.isVisible = true
            } else {
                tvLastUpdated?.isGone = true
            }

            card.isVisible = true
        }

        // @author 雾晚: view-scoped listeners; no preference rewrite or service/test work.
        private var emptyListObserver: RecyclerView.AdapterDataObserver? = null

        internal fun updateListBottomPadding() {
            val list = listView ?: return
            // 批 A-2：底部测速面板可见时加上它的高度，最后一行可以滚到面板之上。
            list.updatePadding(bottom = dp2px(12) + ((parentFragment as? ConfigurationFragment)?.testPanelInset ?: 0))
        }

        private fun setupAdaptiveListChrome() {
            emptyListObserver = object : RecyclerView.AdapterDataObserver() {
                private fun updateEmptyState() {
                    view?.findViewById<TextView>(R.id.profiles_empty)?.isVisible = adapter?.itemCount == 0
                }
                override fun onChanged() = updateEmptyState()
                override fun onItemRangeInserted(positionStart: Int, itemCount: Int) = updateEmptyState()
                override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) = updateEmptyState()
            }.also { adapter?.registerAdapterDataObserver(it) }
            updateListBottomPadding()
        }

        private var activeNodePopupMenu: PopupMenu? = null

        override fun onDestroyView() {
            emptyListObserver?.let { adapter?.unregisterAdapterDataObserver(it) }
            emptyListObserver = null
            if ((listView != null)) {
                if (::itemTouchHelper.isInitialized) itemTouchHelper.attachToRecyclerView(null)
                configurationListView.clearOnScrollListeners()
                configurationListView.setOnTouchListener(null)
                configurationListView.adapter = null
                configurationListView.layoutManager = null
                configurationListView.recycledViewPool.clear()
            }
            adapter?.let {
                ProfileManager.removeListener(it)
                GroupManager.removeListener(it)
            }
            if ((undoManagerValue != null)) undoManager.flush()
            adapter = null
            listView = null
            layoutManagerValue = null
            undoManagerValue = null
            (parentFragment as? ConfigurationFragment)?.pagerAdapter?.groupFragments?.let { fragments ->
                if (::proxyGroup.isInitialized && fragments[proxyGroup.id] === this) fragments.remove(proxyGroup.id)
            }
            activeNodePopupMenu?.dismiss()
            activeNodePopupMenu = null
            super.onDestroyView()
        }

        override fun onDestroy() {
            activeNodePopupMenu?.dismiss()
            activeNodePopupMenu = null
            adapter?.let {
                ProfileManager.removeListener(it)
                GroupManager.removeListener(it)
            }

            super.onDestroy()

            if (!(undoManagerValue != null)) return
            undoManager.flush()
        }


        inner class ConfigurationAdapter : RecyclerView.Adapter<ConfigurationHolder>(),
            ProfileManager.Listener,
            GroupManager.Listener,
            UndoSnackbarManager.Interface<ProxyEntity>,
            SmoothFastScrollRecyclerView.PopupTextProvider {

            // PR-3: 快滚弹窗文本（上游 PopupTextProvider 的 wanBox 适配；顺序判定与本 fragment 既有 currentOrder 口径一致）
            override fun getPopupText(position: Int, itemCount: Int): String {
                val id = configurationIdList.getOrNull(position) ?: return ""
                val entity = configurationList[id]
                val order = if (isAllGroupsTab) DataStore.allGroupsOrder else proxyGroup.order
                return SmoothFastScrollMath.formatProfilePopupText(
                    position = position,
                    itemCount = itemCount,
                    sortByName = (order == GroupOrder.BY_NAME),
                    displayName = entity?.displayName(),
                )
            }

            init {
                setHasStableIds(true)
                registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
                    override fun onChanged() { listRevision++ }
                    override fun onItemRangeChanged(positionStart: Int, itemCount: Int) { listRevision++ }
                    override fun onItemRangeChanged(positionStart: Int, itemCount: Int, payload: Any?) { listRevision++ }
                    override fun onItemRangeInserted(positionStart: Int, itemCount: Int) { listRevision++ }
                    override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) { listRevision++ }
                    override fun onItemRangeMoved(fromPosition: Int, toPosition: Int, itemCount: Int) { listRevision++ }
                })
            }

            var configurationIdList: MutableList<Long> = mutableListOf()
            val allConfigurationIdList: MutableList<Long> = mutableListOf()
            val configurationList = HashMap<Long, ProxyEntity>()
            private val pendingTrafficUpdates = HashSet<Long>()
            private val profileStatePayload = Any()

            private fun getItem(profileId: Long): ProxyEntity =
                configurationList[profileId]!! // A deleted group is handled by the existing bind guard; never query SQLite here.

            private fun getItemAt(index: Int) = getItem(configurationIdList[index])

            private fun hasMiddleRow(p: ProxyEntity): Boolean {
                val showTraffic = p.rx + p.tx != 0L
                val bean = p.requireBean()
                val address = if (alwaysShowAddress && bean.name.isNotBlank()) {
                    bean.displayAddress()
                } else ""
                return !((!showTraffic || p.status <= 0) && address.isBlank())
            }

            fun neighbourHasMiddleRow(position: Int): Boolean {
                if (position == RecyclerView.NO_POSITION) return false
                val lm = (layoutManager as? FixedGridLayoutManager) ?: return false
                val spanCount = lm.spanCount
                val rowCount = lm.rowIndexOf(position)
                var rowMax = (rowCount + 1) * spanCount - 1
                if (rowMax >= itemCount) rowMax = itemCount - 1
                var rowStart = rowCount * spanCount
                if (rowStart < 0) rowStart = 0
                for (i in rowStart..rowMax) {
                    if (i == position) continue
                    if (try {
                            hasMiddleRow(getItemAt(i))
                        } catch (e: Exception) {
                            false
                        }
                    ) return true
                }
                return false
            }

            override fun onCreateViewHolder(
                parent: ViewGroup,
                viewType: Int,
            ): ConfigurationHolder {
                return ConfigurationHolder(
                    LayoutInflater.from(parent.context)
                        .inflate(R.layout.layout_profile, parent, false)
                )
            }

            override fun getItemId(position: Int): Long {
                return configurationIdList[position]
            }

            override fun onBindViewHolder(holder: ConfigurationHolder, position: Int) {
                try {
                    holder.bind(getItemAt(position))
                } catch (ignored: NullPointerException) { // when group deleted
                }
            }

            override fun onBindViewHolder(
                holder: ConfigurationHolder,
                position: Int,
                payloads: List<Any>,
            ) {
                if (payloads.isNotEmpty() && payloads.all { it === profileStatePayload }) {
                    try {
                        holder.bindProfileState(getItemAt(position))
                    } catch (ignored: NullPointerException) { // when group deleted
                    }
                } else {
                    onBindViewHolder(holder, position)
                }
            }

            override fun onViewRecycled(holder: ConfigurationHolder) {
                holder.lastSelfHasMiddleRow = null
                holder.lastBoundTx = Long.MIN_VALUE
                holder.lastBoundRx = Long.MIN_VALUE
            }

            override fun onViewAttachedToWindow(holder: ConfigurationHolder) {
                super.onViewAttachedToWindow(holder)
                val profileId = holder.itemId
                val cached = configurationList[profileId] ?: return
                if (holder.lastBoundTx == cached.tx && holder.lastBoundRx == cached.rx) return
                if (configurationListView.scrollState != RecyclerView.SCROLL_STATE_IDLE) {
                    pendingTrafficUpdates.add(profileId)
                    return
                }
                updateVisibleTraffic(profileId, holder)
            }

            private fun updateVisibleTraffic(
                profileId: Long,
                visibleHolder: ConfigurationHolder? = null,
            ) {
                val cached = configurationList[profileId] ?: return
                val holder = if (visibleHolder != null) {
                    visibleHolder
                } else {
                    configurationListView.findViewHolderForItemId(profileId)
                        as? ConfigurationHolder ?: return
                }
                if (holder.lastBoundTx == cached.tx && holder.lastBoundRx == cached.rx) return

                val index = holder.bindingAdapterPosition
                val previousHasMiddleRow = holder.lastSelfHasMiddleRow
                val previouslyShowedTraffic = holder.lastBoundTx != Long.MIN_VALUE &&
                        holder.lastBoundRx != Long.MIN_VALUE &&
                        holder.lastBoundTx + holder.lastBoundRx != 0L
                val showTraffic = cached.tx + cached.rx != 0L

                if (previousHasMiddleRow == null || previouslyShowedTraffic != showTraffic) {
                    holder.bind(cached)
                } else if (showTraffic) {
                    holder.bindTraffic(cached)
                }

                if (index != RecyclerView.NO_POSITION && previousHasMiddleRow != null &&
                    previousHasMiddleRow != holder.lastSelfHasMiddleRow
                ) {
                    refreshSameRowNeighbours(index)
                }
            }

            fun flushPendingTrafficUpdates() {
                if (pendingTrafficUpdates.isEmpty()) return
                for (index in 0 until configurationListView.childCount) {
                    val holder = configurationListView.getChildViewHolder(
                        configurationListView.getChildAt(index)
                    ) as? ConfigurationHolder ?: continue
                    val profileId = holder.itemId
                    if (profileId in pendingTrafficUpdates) {
                        updateVisibleTraffic(profileId, holder)
                    }
                }
                pendingTrafficUpdates.clear()
            }

            fun refreshSameRowNeighbours(position: Int) {
                if (position == RecyclerView.NO_POSITION) return
                val lm = (layoutManager as? FixedGridLayoutManager) ?: return
                val spanCount = lm.spanCount
                val rowCount = lm.rowIndexOf(position)
                var rowMax = (rowCount + 1) * spanCount - 1
                if (rowMax >= itemCount) rowMax = itemCount - 1
                var rowStart = rowCount * spanCount
                if (rowStart < 0) rowStart = 0
                configurationListView.post {
                    for (i in rowStart..rowMax) {
                        if (i == position) continue
                        notifyItemChanged(i)
                    }
                }
            }

            fun refreshFromPosition(startPosition: Int) {
                if (layoutManager !is FixedGridLayoutManager) return
                val start = startPosition.coerceAtLeast(0)
                if (start >= itemCount) return
                val count = itemCount - start
                configurationListView.post {
                    notifyItemRangeChanged(start, count)
                }
            }

            override fun getItemCount(): Int {
                return configurationIdList.size
            }

            fun refreshProfileState(profileIds: Set<Long>) {
                profileIds.forEach { profileId ->
                    val index = configurationIdList.indexOf(profileId)
                    if (index >= 0) notifyItemChanged(index, profileStatePayload)
                }
            }

            private val updated = HashSet<ProxyEntity>()

            var batchUpdating = false
                private set

            private fun sameDisplay(a: ProxyEntity?, b: ProxyEntity?): Boolean = sameNodeDisplay(a, b)

            // All publications stay on Main. Diff calculation sees immutable IDs/content flags only.
            // Any intervening adapter notification invalidates the snapshot; the newest request retries.
            private var diffGeneration = 0
            private var listRevision = 0

            // Batch 4b: node labels disambiguated within the displayed list;
            // the source is the owning group's display name. Cached per list
            // revision and keyed by stable profile ID.
            private var nodeLabelCacheRevision = -1
            private var nodeLabelCache: Map<Long, String> = emptyMap()

            fun displayLabel(entity: ProxyEntity): String {
                if (nodeLabelCacheRevision != listRevision) {
                    val pf = parentFragment as? ConfigurationFragment
                    val groupNames = pf?.pagerGroupsOrEmpty()
                        ?.filter { it.id != ALL_GROUPS_SENTINEL_ID }
                        ?.associate { it.id to it.displayName() }
                        .orEmpty()
                    val items = configurationList.values.map { profile ->
                        ResourceDisplayLabels.Item(
                            profile.id,
                            profile.displayName(),
                            groupNames[profile.groupId] ?: proxyGroup.displayName(),
                        )
                    }
                    nodeLabelCache = ResourceDisplayLabels.labels(items)
                    nodeLabelCacheRevision = listRevision
                }
                return nodeLabelCache[entity.id] ?: entity.displayName()
            }

            private fun submitIdChange(
                requestedIds: List<Long>,
                newEntities: Map<Long, ProxyEntity>? = null,
                isCurrent: () -> Boolean = { true },
                afterApply: () -> Unit = {},
            ) {
                val generation = ++diffGeneration
                val newIds = requestedIds.toList()
                viewLifecycleOwner.lifecycleScope.launch(Dispatchers.Main.immediate) {
                    while (generation == diffGeneration && adapter === this@ConfigurationAdapter && listView != null) {
                        val revision = listRevision
                        val oldIds = configurationIdList.toList()
                        val changedIds = if (newEntities == null) emptySet() else newIds.filterTo(HashSet()) {
                            !sameDisplay(configurationList[it], newEntities[it])
                        }
                        val diff = withContext(Dispatchers.Default) {
                            NodeListDiff.calculate(oldIds, newIds, changedIds)
                        }
                        if (generation != diffGeneration || !isCurrent() || adapter !== this@ConfigurationAdapter || listView == null) return@launch
                        if (revision != listRevision) {
                            // A structural/content event may make either a DB or filter result stale.
                            // Reload current data rather than replaying a filter captured before that event.
                            reloadProfiles()
                            return@launch
                        }
                        if (newEntities != null) {
                            configurationList.clear()
                            configurationList.putAll(newEntities)
                            allConfigurationIdList.clear()
                            allConfigurationIdList.addAll(newEntities.keys)
                        }
                        configurationIdList.clear()
                        configurationIdList.addAll(newIds)
                        batchUpdating = true
                        try {
                            diff.dispatchUpdatesTo(this@ConfigurationAdapter)
                        } finally {
                            batchUpdating = false
                        }
                        rebuildNodeSections()
                        afterApply()
                        return@launch
                    }
                }
            }

            fun filter(@Suppress("UNUSED_PARAMETER") name: String) {
                // Search and DB updates share a publication generation. Filtering a cached map
                // could cancel a fresh DB result and resurrect deleted rows; reload both together.
                ++diffGeneration
                reloadProfiles()
            }

            fun move(from: Int, to: Int) {
                if (from == to) return

                if (layoutManager is FixedGridLayoutManager) {
                    moveDualColumn(from, to)
                } else {
                    moveLinear(from, to)
                }
            }
            
            private fun moveLinear(from: Int, to: Int) {
                val first = getItemAt(from)
                var previousOrder = first.userOrder
                val (step, range) = if (from < to) Pair(1, from until to) else Pair(
                    -1, to + 1 downTo from
                )
                for (i in range) {
                    val next = getItemAt(i + step)
                    val order = next.userOrder
                    next.userOrder = previousOrder
                    previousOrder = order
                    configurationIdList[i] = next.id
                    updated.add(next)
                }
                first.userOrder = previousOrder
                configurationIdList[to] = first.id
                updated.add(first)
                notifyItemMoved(from, to)
            }
            
            private fun moveDualColumn(from: Int, to: Int) {
                val draggedItemId = configurationIdList[from]

                configurationIdList.removeAt(from)
                configurationIdList.add(to, draggedItemId)
                
                for (i in configurationIdList.indices) {
                    val item = getItem(configurationIdList[i])
                    val newOrder = (i + 1).toLong()
                    if (item.userOrder != newOrder) {
                        item.userOrder = newOrder
                        updated.add(item)
                    }
                }
                
                notifyItemMoved(from, to)
            }

            fun commitMove() = runOnDefaultDispatcher {
                updated.forEach { SagerDatabase.proxyDao.updateProxy(it) }
                updated.clear()
                onMainDispatcher {
                    if (layoutManager is FixedGridLayoutManager) {
                        notifyDataSetChanged()
                    }
                }
            }

            fun clearTrafficStatistics() {
                // phase2: only rows whose counters changed are rebound (was notifyDataSetChanged)
                for (profile in configurationList.values) {
                    if (profile.tx != 0L || profile.rx != 0L) {
                        profile.tx = 0
                        profile.rx = 0
                        val index = configurationIdList.indexOf(profile.id)
                        if (index >= 0) notifyItemChanged(index)
                    }
                }
            }

            fun clearTestResults() {
                reloadProfiles()
            }

            val liveSpeedTests = HashMap<Long, SpeedTestSnapshot>()

            fun updateSpeedTestLive(profileId: Long, sample: SpeedTestSnapshot) {
                liveSpeedTests[profileId] = sample
                val index = configurationIdList.indexOf(profileId)
                if (index >= 0) notifyItemChanged(index)
            }

            fun clearSpeedTestLive() {
                // phase2: rebind only the rows that showed a live sample
                val ids = liveSpeedTests.keys.toList()
                liveSpeedTests.clear()
                ids.forEach { id -> configurationIdList.indexOf(id).takeIf { it >= 0 }?.let(::notifyItemChanged) }
            }

            fun updateSpeedTestResult(profileId: Long, outcome: SpeedTestOutcome) {
                liveSpeedTests.remove(profileId)
                val profile = configurationList[profileId] ?: run { reloadProfiles(); return }
                configurationList[profileId] = profile
                profile.speedTestMode = outcome.mode
                profile.speedTestDownloadBitsPerSecond = outcome.downloadBitsPerSecond
                profile.speedTestUploadBitsPerSecond = outcome.uploadBitsPerSecond
                val index = configurationIdList.indexOf(profileId)
                if (index >= 0) notifyItemChanged(index)
            }

            fun remove(pos: Int) {
                if (pos < 0) return
                configurationIdList.removeAt(pos)
                notifyItemRemoved(pos)
                refreshFromPosition(pos - 1)
                updateSubscriptionInfoCard()
            }

            override fun undo(actions: List<Pair<Int, ProxyEntity>>) {
                for ((index, item) in actions) {
                    configurationListView.post {
                        configurationList[item.id] = item
                        configurationIdList.add(index, item.id)
                        notifyItemInserted(index)
                        refreshFromPosition(index - 1)
                        updateSubscriptionInfoCard()
                    }
                }
            }

            override fun commit(actions: List<Pair<Int, ProxyEntity>>) {
                // A committed deletion must survive view destruction. Capture IDs only.
                val ids = actions.map { it.second.groupId to it.second.id }
                app.applicationScope.launch {
                    for ((groupId, id) in ids) ProfileManager.deleteProfile(groupId, id)
                }
            }

            override suspend fun onAdd(profile: ProxyEntity) {
                if (profile.groupId != proxyGroup.id && !configurationIdList.contains(profile.id)) return

                listView?.post {
                    if (adapter !== this || listView == null) return@post
                    if ((undoManagerValue != null)) {
                        undoManager.flush()
                    }
                    if (configurationIdList.contains(profile.id)) {
                        configurationList[profile.id] = profile
                        val index = configurationIdList.indexOf(profile.id)
                        notifyItemChanged(index)
                        return@post
                    }
                    val pos = itemCount
                    configurationList[profile.id] = profile
                    configurationIdList.add(profile.id)
                    notifyItemInserted(pos)
                    refreshFromPosition(pos - 1)
                    updateSubscriptionInfoCard()
                }
            }

            override suspend fun onUpdated(profile: ProxyEntity, noTraffic: Boolean) {
                if (profile.groupId != proxyGroup.id && !configurationIdList.contains(profile.id)) return
                if (noTraffic) {
                    (parentFragment as? ConfigurationFragment)?.refreshProfileState()
                }
                listView?.post {
                    if (adapter !== this || listView == null) return@post
                    val index = configurationIdList.indexOf(profile.id)
                    if (index < 0) return@post
                    if ((undoManagerValue != null)) {
                        undoManager.flush()
                    }
                    val cachedProfile = configurationList[profile.id]
                    val updatedProfile = if (noTraffic && cachedProfile != null) {
                        profile.copy(
                            tx = cachedProfile.tx,
                            rx = cachedProfile.rx,
                        ).also { it.dirty = profile.dirty }
                    } else {
                        profile
                    }
                    val contentChanged = !noTraffic ||
                            cachedProfile == null ||
                            cachedProfile != updatedProfile ||
                            cachedProfile.dirty != updatedProfile.dirty ||
                            cachedProfile.displayName() != updatedProfile.displayName()
                    configurationList[profile.id] = updatedProfile
                    if (noTraffic && !contentChanged) return@post

                    val newHasMiddleRow = hasMiddleRow(updatedProfile)
                    val holder = layoutManager.findViewByPosition(index)
                        ?.let { configurationListView.getChildViewHolder(it) } as? ConfigurationHolder
                    val previous = holder?.lastSelfHasMiddleRow
                    notifyItemChanged(index)
                    if (previous != null && previous != newHasMiddleRow) {
                        refreshSameRowNeighbours(index)
                    }
                }
            }

            override suspend fun onUpdated(data: List<TrafficData>) {
                try {
                    onMainDispatcher {
                        if (adapter !== this@ConfigurationAdapter || listView == null) return@onMainDispatcher
                        for (update in data) {
                            val cached = configurationList[update.id] ?: continue
                            if (cached.tx == update.tx && cached.rx == update.rx) continue

                            cached.tx = update.tx
                            cached.rx = update.rx
                            if (configurationListView.scrollState != RecyclerView.SCROLL_STATE_IDLE) {
                                pendingTrafficUpdates.add(update.id)
                            } else {
                                updateVisibleTraffic(update.id)
                            }
                        }
                    }
                } catch (e: Exception) {
                    Logs.w(e)
                }
            }

            override suspend fun onRemoved(groupId: Long, profileId: Long) {
                if (groupId != proxyGroup.id && !isAllGroupsTab) return
                listView?.post {
                    if (adapter !== this || listView == null) return@post
                    val index = configurationIdList.indexOf(profileId)
                    if (index < 0) return@post
                    configurationIdList.removeAt(index)
                    configurationList.remove(profileId)
                    notifyItemRemoved(index)
                    refreshFromPosition(index - 1)
                    updateSubscriptionInfoCard()
                }
            }

            override suspend fun groupAdd(group: ProxyGroup) = Unit
            override suspend fun groupRemoved(groupId: Long) = Unit

            override suspend fun groupUpdated(group: ProxyGroup) {
                if (group.id != proxyGroup.id) return
                proxyGroup = group
                reloadProfiles()
            }

            override suspend fun groupUpdated(groupId: Long) {
                if (groupId != proxyGroup.id) return
                proxyGroup = withContext(Dispatchers.IO) {
                    SagerDatabase.groupDao.getById(groupId)
                } ?: return
                reloadProfiles()
            }

            private val reloadGeneration = java.util.concurrent.atomic.AtomicInteger()

            /**
             * phase2: the DB read / sort / filter now runs off the main thread (it was called via
             * onMainDispatcher from sort, hide-unavailable, test-result clearing …). Results are still
             * applied in listView.post; a generation counter drops results of an older reload that
             * finishes after a newer one.
             */
            fun reloadProfiles() {
                val generation = reloadGeneration.incrementAndGet()
                // Snapshot the adapter revision on Main before starting the DB read. Changes
                // during either the read or diff must invalidate this result, not be overwritten.
                listView?.post {
                    if (generation != reloadGeneration.get() || adapter !== this || listView == null) return@post
                    ++diffGeneration
                    val revision = listRevision
                    val search = SearchText.lower((parentFragment as? ConfigurationFragment)?.currentSearchQuery.orEmpty().trim())
                    runOnDefaultDispatcher { reloadProfilesNow(generation, revision, search) }
                }
            }

            private fun reloadProfilesNow(generation: Int, revision: Int, search: String) {
                var newProfiles = if (isAllGroupsTab) {
                    // All-groups tab: fetch every profile from non-disabled groups.
                    // phase2: one disabled-flag lookup per group instead of one per node (N SQLite reads).
                    val all = SagerDatabase.proxyDao.getAll()
                    val disabledGroups = all.mapTo(HashSet()) { it.groupId }.filterTo(HashSet()) { DataStore.isGroupDisabled(it) }
                    if (disabledGroups.isEmpty()) all else all.filter { it.groupId !in disabledGroups }
                } else {
                    if (!proxyGroup.ungrouped && DataStore.isGroupDisabled(proxyGroup.id)) {
                        emptyList()
                    } else {
                        SagerDatabase.proxyDao.getByGroup(proxyGroup.id)
                    }
                }
                val pf = parentFragment as? ConfigurationFragment
                if (pf?.excludedIds != null && pf.excludedIds.isNotEmpty()) {
                    val excludeSet = pf.excludedIds.toSet()
                    newProfiles = newProfiles.filter { it.id !in excludeSet }
                }
                val currentOrder = if (isAllGroupsTab) DataStore.allGroupsOrder else proxyGroup.order
                when (currentOrder) {
                    GroupOrder.ORIGIN -> {
                        if (isAllGroupsTab) {
                            newProfiles = newProfiles.sortedBy { it.id }
                        } else {
                            newProfiles = newProfiles.sortedBy { it.userOrder }
                        }
                    }

                    GroupOrder.BY_NAME -> {
                        newProfiles = newProfiles.sortedBy { it.displayName() }
                    }

                    GroupOrder.BY_DELAY -> {
                        newProfiles = newProfiles.sortedWith(
                            compareBy(
                                { if (it.status == 1 && it.ping > 0) 0 else 1 },
                                { if (it.status == 1 && it.ping > 0) it.ping else Int.MAX_VALUE },
                                { it.displayName() }
                            )
                        )
                    }
                }

                if (DataStore.hideUnavailableProfiles) {
                    val selectedProxy = selectedItem?.id ?: DataStore.selectedProxy
                    val available = newProfiles.filter { it.status == 0 || it.status == 1 || it.id == selectedProxy }
                    // 兜底策略：若某个分组内所有节点均测试不通，需有合理的空状态或全部展示兜底逻辑，避免列表直接变成空白界面。
                    if (available.isNotEmpty()) {
                        newProfiles = available
                    }
                }


                if (isAllGroupsTab) {
                    val groupOrder = SagerDatabase.groupDao.allGroups().mapIndexed { index, group -> group.id to index }.toMap()
                    newProfiles = newProfiles.sortedBy { groupOrder[it.groupId] ?: Int.MAX_VALUE }
                }
                if (pf?.sortByDelayOnce == true) {
                    // 批 A-2：仅本次按本轮测速延迟排序（纯展示，不改 GroupOrder / 设置 / 数据库）。
                    val byId = newProfiles.associateBy { it.id }
                    newProfiles = pf.nodeTests.orderByDelay(newProfiles.map { it.id }).mapNotNull { byId[it] }
                }
                val newProfileMap = newProfiles.associateBy { it.id }
                val newProfileIds = newProfiles.filter { entity ->
                    search.isEmpty() || SearchText.nodeMatches(search, entity.displayName(), entity.displayType(), entity.displayAddress())
                }.map { it.id }.distinct()

                var selectedProfileIndex = -1

                if (selected) {
                    if (pf?.multiSelect == true) {
                        val firstSelected = pf.multiSelectedIds.firstOrNull()
                        if (firstSelected != null) {
                            selectedProfileIndex = newProfileIds.indexOf(firstSelected)
                        }
                    } else {
                        val selectedProxy = selectedItem?.id ?: DataStore.selectedProxy
                        selectedProfileIndex = newProfileIds.indexOf(selectedProxy)
                    }
                }

                listView?.post {
                    if (adapter !== this || listView == null) return@post
                    if (generation != reloadGeneration.get()) return@post
                    if (revision != listRevision || search != SearchText.lower(pf?.currentSearchQuery.orEmpty().trim())) {
                        reloadProfiles()
                        return@post
                    }
                    submitIdChange(newProfileIds, newProfileMap, isCurrent = {
                        generation == reloadGeneration.get() &&
                                search == SearchText.lower(pf?.currentSearchQuery.orEmpty().trim())
                    }) {
                        if (selectedProfileIndex != -1) {
                            configurationListView.scrollTo(selectedProfileIndex, true)
                        } else if (newProfiles.isNotEmpty()) {
                            configurationListView.scrollTo(0, true)
                        }
                        updateSubscriptionInfoCard()
                        pf?.onVisibleNodesChanged()
                    }
                }
            }

        }


        inner class ConfigurationHolder(val view: View) : RecyclerView.ViewHolder(view),
            PopupMenu.OnMenuItemClickListener {

            lateinit var entity: ProxyEntity

            var lastSelfHasMiddleRow: Boolean? = null
            var lastBoundTx = Long.MIN_VALUE
            var lastBoundRx = Long.MIN_VALUE
            private fun showNodeCascadingMenu(anchor: View, proxyEntity: ProxyEntity) {
                if (select) return
                activeNodePopupMenu?.dismiss()
                val popup = PopupMenu(requireContext(), anchor)
                activeNodePopupMenu = popup
                popup.menuInflater.inflate(R.menu.profile_share_menu, popup.menu)

                val hasStd = proxyEntity.haveStandardLink()
                val hasLink = proxyEntity.haveLink()

                if (!hasStd) {
                    popup.menu.findItem(R.id.action_group_qr)?.subMenu?.removeItem(R.id.action_standard_qr)
                    popup.menu.findItem(R.id.action_group_clipboard)?.subMenu?.removeItem(
                        R.id.action_standard_clipboard
                    )
                }

                if (!hasLink) {
                    popup.menu.removeItem(R.id.action_group_qr)
                    popup.menu.removeItem(R.id.action_group_clipboard)
                }

                if (select) {
                    popup.menu.removeItem(R.id.action_delete)
                }

                popup.setOnMenuItemClickListener(this)
                popup.setOnDismissListener {
                    if (activeNodePopupMenu === popup) {
                        activeNodePopupMenu = null
                    }
                }
                popup.show()
            }

            val profileName: TextView = view.findViewById(R.id.profile_name)
            val profileType: TextView = view.findViewById(R.id.profile_type)
            val profileAddress: TextView = view.findViewById(R.id.profile_address)
            val profileStatus: TextView = view.findViewById(R.id.profile_status)

            val trafficText: TextView = view.findViewById(R.id.traffic_text)
            private val card = view as MaterialCardView
            private val cardStyle = ProfileCardStyle(view)
            private val selectedIndicator: View = view.findViewById(R.id.selected_indicator)
            val doubleColumnMenuButton: ImageView = view.findViewById(R.id.double_column_menu)

            init {
                view.setOnClickListener {
                    if (ProfileListPrefs.haptic) it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    val proxyEntity = entity
                    if (select) {
                        val pf = parentFragment as? ConfigurationFragment
                        if (pf?.multiSelect == true) {
                            pf.toggleMultiSelected(proxyEntity.id)
                        } else {
                            (requireActivity() as SelectCallback).returnProfile(proxyEntity.id)
                        }
                    } else if ((parentFragment as? ConfigurationFragment)?.isNodeBatchMode == true) {
                        // 批 B-1：多选中点行只切换勾选，不切换节点。
                        (parentFragment as ConfigurationFragment).toggleNodeBatch(proxyEntity.id)
                    } else {
                        selectProfile(proxyEntity)
                    }
                }
                profileStatus.setOnClickListener {
                    val proxyEntity = entity
                    if (ProfileListPrefs.gridLayout && profileStatus.text.isNotBlank()) {
                        MaterialAlertDialogBuilder(requireContext())
                            .setTitle(entity.displayName())
                            .setMessage(proxyEntity.error?.takeIf { proxyEntity.status == 2 || proxyEntity.status == 3 }
                                ?: "${profileType.text}\n${profileStatus.text}")
                            .setPositiveButton(android.R.string.ok, null).show()
                    } else if (proxyEntity.status == 3) {
                        alert(proxyEntity.error ?: "<?>" ).tryToShow()
                    }
                }
                profileStatus.isFocusable = false
                doubleColumnMenuButton.setOnClickListener {
                    if (ProfileListPrefs.haptic) it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    showNodeCascadingMenu(it, entity)
                }
                view.isLongClickable = false
                view.setOnLongClickListener(null)
            }



            private fun selectProfile(proxyEntity: ProxyEntity) {
                val pf = parentFragment as? ConfigurationFragment ?: return
                // @author 雾晚: submit every non-TV click in UI order, including a
                // rapid return to the original node while a prior click is pending.
                if (SagerNet.isTv && DataStore.selectedProxy == proxyEntity.id) {
                    if (DataStore.serviceState.started) SagerNet.stopService() else SagerNet.startService()
                } else {
                    // UI 重设计批次 3：不再乐观标成已选择；行先显示「切换中」，模块确认后才变为选中。
                    SagerNet.selectProfile(proxyEntity.id)
                }
            }

            private fun removeProfile(proxyEntity: ProxyEntity) {
                if (select) return
                val pf = parentFragment as? ConfigurationFragment
                val isSelected = pf?.isSelectedProfile(proxyEntity.id) == true
                val isConnected = DataStore.serviceState.started && (proxyEntity.id == DataStore.currentProfile || (isSelected && pf?.isCurrentProfile(proxyEntity.id) == true))
                if (isConnected) {
                    alert(getString(R.string.cannot_delete_active_profile)).tryToShow()
                    return
                }
                val currentAdapter = adapter ?: return
                val index = currentAdapter.configurationIdList.indexOf(proxyEntity.id)
                if (index < 0) return
                val removeAction = {
                    currentAdapter.remove(index)
                    undoManager.remove(index to proxyEntity)
                }
                if (DataStore.confirmProfileDelete) {
                    DangerConfirm.show(
                        requireContext(),
                        getString(R.string.danger_delete_node_title, proxyEntity.displayName()),
                        getString(R.string.danger_delete_node_message),
                        R.string.delete,
                    ) { removeAction() }
                } else {
                    removeAction()
                }
            }

            private var lastMark: NodeSelectionMark? = null

            /** 多选模式沿用勾选语义；普通模式用模块确认的选择标记（含切换中／切换失败）。 */
            private fun currentMark(pf: ConfigurationFragment, proxyEntity: ProxyEntity): NodeSelectionMark =
                if (pf.multiSelect) {
                    if (pf.isSelectedProfile(proxyEntity.id)) NodeSelectionMark.SELECTED else NodeSelectionMark.NONE
                } else if (pf.isNodeBatchMode) {
                    // 批 B-1：多选中 profile_check 表示批量勾选（ic_minimal_selected / ic_minimal_circle）。
                    if (pf.nodeBatch.contains(proxyEntity.id)) NodeSelectionMark.SELECTED else NodeSelectionMark.NONE
                } else pf.selectionMark(proxyEntity.id)

            private fun applySelected(mark: NodeSelectionMark) {
                lastMark = mark
                val selected = mark == NodeSelectionMark.SELECTED || mark == NodeSelectionMark.ACTIVE
                card.isSelected = selected
                // @author 雾晚: Keep full accessible state while using inline grid feedback.
                cardStyle.selection(mark)
                selectedIndicator.isVisible = false
                card.cardElevation = 0f
                // UI 重设计批次 3：单列为密集平铺行（无描边、分隔线由列表绘制），多列仍是卡片。
                cardStyle.surface(ProfileListPrefs.gridLayout, selected)
            }

            private fun speedTestResultText(proxyEntity: ProxyEntity): String? {
                val outcome = SpeedTestOutcome(
                    mode = proxyEntity.speedTestMode,
                    downloadBitsPerSecond = proxyEntity.speedTestDownloadBitsPerSecond,
                    uploadBitsPerSecond = proxyEntity.speedTestUploadBitsPerSecond,
                )
                val rates = outcome.rates()
                if (rates.isEmpty()) return null
                return rates.joinToString("  ") { rate ->
                    val direction = when (rate.direction) {
                        SpeedTestDirection.DOWNLOAD -> "↓"
                        SpeedTestDirection.UPLOAD -> "↑"
                    }
                    "$direction ${getString(R.string.speed_test_rate_mbps, rate.bitsPerSecond / 1_000_000.0)}"
                }
            }

            private var lastBoundExitIp: ProfileExitIpItem? = null

            private fun exitIpItem(pf: ConfigurationFragment, proxyEntity: ProxyEntity) = profileExitIpItem(
                isCurrentProfile = pf.isCurrentProfile(proxyEntity.id),
                connected = DataStore.serviceState.started && DataStore.serviceState.connected,
                landing = LandingIpManager.getCachedInfoFor(proxyEntity.id),
            )

            // F2 (Throne 1.4.5 reference): latency, exit IP and speed are separate items.
            private fun bindTestResult(
                proxyEntity: ProxyEntity,
                showTraffic: Boolean,
                speedTestText: String?,
                exitIp: ProfileExitIpItem?,
            ) {
                lastBoundExitIp = exitIp
                val text = SpannableStringBuilder()
                fun appendPart(value: CharSequence?, color: Int) {
                    if (value.isNullOrEmpty()) return
                    if (text.isNotEmpty()) text.append('\n')
                    val start = text.length
                    text.append(value)
                    text.setSpan(ForegroundColorSpan(color), start, text.length, SPAN_EXCLUSIVE_EXCLUSIVE)
                }

                val secondary = requireContext().getColorAttr(android.R.attr.textColorSecondary)
                val pf = parentFragment as? ConfigurationFragment
                when (pf?.let { currentMark(it, proxyEntity) }) {
                    NodeSelectionMark.SWITCHING -> appendPart(
                        getString(R.string.node_switching), requireContext().getColor(R.color.wb_status_busy))
                    NodeSelectionMark.SWITCH_FAILED -> appendPart(
                        getString(R.string.node_switch_failed_kept), requireContext().getColor(R.color.wb_status_error))
                    else -> Unit
                }
                // UI 重设计：测速结果一律是历史值；>30 分钟或时间未知标「已过期」，不冒充实时值。
                val label = NodeRowState.testLabel(
                    proxyEntity.status, proxyEntity.ping, proxyEntity.error,
                    proxyEntity.lastTestedAt, System.currentTimeMillis(),
                )
                recordShownStale(proxyEntity.id, label)
                when (label) {
                    is NodeTestLabel.LastOk -> appendPart(
                        getString(if (label.stale) R.string.node_stale_test_ms else R.string.node_last_test_ms, label.ms),
                        requireContext().getColor(R.color.minimal_secondary),
                    )

                    is NodeTestLabel.LastFailed -> if (proxyEntity.status == 2) appendPart(
                        getString(if (label.stale) R.string.node_stale_test_failed_reason else R.string.node_last_test_failed_reason, label.reason ?: "<?>"),
                        requireContext().getColour(R.color.wb_status_error),
                    ) else {
                        val error = proxyEntity.error ?: "<?>"
                        val friendly = Protocols.genFriendlyMsg(error)
                        appendPart(
                            getString(if (label.stale) R.string.node_stale_test_failed_reason else R.string.node_last_test_failed_reason,
                                if (friendly != error) friendly else getString(R.string.unavailable)),
                            requireContext().getColour(R.color.wb_status_error),
                        )
                    }

                    else -> if (speedTestText == null && showTraffic) {
                        appendPart(trafficText.text, secondary)
                        trafficText.text = ""
                    }
                }
                appendPart(exitIp?.let { getString(R.string.profile_test_exit_ip, it.label()) }, secondary)
                appendPart(speedTestText, secondary)
                profileStatus.text = text
            }

            fun bind(proxyEntity: ProxyEntity) {
                val pf = parentFragment as? ConfigurationFragment ?: return

                entity = proxyEntity
                val bean = proxyEntity.requireBean()
                cardStyle.apply(ProfileListPrefs.gridLayout)

                profileName.text = adapter?.displayLabel(proxyEntity) ?: bean.displayName()
                profileName.contentDescription = profileName.text
                profileType.text = proxyEntity.displayType()
                profileType.background = null
                profileType.setTextColor(requireContext().getColor(R.color.minimal_secondary))

                val rx = proxyEntity.rx
                val tx = proxyEntity.tx
                val live = adapter?.liveSpeedTests?.get(proxyEntity.id)
                val liveText = if (live != null && !live.done) {
                    when (live.stage) {
                        SpeedTestQueueRunner.STAGE_DOWNLOAD -> "↓ ${getString(R.string.speed_test_rate_mbps, live.downloadBitsPerSecond / 1_000_000.0)}"
                        SpeedTestQueueRunner.STAGE_UPLOAD -> "↑ ${getString(R.string.speed_test_rate_mbps, live.uploadBitsPerSecond / 1_000_000.0)}"
                        else -> null
                    }
                } else null
                val speedTestText = liveText ?: speedTestResultText(proxyEntity)

                val showTraffic = rx + tx != 0L
                trafficText.isVisible = showTraffic
                if (showTraffic) {
                    trafficText.text = view.context.getString(
                        R.string.traffic,
                        Formatter.formatFileSize(view.context, tx),
                        Formatter.formatFileSize(view.context, rx)
                    )
                }

                var address = if (pf.alwaysShowAddress && bean.name.isNotBlank()) {
                    bean.displayAddress()
                } else ""
                profileAddress.text = address
                profileAddress.contentDescription = address
                profileAddress.isSelected = true
                val trafficRowEmpty =
                    (!showTraffic || proxyEntity.status <= 0) && address.isBlank()
                (trafficText.parent as View).visibility = when {
                    !trafficRowEmpty -> View.VISIBLE
                    adapter?.neighbourHasMiddleRow(bindingAdapterPosition) == true -> View.INVISIBLE
                    else -> View.GONE
                }
                lastSelfHasMiddleRow = !trafficRowEmpty

                bindTestResult(proxyEntity, showTraffic, speedTestText, exitIpItem(pf, proxyEntity))

                doubleColumnMenuButton.isVisible = !select && !pf.isNodeBatchMode

                applySelected(currentMark(pf, proxyEntity))

                lastBoundTx = tx
                lastBoundRx = rx

            }

            fun bindProfileState(proxyEntity: ProxyEntity) {
                if (!::entity.isInitialized || entity.id != proxyEntity.id) {
                    bind(proxyEntity)
                    return
                }
                val pf = parentFragment as? ConfigurationFragment ?: return
                if (exitIpItem(pf, proxyEntity) != lastBoundExitIp) {
                    bind(proxyEntity)
                    return
                }
                val mark = currentMark(pf, proxyEntity)
                val transient = setOf(NodeSelectionMark.SWITCHING, NodeSelectionMark.SWITCH_FAILED)
                if (mark != lastMark && (mark in transient || lastMark?.let { it in transient } == true)) {
                    // 切换中／失败文案在状态行里，需要完整重绑
                    bind(proxyEntity)
                    return
                }
                applySelected(mark)
            }

            fun bindTraffic(proxyEntity: ProxyEntity) {
                if (entity.id != proxyEntity.id || lastMark == NodeSelectionMark.SWITCHING ||
                    lastMark == NodeSelectionMark.SWITCH_FAILED) {
                    bind(proxyEntity)
                    return
                }

                val traffic = view.context.getString(
                    R.string.traffic,
                    Formatter.formatFileSize(view.context, proxyEntity.tx),
                    Formatter.formatFileSize(view.context, proxyEntity.rx)
                )
                if (proxyEntity.status <= 0 && speedTestResultText(proxyEntity) == null) {
                    val exitIp = lastBoundExitIp
                    if (exitIp != null) {
                        trafficText.text = traffic
                        bindTestResult(proxyEntity, showTraffic = true, speedTestText = null, exitIp = exitIp)
                    } else if (profileStatus.text?.toString() != traffic) {
                        profileStatus.text = traffic
                        profileStatus.setTextColor(
                            requireContext().getColorAttr(android.R.attr.textColorSecondary)
                        )
                    }
                } else if (trafficText.text?.toString() != traffic) {
                    trafficText.text = traffic
                }
                lastBoundTx = proxyEntity.tx
                lastBoundRx = proxyEntity.rx
            }

            var currentName = ""

            fun export(link: String) {
                val success = SagerNet.trySetPrimaryClip(link)
                safeSnackbar(if (success) R.string.action_export_msg else R.string.action_export_err)
            }

            override fun onMenuItemClick(item: MenuItem): Boolean {
                try {
                    currentName = entity.displayName() ?: ""
                    when (item.itemId) {
                        R.id.action_test_profile_speed -> {
                            (parentFragment as? ConfigurationFragment)?.speedTestSingle(entity)
                        }
                        R.id.action_urltest -> {
                            (parentFragment as? ConfigurationFragment)?.urlTestSingle(entity)
                        }
                        R.id.action_edit -> {
                            val pf = parentFragment as? ConfigurationFragment
                            val isSelected = pf?.isSelectedProfile(entity.id) == true
                            val isConnected = DataStore.serviceState.started && (entity.id == DataStore.currentProfile || (isSelected && pf?.isCurrentProfile(entity.id) == true))
                            if (isConnected) {
                                alert(getString(R.string.cannot_edit_active_profile)).tryToShow()
                            } else {
                                view.context.startActivity(
                                    entity.settingIntent(
                                        view.context, proxyGroup.type == GroupType.SUBSCRIPTION
                                    )
                                )
                            }
                        }
                        R.id.action_delete -> {
                            removeProfile(entity)
                        }
                        R.id.action_standard_qr -> {
                            val hasStd = entity.haveStandardLink()
                            val stdLink = if (hasStd) entity.toStdLink() else null
                            val universalLink = if (entity.haveLink()) entity.requireBean().toUniversalLink() else null
                            QRCodeDialog(
                                stdLink = stdLink,
                                universalLink = universalLink,
                                displayName = currentName,
                                displayType = entity.displayType(),
                                typeInt = entity.type,
                                initialIsSn = false
                            ).showAllowingStateLoss(parentFragmentManager)
                        }
                        R.id.action_universal_qr -> {
                            val hasStd = entity.haveStandardLink()
                            val stdLink = if (hasStd) entity.toStdLink() else null
                            val universalLink = if (entity.haveLink()) entity.requireBean().toUniversalLink() else null
                            QRCodeDialog(
                                stdLink = stdLink,
                                universalLink = universalLink,
                                displayName = currentName,
                                displayType = entity.displayType(),
                                typeInt = entity.type,
                                initialIsSn = true
                            ).showAllowingStateLoss(parentFragmentManager)
                        }
                        R.id.action_standard_clipboard -> export(entity.toStdLink())
                        R.id.action_universal_clipboard -> export(
                            entity.requireBean().toUniversalLink()
                        )

                        R.id.action_config_export_clipboard -> export(entity.exportConfig().first)
                        R.id.action_config_export_file -> {
                            val cfg = entity.exportConfig()
                            DataStore.serverConfig = cfg.first
                            startFilesForResult(
                                (parentFragment as ConfigurationFragment).exportConfig, cfg.second
                            )
                        }
                    }
                } catch (e: Exception) {
                    Logs.w(e)
                    safeSnackbar(e.readableMessage)
                    return true
                }
                return true
            }
        }

    }

    internal val exportConfig =
        registerForActivityResult(ActivityResultContracts.CreateDocument()) { data ->
            if (data != null) {
                runOnDefaultDispatcher {
                    try {
                        val resolver = (context ?: MessageStore.getCurrentActivity() ?: SagerNet.application).contentResolver
                        resolver.openOutputStream(data)!!
                            .bufferedWriter()
                            .use {
                                it.write(DataStore.serverConfig)
                            }
                        onMainDispatcher {
                            safeSnackbar(R.string.action_export_msg)
                        }
                    } catch (e: Exception) {
                        Logs.w(e)
                        onMainDispatcher {
                            safeSnackbar(e.readableMessage)
                        }
                    }

                }
            }
        }

    private var pendingExportProfilesText: String? = null

    private val exportProfilesToFile =
        registerForActivityResult(ActivityResultContracts.CreateDocument()) { uri ->
            val text = pendingExportProfilesText
            pendingExportProfilesText = null
            if (uri != null && !text.isNullOrEmpty()) {
                runOnDefaultDispatcher {
                    try {
                        val resolver = (context ?: MessageStore.getCurrentActivity() ?: SagerNet.application).contentResolver
                        resolver.openOutputStream(uri)!!.bufferedWriter().use {
                            it.write(text)
                        }
                        onMainDispatcher {
                            safeSnackbar(R.string.action_export_msg)
                        }
                    } catch (e: Exception) {
                        Logs.w(e)
                        onMainDispatcher {
                            safeSnackbar(e.readableMessage)
                        }
                    }
                }
            }
        }

    /** 导出到剪贴板（整组/搜索结果/所选共用）；[message] 接收导出的节点数。在后台线程调用。 */
    private suspend fun exportLinksToClipboard(profiles: List<ProxyEntity>, message: (Int) -> String) {
        val links = profiles.mapNotNull { p ->
            runCatching { p.toStdLink(compact = true) }.getOrNull()?.takeIf { it.isNotBlank() }
        }.joinToString("\n")

        if (links.isBlank()) {
            onMainDispatcher {
                safeSnackbar(getString(R.string.config_no_standard_link_nodes))
            }
            return
        }

        onMainDispatcher {
            SagerNet.trySetPrimaryClip(links)
            safeSnackbar(message(profiles.size))
        }
    }

    /** 导出到文件（整组/搜索结果/所选共用）。在后台线程调用。 */
    private suspend fun exportLinksToFile(profiles: List<ProxyEntity>, name: String) {
        val links = profiles.mapNotNull { p ->
            runCatching { p.toStdLink(compact = true) }.getOrNull()?.takeIf { it.isNotBlank() }
        }.joinToString("\n")

        if (links.isBlank()) {
            onMainDispatcher {
                safeSnackbar(getString(R.string.config_no_standard_link_nodes))
            }
            return
        }

        pendingExportProfilesText = links
        onMainDispatcher {
            startFilesForResult(exportProfilesToFile, "profiles_${name}.txt")
        }
    }

    /** 二维码导出第一个可导出的节点（整组/搜索结果/所选共用）。在后台线程调用。 */
    private suspend fun exportFirstAsQr(profiles: List<ProxyEntity>) {
        val validProfiles = profiles.filter { it.haveStandardLink() || it.haveLink() }
        if (validProfiles.isEmpty()) {
            onMainDispatcher {
                safeSnackbar(getString(R.string.config_no_qr_nodes))
            }
            return
        }
        val first = validProfiles.first()
        val hasStd = first.haveStandardLink()
        val stdLink = if (hasStd) runCatching { first.toStdLink() }.getOrNull() else null
        val universalLink = if (first.haveLink()) runCatching { first.requireBean().toUniversalLink() }.getOrNull() else null
        val title = first.displayName() ?: ""
        onMainDispatcher {
            if (validProfiles.size > 1) {
                safeSnackbar(getString(R.string.config_qr_first_profile, validProfiles.size))
            }
            QRCodeDialog(
                stdLink = stdLink,
                universalLink = universalLink,
                displayName = title,
                displayType = first.displayType(),
                typeInt = first.type,
                initialIsSn = false
            ).showAllowingStateLoss(parentFragmentManager)
        }
    }

    private fun getProfilesForExport(): Pair<List<ProxyEntity>, String> {
        val isAll = isCurrentAllGroups()
        val isSearching = currentSearchQuery.isNotBlank()
        val currentFragment = getCurrentGroupFragment()

        if (isSearching && currentFragment?.adapter != null) {
            val ad = currentFragment.adapter!!
            val list = ad.configurationIdList.mapNotNull { id ->
                ad.configurationList[id] ?: ProfileManager.getProfile(id)
            }
            return Pair(list, "search_${currentSearchQuery.trim()}")
        }

        if (isAll) {
            val list = SagerDatabase.proxyDao.getAll().filter { !DataStore.isGroupDisabled(it.groupId) }
            return Pair(list, "all")
        }

        val groupId = DataStore.selectedGroup.takeIf { it > 0 } ?: DataStore.currentGroupId()
        val group = SagerDatabase.groupDao.getById(groupId)
        val list = if (DataStore.isGroupDisabled(groupId)) emptyList() else SagerDatabase.proxyDao.getByGroup(groupId)
        return Pair(list, group?.displayName() ?: "group_$groupId")
    }

    private var isCancelingSearch = false

    private fun cancelSearch(searchView: SearchView) {
        if (isCancelingSearch) return
        isCancelingSearch = true
        try {
            currentSearchQuery = ""
            searchJob?.cancel()
            getCurrentGroupFragment()?.adapter?.filter("")

            searchView.setQuery("", false)
            searchView.onActionViewCollapsed()
            val searchItem = toolbar.menu.findItem(R.id.action_search)
            searchItem?.collapseActionView()
            searchView.clearFocus()
            searchView.maxWidth = dp2px(48)

            toolbar.menu.findItem(R.id.action_add)?.isVisible = !select
            toolbar.title = getString(R.string.tab_nodes)

            val primaryColor = Theme.chromeTextColor(requireContext())

            // @author 雾晚 (phase 2): the legacy drawer is gone; cancelling search
            // restores the plain title bar instead of a hamburger icon.
            if (!select) toolbar.navigationIcon = null

            tintMenuIcons(toolbar.menu, primaryColor)

            val imm = requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.hideSoftInputFromWindow(searchView.windowToken, 0)
            updateToolbarMenuTitles()
            toolbar.post {
                toolbar.requestLayout()
            }
        } finally {
            isCancelingSearch = false
        }
    }

}
