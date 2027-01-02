package io.nekohasekai.sagernet.ui

import android.content.Intent
import android.os.Bundle
import android.text.format.Formatter
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.widget.PopupMenu
import androidx.appcompat.widget.Toolbar
import androidx.core.view.*
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.SimpleItemAnimator
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.GroupType
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.bg.SubscriptionUpdater
import io.nekohasekai.sagernet.database.*
import io.nekohasekai.sagernet.databinding.DialogSubscriptionUpdateChainBinding
import io.nekohasekai.sagernet.databinding.LayoutGroupItemBinding
import io.nekohasekai.sagernet.fmt.toUniversalLink
import io.nekohasekai.sagernet.group.GroupUpdater
import io.nekohasekai.sagernet.ktx.*
import io.nekohasekai.sagernet.widget.QRCodeDialog
import io.nekohasekai.sagernet.widget.UndoSnackbarManager
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import moe.matsuri.nb4a.utils.Util
import moe.matsuri.nb4a.utils.toBytesString
import java.lang.NumberFormatException
import java.util.*

class GroupFragment : ToolbarFragment(R.layout.layout_group),
    Toolbar.OnMenuItemClickListener {

    private fun runOnDefaultDispatcher(block: suspend kotlinx.coroutines.CoroutineScope.() -> Unit) = viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO, block = block)

    companion object {
        /** 订阅组更新一次（两个更新按钮与批 B-2 链式任务共用）：成功返回 true，失败只记日志。 */
        internal suspend fun updateGroup(group: ProxyGroup): Boolean = try {
            GroupUpdater.executeUpdate(group, false) == GroupUpdater.UpdateOutcome.SUCCESS
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Throwable) {
            Logs.w("Batch update failed for ${group.displayName()}: ${e.readableMessage}")
            false
        }
    }

    /** 批 B-2：订阅更新链式任务的执行方（Activity 级，切页不取消）。 */
    private val updateChain: SubscriptionUpdateChainViewModel by activityViewModels()
    /** 批 A 的测速执行方（同一个 Activity 级实例），链式任务的「自动测速」复用它。 */
    private val nodeTests: NodeTestViewModel by activityViewModels()

    /** N6：删除被路由规则引用的组时阻断，对话框定位到该组并可跳转到引用规则。 */
    fun showGroupDeleteBlocked(groupId: Long, ruleId: Long, ruleName: String) {
        runOnDefaultDispatcher {
            val groupName = SagerDatabase.groupDao.getById(groupId)?.displayName()
                ?: return@runOnDefaultDispatcher
            onMainDispatcher {
                if (!isAdded) return@onMainDispatcher
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle(groupName)
                    .setMessage(getString(R.string.route_policy_group_blocked_delete, groupName, ruleName))
                    .setPositiveButton(R.string.route_policy_group_review_rule) { _, _ ->
                        startActivity(Intent(requireContext(), RouteSettingsActivity::class.java).apply {
                            putExtra(RouteSettingsActivity.EXTRA_ROUTE_ID, ruleId)
                        })
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
            }
        }
    }

    lateinit var activity: MainActivity
    lateinit var groupListView: RecyclerView
    lateinit var layoutManager: LinearLayoutManager
    lateinit var groupAdapter: GroupAdapter
    lateinit var undoManager: UndoSnackbarManager<ProxyGroup>

    // preview.18 UI 改造：订阅批量选择
    val selectedGroupIds = mutableSetOf<Long>()
    // remove(D10c)：勾选框常驻，长按多选已删除；selectionMode 恒为 true
    val selectionMode = true

    fun clearSelection() {
        selectedGroupIds.clear()
        // phase2: rebind visible rows only (stable ids), no full-list invalidation
        groupAdapter.notifyItemRangeChanged(0, groupAdapter.itemCount)
        updateSelectionUI()
    }

    private fun updateSelectionUI() {
        if (!isToolbarInitialized) return
        toolbar.setTitle(R.string.minimal_subscriptions_title)
        view?.findViewById<android.widget.TextView>(R.id.subscriptions_update_selected)?.apply {
            text = getString(R.string.minimal_update_selected, selectedGroupIds.size)
            isEnabled = selectedGroupIds.isNotEmpty()
        }
    }

    // B2/O5: entering the subscription group page catches up due subscriptions.
    override fun onResume() {
        super.onResume()
        SubscriptionUpdater.checkPendingUpdates(onlyIfConnected = false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        activity = requireActivity() as MainActivity

        toolbar.setTitle(R.string.minimal_subscriptions_title)
        toolbar.inflateMenu(R.menu.add_group_menu)
        toolbar.setOnMenuItemClickListener(this)
        view.findViewById<View>(R.id.subscriptions_update_all).setOnClickListener { updateAllSubscriptions() }
        view.findViewById<View>(R.id.subscriptions_update_selected).setOnClickListener { updateSelectedSubscriptions() }
        updateSelectionUI()

        groupListView = view.findViewById(R.id.group_list)
        updateBottomPadding()
        layoutManager = FixedLinearLayoutManager(groupListView)
        groupListView.layoutManager = layoutManager
        groupAdapter = GroupAdapter()
        GroupManager.addListener(groupAdapter)
        groupListView.adapter = groupAdapter
        // @author 雾晚：行内容刷新不做交叉淡入，避免流量/状态更新时整行闪烁
        (groupListView.itemAnimator as? SimpleItemAnimator)?.supportsChangeAnimations = false
        groupAdapter.registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
            override fun onChanged() = refreshOverview()
            override fun onItemRangeInserted(positionStart: Int, itemCount: Int) = refreshOverview()
            override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) = refreshOverview()
        })

        undoManager = UndoSnackbarManager(activity, groupAdapter)

        ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN, ItemTouchHelper.START
        ) {
            override fun getSwipeDirs(
                recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder
            ): Int {
                val proxyGroup = (viewHolder as GroupHolder).proxyGroup
                if (proxyGroup.id in GroupUpdater.updating) {
                    return 0
                }
                return super.getSwipeDirs(recyclerView, viewHolder)
            }

            override fun getDragDirs(
                recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder
            ): Int {
                val proxyGroup = (viewHolder as GroupHolder).proxyGroup
                if (proxyGroup.ungrouped || proxyGroup.id in GroupUpdater.updating) {
                    return 0
                }
                return super.getDragDirs(recyclerView, viewHolder)
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
                val index = viewHolder.bindingAdapterPosition
                groupAdapter.remove(index)
                undoManager.remove(index to (viewHolder as GroupHolder).proxyGroup)
            }

            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder,
            ): Boolean {
                groupAdapter.move(viewHolder.bindingAdapterPosition, target.bindingAdapterPosition)
                return true
            }

            override fun clearView(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
            ) {
                super.clearView(recyclerView, viewHolder)
                groupAdapter.commitMove()
            }
        }).attachToRecyclerView(groupListView)

    }

    fun updateBottomPadding() {
        if (!::groupListView.isInitialized) return
        groupListView.clipToPadding = false
        groupListView.updatePadding(bottom = dp2px(8))
    }

    override fun onMenuItemClick(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_policy_groups -> {
                startActivity(Intent(context, PolicyGroupsActivity::class.java))
            }
            R.id.action_new_group -> {
                startActivity(Intent(context, GroupSettingsActivity::class.java))
            }
            R.id.action_subscription_update_chain -> {
                showSubscriptionUpdateChainDialog()
            }

        }
        return true
    }

    /**
     * 批 B-2：「更新选项…」。订阅勾选列表（默认全选）+ 链式开关（默认只勾「更新订阅」）；
     * 校验不通过时对话框不关闭、在框内提示；取消不发任何请求。已有任务在进行时直接提示。
     */
    internal fun showSubscriptionUpdateChainDialog(): androidx.appcompat.app.AlertDialog? {
        if (updateChain.busy) {
            safeSnackbar(R.string.subscription_update_chain_busy)
            return null
        }
        val binding = DialogSubscriptionUpdateChainBinding.inflate(layoutInflater)
        val subscriptions = groupAdapter.groupList.filter { it.type == GroupType.SUBSCRIPTION }
        val boxes = subscriptions.map { group ->
            com.google.android.material.checkbox.MaterialCheckBox(requireContext()).apply {
                text = getString(R.string.subscription_update_chain_sub_desc, group.displayName(),
                    (groupAdapter.groupCounts[group.id] ?: 0L).toInt())
                isChecked = true
                minHeight = resources.getDimensionPixelSize(R.dimen.ui_touch_target)
                tag = group.id
                binding.chainSubList.addView(this)
            }
        }
        binding.chainSubEmpty.isVisible = subscriptions.isEmpty()
        // 隐藏与删除失效节点互斥：勾选其一时自动取消另一项。
        binding.chainOptHide.setOnCheckedChangeListener { _, checked -> if (checked) binding.chainOptDelete.isChecked = false }
        binding.chainOptDelete.setOnCheckedChangeListener { _, checked -> if (checked) binding.chainOptHide.isChecked = false }
        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.subscription_update_chain_title)
            .setView(binding.root)
            .setPositiveButton(R.string.subscription_update_chain_start, null)
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        // 按钮在 show() 之后即存在；同步接管「开始」，不依赖异步投递的 OnShowListener
        //（否则显示后立刻点按会走默认的关闭，校验与启动都被跳过）。
        dialog.show()
        run {
            val start = dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE)
            start.isEnabled = subscriptions.isNotEmpty()
            start.setOnClickListener {
                val options = SubscriptionUpdateChain.Options(
                    groupIds = boxes.filter { it.isChecked }.map { it.tag as Long }.toSet(),
                    update = binding.chainOptUpdate.isChecked,
                    autoTest = binding.chainOptTest.isChecked,
                    hideUnavailable = binding.chainOptHide.isChecked,
                    deleteUnavailable = binding.chainOptDelete.isChecked,
                    sortByDelay = binding.chainOptSort.isChecked,
                )
                val invalid = SubscriptionUpdateChain.validate(options)
                if (invalid != null) {
                    binding.chainError.setText(when (invalid) {
                        SubscriptionUpdateChain.Invalid.EMPTY_SELECTION -> R.string.subscription_update_chain_invalid_empty
                        SubscriptionUpdateChain.Invalid.NEED_UPDATE -> R.string.subscription_update_chain_invalid_need_update
                        SubscriptionUpdateChain.Invalid.HIDE_DELETE_EXCLUSIVE -> R.string.subscription_update_chain_invalid_hide_delete
                    })
                    binding.chainError.isVisible = true
                    return@setOnClickListener
                }
                dialog.dismiss()
                if (!updateChain.start(options, nodeTests)) safeSnackbar(R.string.subscription_update_chain_busy)
            }
        }
        return dialog
    }

    // remove(D10c)：顶栏隐藏菜单项删除，按钮直接调用
    private fun updateAllSubscriptions() {
        MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.confirm)
            .setMessage(R.string.update_all_subscription)
            .setPositiveButton(R.string.yes) { _, _ ->
                runOnDefaultDispatcher {
                    val subGroups = SagerDatabase.groupDao.allGroups().filter { it.type == GroupType.SUBSCRIPTION }
                    if (subGroups.isEmpty()) return@runOnDefaultDispatcher
                    supervisorScope {
                        val tasks = subGroups.map { group ->
                            async {
                                updateGroup(group)
                            }
                        }
                        val results = tasks.awaitAll()
                        val successCount = results.count { it }
                        val failCount = results.count { !it }
                        onMainDispatcher {
                            val msg = if (failCount == 0) {
                                getString(R.string.subscriptions_update_all_done, successCount)
                            } else {
                                getString(R.string.subscriptions_update_partial, successCount, failCount)
                            }
                            safeSnackbar(msg)
                        }
                    }
                }
            }
            .setNegativeButton(R.string.no, null)
            .show()
    }

    private fun updateSelectedSubscriptions() {
        if (selectedGroupIds.isEmpty()) {
            safeSnackbar(getString(R.string.subscriptions_select_first))
        } else {
            val selectedIds = selectedGroupIds.toSet()
            runOnDefaultDispatcher {
            val groups = SagerDatabase.groupDao.allGroups()
                .filter { it.id in selectedIds && it.type == GroupType.SUBSCRIPTION }
            if (groups.isEmpty()) {
                onMainDispatcher { safeSnackbar(getString(R.string.subscriptions_none_selected_updatable)) }
            } else {
                    supervisorScope {
                        val tasks = groups.map { group ->
                            async {
                                updateGroup(group)
                            }
                        }
                        val results = tasks.awaitAll()
                        val successCount = results.count { it }
                        val failCount = results.count { !it }
                        onMainDispatcher {
                            val msg = if (failCount == 0) {
                                getString(R.string.subscriptions_update_selected_done, successCount)
                            } else {
                                getString(R.string.subscriptions_update_partial, successCount, failCount)
                            }
                            safeSnackbar(msg)
                            clearSelection()
                        }
                    }
                }
            }
        }
        }

    private fun refreshOverview() {
        if (!::groupAdapter.isInitialized || view == null) return
        val groups = groupAdapter.groupList
        selectedGroupIds.retainAll(groups.map { it.id }.toSet())
        view?.findViewById<android.widget.TextView>(R.id.subscriptions_summary)?.text = getString(R.string.minimal_overview,
            groups.count { it.type == GroupType.SUBSCRIPTION }, groupAdapter.groupCounts.values.sum().toInt())
        val empty = groups.isEmpty() || groups.all { it.ungrouped && groupAdapter.groupCounts[it.id] == 0L }
        view?.findViewById<View>(R.id.subscriptions_empty)?.isVisible = empty
        groupListView.isVisible = !empty
        updateSelectionUI()
    }

    private fun updatedAgo(timestamp: Long): String {
        if (timestamp <= 0) return getString(R.string.minimal_never_updated)
        val minutes = ((System.currentTimeMillis() / 1000 - timestamp).coerceAtLeast(0)) / 60
        return when {
            minutes < 1 -> getString(R.string.minimal_just_updated)
            minutes < 60 -> getString(R.string.minimal_minutes_ago, minutes)
            minutes < 1440 -> getString(R.string.minimal_hours_ago, minutes / 60)
            else -> getString(R.string.minimal_days_ago, minutes / 1440)
        }
    }

    private lateinit var selectedGroup: ProxyGroup

    private val exportProfiles =
        registerForActivityResult(ActivityResultContracts.CreateDocument()) { data ->
            if (data != null) {
                runOnDefaultDispatcher {
                    val profiles = SagerDatabase.proxyDao.getByGroup(selectedGroup.id)
                    val links = profiles.joinToString("\n") { it.toStdLink(compact = true) }
                    try {
                        val resolver = (context ?: MessageStore.getCurrentActivity() ?: SagerNet.application).contentResolver
                        resolver.openOutputStream(data)!!.bufferedWriter().use {
                            it.write(links)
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

    inner class GroupAdapter : RecyclerView.Adapter<GroupHolder>(),
        GroupManager.Listener,
        UndoSnackbarManager.Interface<ProxyGroup> {

        val groupList = ArrayList<ProxyGroup>()
        // @author 雾晚: group sizes fetched once per reload; bind() must not hit DB per row.
        var groupCounts: Map<Long, Long> = emptyMap()
        // UI 重设计批次 4：每组最近一次更新结果（已持久化的分类码与计数），随 reload 一次读出。
        var lastResults: Map<Long, io.nekohasekai.sagernet.core.contracts.SubscriptionUpdateRecord> = emptyMap()

        private fun readLastResults(groups: List<ProxyGroup>) = groups
            .filter { it.type == GroupType.SUBSCRIPTION }
            .mapNotNull { group ->
                runCatching { io.nekohasekai.sagernet.group.SubscriptionUpdateHistory.readNow(group.id) }
                    .getOrNull()?.let { group.id to it }
            }.toMap()

        suspend fun reload() {
            val (groups, counts, results) = withContext(Dispatchers.IO) {
            val groups = SagerDatabase.groupDao.allGroups().toMutableList()
            groups.find { it.ungrouped }?.let { ungroupedGroup ->
                if (groups.size > 1 && SagerDatabase.proxyDao.countByGroup(ungroupedGroup.id) == 0L) {
                    groups.remove(ungroupedGroup)
                }
            }
            val counts = SagerDatabase.proxyDao.countByGroups(groups.map { it.id })
                .associate { it.groupId to it.count }
            val results = readLastResults(groups)
            Triple(groups, counts, results)
            }
            // @author 雾晚：列表只在主线程替换（原先在 IO 线程改 groupList 存在竞态），
            // 并用 DiffUtil 派发增删/移动，订阅增减时有平滑动画。
            groupListView.post {
                val oldIds = groupList.map { it.id }
                val newIds = groups.map { it.id }
                groupCounts = counts
                lastResults = results
                groupList.clear()
                groupList.addAll(groups)
                if (oldIds.isEmpty()) {
                    notifyDataSetChanged()
                } else {
                    DiffUtil.calculateDiff(object : DiffUtil.Callback() {
                        override fun getOldListSize() = oldIds.size
                        override fun getNewListSize() = newIds.size
                        override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int) =
                            oldIds[oldItemPosition] == newIds[newItemPosition]
                        override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int) = false
                    }, true).dispatchUpdatesTo(this)
                }
                refreshOverview()
            }
        }

        init {
            setHasStableIds(true)

            runOnDefaultDispatcher {
                reload()
            }
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): GroupHolder {
            return GroupHolder(LayoutGroupItemBinding.inflate(layoutInflater, parent, false))
        }

        override fun onBindViewHolder(holder: GroupHolder, position: Int) {
            val group = groupList[position]
            holder.bind(group, groupCounts[group.id] ?: 0L, groupRowLabel(group))
        }

        // Batch 4b: group row labels with duplicate names disambiguated by
        // source, then by stable group ID (display layer only).
        private var groupLabelCacheKey: Int = Int.MIN_VALUE
        private var groupLabelCache: Map<Long, String> = emptyMap()

        private fun groupRowLabel(group: ProxyGroup): String {
            val key = groupList.fold(17) { acc, item ->
                acc * 31 + item.id.hashCode() * 3 + item.displayName().hashCode() * 5 + item.type
            }
            if (key != groupLabelCacheKey) {
                groupLabelCache = ResourceDisplayLabels.labels(
                    groupList.map {
                        ResourceDisplayLabels.Item(
                            it.id, it.displayName(),
                            getString(
                                if (it.type == GroupType.SUBSCRIPTION) {
                                    R.string.resource_source_subscription
                                } else {
                                    R.string.resource_source_local
                                }
                            ),
                        )
                    }
                )
                groupLabelCacheKey = key
            }
            return groupLabelCache[group.id] ?: group.displayName()
        }

        override fun getItemCount(): Int {
            return groupList.size
        }

        override fun getItemId(position: Int): Long {
            return groupList[position].id
        }

        private val updated = HashSet<ProxyGroup>()

        fun move(from: Int, to: Int) {
            val first = groupList[from]
            var previousOrder = first.userOrder
            val (step, range) = if (from < to) Pair(1, from until to) else Pair(
                -1, to + 1 downTo from
            )
            for (i in range) {
                val next = groupList[i + step]
                val order = next.userOrder
                next.userOrder = previousOrder
                previousOrder = order
                groupList[i] = next
                updated.add(next)
            }
            first.userOrder = previousOrder
            groupList[to] = first
            updated.add(first)
            notifyItemMoved(from, to)
        }

        fun commitMove() = runOnDefaultDispatcher {
            updated.forEach { SagerDatabase.groupDao.updateGroup(it) }
            updated.clear()
        }

        fun remove(index: Int) {
            groupList.removeAt(index)
            notifyItemRemoved(index)
        }

        override fun undo(actions: List<Pair<Int, ProxyGroup>>) {
            for ((index, item) in actions) {
                groupList.add(index, item)
                notifyItemInserted(index)
            }
        }

        override fun commit(actions: List<Pair<Int, ProxyGroup>>) {
            val groups = actions.map { it.second }
            runOnDefaultDispatcher {
                try {
                    GroupManager.deleteGroup(groups)
                } catch (blocked: GroupManager.GroupReferencedByRoutesException) {
                    // N6：阻断时恢复被乐观移除的行，并定位到该组。
                    reload()
                    showGroupDeleteBlocked(blocked.groupId, blocked.ruleId, blocked.ruleName)
                    return@runOnDefaultDispatcher
                }
                reload()
            }
        }

        override suspend fun groupAdd(group: ProxyGroup) {
            groupList.add(group)
            delay(300L)

            onMainDispatcher {
                undoManager.flush()
                notifyItemInserted(groupList.size - 1)

                if (group.type == GroupType.SUBSCRIPTION) {
                    GroupUpdater.startUpdate(group, true)
                }
            }
        }

        override suspend fun groupRemoved(groupId: Long) {
            val index = groupList.indexOfFirst { it.id == groupId }
            if (index == -1) return
            val groupCount = withContext(Dispatchers.IO) { SagerDatabase.groupDao.allGroups().size }
            onMainDispatcher {
                undoManager.flush()
                if (groupCount <= 2) {
                    runOnDefaultDispatcher {
                        reload()
                    }
                } else {
                    groupList.removeAt(index)
                    notifyItemRemoved(index)
                }
            }
        }

        override suspend fun groupUpdated(group: ProxyGroup) {
            val index = groupList.indexOfFirst { it.id == group.id }
            if (index == -1) {
                reload()
                return
            }
            groupList[index] = group
            val ids = groupList.map { it.id }
            groupCounts = withContext(Dispatchers.IO) { SagerDatabase.proxyDao.countByGroups(ids).associate { it.groupId to it.count } }
            val result = withContext(Dispatchers.IO) { readLastResults(listOf(group)) }
            lastResults = lastResults - group.id + result
            onMainDispatcher {
                undoManager.flush()

                notifyItemChanged(index)
            }
        }

        override suspend fun groupUpdated(groupId: Long) {
            val index = groupList.indexOfFirst { it.id == groupId }
            if (index == -1) {
                reload()
                return
            }
            onMainDispatcher {
                notifyItemChanged(index)
                refreshOverview()
            }
        }

    }

    override fun onDestroy() {
        if (::groupAdapter.isInitialized) {
            GroupManager.removeListener(groupAdapter)
        }

        super.onDestroy()

        if (!::undoManager.isInitialized) return
        undoManager.flush()
    }

    inner class GroupHolder(binding: LayoutGroupItemBinding) :
        RecyclerView.ViewHolder(binding.root),
        PopupMenu.OnMenuItemClickListener {

        lateinit var proxyGroup: ProxyGroup
        val groupName = binding.groupName
        val groupStatus = binding.groupStatus
        val groupTraffic = binding.groupTraffic
        val groupUser = binding.groupUser
        val groupResult = binding.groupResult
        val optionsButton = binding.options
        val updateButton = binding.groupUpdate
        val subscriptionUpdateProgress = binding.subscriptionUpdateProgress
        val checkBox = binding.groupCheckbox

        override fun onMenuItemClick(item: MenuItem): Boolean {

            fun export(link: String) {
                val success = SagerNet.trySetPrimaryClip(link)
                safeSnackbar(if (success) R.string.action_export_msg else R.string.action_export_err)
            }

            when (item.itemId) {
                R.id.action_universal_qr -> {
                    QRCodeDialog(
                        proxyGroup.toUniversalLink(), proxyGroup.displayName()
                    ).showAllowingStateLoss(parentFragmentManager)
                }

                R.id.action_universal_clipboard -> {
                    export(proxyGroup.toUniversalLink())
                }

                R.id.action_export_clipboard -> {
                    runOnDefaultDispatcher {
                        val profiles = SagerDatabase.proxyDao.getByGroup(selectedGroup.id)
                        val links = profiles.joinToString("\n") { it.toStdLink(compact = true) }
                        onMainDispatcher {
                            SagerNet.trySetPrimaryClip(links)
                            safeSnackbar(R.string.copy_toast_msg)
                        }
                    }
                }

                R.id.action_export_file -> {
                    startFilesForResult(exportProfiles, "profiles_${proxyGroup.displayName()}.txt")
                }

                R.id.action_toggle_group_disabled -> {
                    val currentDisabled = DataStore.isGroupDisabled(proxyGroup.id)
                    val newDisabled = !currentDisabled
                    DataStore.setGroupDisabled(proxyGroup.id, newDisabled)
                    groupAdapter.notifyItemChanged(bindingAdapterPosition)
                    val msg = if (newDisabled) R.string.subscription_disabled else R.string.subscription_enabled
                    safeSnackbar(msg)
                    runOnDefaultDispatcher {
                        if (newDisabled && DataStore.selectedProxy > 0L) {
                            val currentProxy = SagerDatabase.proxyDao.getById(DataStore.selectedProxy)
                            if (currentProxy != null && currentProxy.groupId == proxyGroup.id) {
                                val fallback = SagerDatabase.proxyDao.getAll().firstOrNull { !DataStore.isGroupDisabled(it.groupId) }
                                DataStore.selectedProxy = fallback?.id ?: 0L
                            }
                        }
                        GroupManager.postReload(proxyGroup.id)
                    }
                }

                R.id.action_clear -> {
                    val count = (groupAdapter.groupCounts[proxyGroup.id] ?: 0L).toInt()
                    var consequence = getString(R.string.danger_clear_group_message, count)
                    if (proxyGroup.type == GroupType.SUBSCRIPTION) {
                        consequence += "\n" + getString(R.string.danger_clear_group_subscription_hint)
                    }
                    DangerConfirm.show(
                        requireContext(),
                        getString(R.string.danger_clear_group_title, proxyGroup.displayName()),
                        consequence,
                        R.string.danger_action_clear,
                    ) {
                        runOnDefaultDispatcher {
                            GroupManager.clearGroup(proxyGroup.id)
                            groupAdapter.reload()
                        }
                    }
                }

                R.id.action_delete_group -> {
                    DangerConfirm.show(
                        requireContext(),
                        getString(R.string.danger_delete_group_title, proxyGroup.displayName()),
                        getString(R.string.danger_delete_group_message, (groupAdapter.groupCounts[proxyGroup.id] ?: 0L).toInt()),
                        R.string.delete,
                    ) {
                            val groupId = proxyGroup.id
                            undoManager.flush()
                            runOnDefaultDispatcher {
                                // N6：先快照选中状态再删组（被引用时阻断抛错），成功后才迁移
                                // 选中节点/分组；阻断时不改任何选中状态。
                                val currentProxy = if (DataStore.selectedProxy > 0L)
                                    SagerDatabase.proxyDao.getById(DataStore.selectedProxy) else null
                                val selectedGroupWasDeleted = DataStore.selectedGroup == groupId
                                try {
                                    GroupManager.deleteGroup(groupId)
                                } catch (blocked: GroupManager.GroupReferencedByRoutesException) {
                                    showGroupDeleteBlocked(blocked.groupId, blocked.ruleId, blocked.ruleName)
                                    return@runOnDefaultDispatcher
                                }
                                if (currentProxy != null && currentProxy.groupId == groupId) {
                                    val fallback = SagerDatabase.proxyDao.getAll().firstOrNull {
                                        it.groupId != groupId && !DataStore.isGroupDisabled(it.groupId)
                                    }
                                    DataStore.selectedProxy = fallback?.id ?: 0L
                                }
                                if (selectedGroupWasDeleted) {
                                    val remaining = SagerDatabase.groupDao.allGroups().filter { it.id != groupId }
                                    DataStore.selectedGroup = remaining.firstOrNull()?.id ?: DataStore.currentGroupId()
                                }
                                onMainDispatcher {
                                    safeSnackbar(getString(R.string.group_deleted, proxyGroup.displayName()))
                                }
                            }
                    }
                }
            }

            return true
        }


        fun bind(group: ProxyGroup, size: Long, displayLabel: String = group.displayName()) {
            proxyGroup = group

            itemView.setOnClickListener {
                if (!group.ungrouped) startActivity(Intent(requireContext(), GroupSettingsActivity::class.java).putExtra(GroupSettingsActivity.EXTRA_GROUP_ID, group.id))
            }
            (itemView as com.google.android.material.card.MaterialCardView).setCardBackgroundColor(requireContext().getColor(if (group.id in selectedGroupIds) R.color.minimal_selected else R.color.minimal_card))

            // preview.18 UI 改造：批量选择勾选框
            val fragment = this@GroupFragment
            checkBox.visibility = if (fragment.selectionMode && group.type == GroupType.SUBSCRIPTION) View.VISIBLE else View.INVISIBLE
            checkBox.contentDescription = getString(R.string.minimal_select_subscription, group.displayName())
            checkBox.setOnCheckedChangeListener(null)
            checkBox.isChecked = fragment.selectedGroupIds.contains(group.id)
            checkBox.setOnCheckedChangeListener { _, isChecked ->
                if (isChecked) {
                    fragment.selectedGroupIds.add(group.id)
                } else {
                    fragment.selectedGroupIds.remove(group.id)
                }
                fragment.updateSelectionUI()
                (itemView as com.google.android.material.card.MaterialCardView).setCardBackgroundColor(requireContext().getColor(if (isChecked) R.color.minimal_selected else R.color.minimal_card))
            }

            val isDisabled = DataStore.isGroupDisabled(proxyGroup.id)
            updateButton.isInvisible = proxyGroup.type != GroupType.SUBSCRIPTION
            groupName.text = if (isDisabled) "$displayLabel ${getString(R.string.group_disabled_status)}" else displayLabel
            itemView.alpha = if (isDisabled) 0.6f else 1.0f

            updateButton.setOnClickListener {
                GroupUpdater.startUpdate(proxyGroup, true)
            }

            optionsButton.setOnClickListener {
                selectedGroup = proxyGroup

                val popup = PopupMenu(requireContext(), it)
                popup.menuInflater.inflate(R.menu.group_action_menu, popup.menu)

                val disabled = DataStore.isGroupDisabled(proxyGroup.id)
                popup.menu.findItem(R.id.action_toggle_group_disabled)?.title =
                    getString(if (disabled) R.string.group_enable else R.string.group_disable)

                if (proxyGroup.type != GroupType.SUBSCRIPTION) {
                    popup.menu.removeItem(R.id.action_share_subscription)
                }
                popup.setOnMenuItemClickListener(this)
                popup.show()
            }

            if (proxyGroup.id in GroupUpdater.updating) {
                (groupName.parent as LinearLayout).apply {
                    setPadding(paddingLeft, dp2px(11), paddingRight, paddingBottom)
                }

                subscriptionUpdateProgress.isVisible = true

                if (!GroupUpdater.progress.containsKey(proxyGroup.id)) {
                    subscriptionUpdateProgress.isIndeterminate = true
                } else {
                    subscriptionUpdateProgress.isIndeterminate = false
                    GroupUpdater.progress[proxyGroup.id]?.let {
                        subscriptionUpdateProgress.max = it.max
                        subscriptionUpdateProgress.progress = it.progress
                    }
                }

                updateButton.isInvisible = true
                } else {
                (groupName.parent as LinearLayout).apply {
                    setPadding(paddingLeft, dp2px(15), paddingRight, paddingBottom)
                }

                subscriptionUpdateProgress.isVisible = false
                updateButton.isInvisible = proxyGroup.type != GroupType.SUBSCRIPTION
                }

            val subscription = proxyGroup.subscription
            if (subscription != null && subscription.bytesUsed > 0L) { // SIP008 & Open Online Config
                groupTraffic.isVisible = true
                groupTraffic.text = if (subscription.bytesRemaining > 0L) {
                    app.getString(
                        R.string.subscription_traffic, Formatter.formatFileSize(
                            app, subscription.bytesUsed
                        ), Formatter.formatFileSize(
                            app, subscription.bytesRemaining
                        )
                    )
                } else {
                    app.getString(
                        R.string.subscription_used, Formatter.formatFileSize(
                            app, subscription.bytesUsed
                        )
                    )
                }
                groupStatus.setPadding(0)
            } else if (subscription != null && !subscription.subscriptionUserinfo.isNullOrBlank()) { // Raw
                var text = ""

                fun get(regex: String): String? {
                    return Regex(regex, RegexOption.IGNORE_CASE).findAll(subscription.subscriptionUserinfo).mapNotNull {
                        if (it.groupValues.size > 1) it.groupValues[1] else null
                    }.firstOrNull()
                }

                try {
                    var used: Long = 0
                    get("upload=([0-9]+)")?.apply {
                        used += toLong()
                    }
                    get("download=([0-9]+)")?.apply {
                        used += toLong()
                    }
                    val total = get("total=([0-9]+)")?.toLong() ?: 0
                    val remain = total - used
                    if (used > 0 || total > 0) {
                        text += if (remain > 0) {
                            getString(
                                R.string.subscription_traffic,
                                used.toBytesString(),
                                remain.toBytesString()
                            )
                        } else {
                            getString(R.string.subscription_used, used.toBytesString())
                        }
                    }
                    get("expire=([0-9]+)")?.apply {
                        text += "\n"
                        text += getString(
                            R.string.subscription_expire,
                            Util.timeStamp2Text(this.toLong() * 1000)
                        )
                    }
                } catch (_: NumberFormatException) {
                    // ignore
                }

                if (text.isNotEmpty()) {
                    groupTraffic.isVisible = true
                    groupTraffic.text = text
                    groupStatus.setPadding(0)
                }
            } else {
                groupTraffic.isVisible = false
                groupStatus.setPadding(0, 0, 0, dp2px(4))
            }

            groupUser.text = subscription?.username ?: ""
            groupUser.isVisible = !groupUser.text.isNullOrBlank()

            // @author 雾晚: use the pre-fetched batch counts; never query per row.
            @Suppress("DEPRECATION") when (group.type) {
                GroupType.BASIC -> {
                    if (size == 0L) {
                        groupStatus.setText(R.string.group_status_empty)
                    } else {
                        groupStatus.text = getString(R.string.group_status_proxies, size)
                    }
                }

                GroupType.SUBSCRIPTION -> {
                    groupStatus.text = if (size == 0L) {
                        getString(R.string.group_status_empty_subscription)
                    } else {
                        getString(R.string.minimal_group_summary, size, updatedAgo(group.subscription!!.lastUpdated?.toLong() ?: 0L))
                    }
                }
            }
            bindResult(group, size)
        }

        /** UI 重设计批次 4：更新中／上次失败（已保留现有节点）／部分失败；成功不加行。 */
        private fun bindResult(group: ProxyGroup, size: Long) {
            val result = if (group.type != GroupType.SUBSCRIPTION) SubscriptionRowResult.None else
                SubscriptionRowStatus.resolve(groupAdapter.lastResults[group.id], group.id in GroupUpdater.updating, size)
            fun reason(code: String?) = io.nekohasekai.sagernet.group.SubscriptionUpdateHistory.reasonText(
                requireContext(), code ?: io.nekohasekai.sagernet.group.SubscriptionFailureReason.UNKNOWN)
            val (text, color) = when (result) {
                SubscriptionRowResult.None -> null to 0
                SubscriptionRowResult.Updating -> getString(R.string.subscription_row_updating) to R.color.wb_status_busy
                is SubscriptionRowResult.Failed -> (if (result.keptNodes > 0)
                    getString(R.string.subscription_row_failed_kept, reason(result.reasonCode), result.keptNodes)
                else getString(R.string.subscription_row_failed, reason(result.reasonCode))) to R.color.wb_status_error
                is SubscriptionRowResult.Partial -> getString(
                    R.string.subscription_row_partial, result.failed, reason(result.reasonCode)) to R.color.wb_status_busy
            }
            groupResult.isVisible = text != null
            groupResult.text = text
            if (color != 0) groupResult.setTextColor(requireContext().getColor(color))
        }
    }
}
