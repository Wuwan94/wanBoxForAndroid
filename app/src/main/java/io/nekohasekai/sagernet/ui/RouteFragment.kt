// @author 雾晚
package io.nekohasekai.sagernet.ui

import android.content.Intent
import android.os.Bundle
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.widget.Toolbar
import androidx.core.content.ContextCompat
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.ProfileManager
import io.nekohasekai.sagernet.database.RuleEntity
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.databinding.LayoutEmptyRouteBinding
import io.nekohasekai.sagernet.databinding.LayoutRouteItemBinding
import io.nekohasekai.sagernet.ktx.*
import io.nekohasekai.sagernet.widget.UndoSnackbarManager

/** B1/O2: 路由拖拽排序的纯函数实现（OwnBox 8.7 提取）。from/to 为 1 起始的界面位置；
 * 越界或原地移动返回空列表，不动原列表。旧实现 from>to 分支的 range
 *（`to downTo from - 1`）会错位一个元素并可能越界。 */
internal fun reorderRuleItems(ruleList: MutableList<RuleEntity>, from: Int, to: Int): List<RuleEntity> {
    if (from == to || from <= 0 || to <= 0) return emptyList()
    val fromIdx = from - 1
    val toIdx = to - 1
    if (fromIdx !in ruleList.indices || toIdx !in ruleList.indices) return emptyList()

    val first = ruleList[fromIdx]
    var previousOrder = first.userOrder
    val (step, range) = if (from < to) Pair(1, fromIdx until toIdx) else Pair(-1, fromIdx downTo to)
    val changed = ArrayList<RuleEntity>(kotlin.math.abs(to - from) + 1)
    for (i in range) {
        val next = ruleList[i + step]
        val order = next.userOrder
        next.userOrder = previousOrder
        previousOrder = order
        ruleList[i] = next
        changed.add(next)
    }
    first.userOrder = previousOrder
    ruleList[toIdx] = first
    changed.add(first)
    return changed
}

class RouteFragment : ToolbarFragment(R.layout.layout_route), Toolbar.OnMenuItemClickListener {

    companion object {
        /** UI 重设计批次 5：只刷新优先级序号的局部绑定。 */
        private val PRIORITY_PAYLOAD = Any()
        val CN_APPS = setOf(
            "com.tencent.mm",
            "com.tencent.mobileqq",
            "com.eg.android.AlipayGphone",
            "com.taobao.taobao",
            "com.jingdong.app.mall",
            "tv.danmaku.bili",
            "com.ss.android.ugc.aweme",
            "com.netease.cloudmusic",
            "com.autonavi.minimap",
            "com.baidu.BaiduMap",
            "com.xunmeng.pinduoduo",
            "com.sankuai.meituan",
            "com.zhihu.android",
            "com.sina.weibo",
            "com.coolapk.market",
        )

        val FOREIGN_APPS = setOf(
            "org.telegram.messenger",
            "org.thunderdog.challegram",
            "com.google.android.youtube",
            "com.twitter.android",
            "com.android.chrome",
            "com.google.android.gms",
            "com.android.vending",
            "com.discord",
            "com.whatsapp",
            "com.instagram.android",
            "com.zhiliaoapp.musically",
            "com.openai.chatgpt",
            "com.netflix.mediaclient",
            "com.spotify.music",
        )
    }

    lateinit var activity: MainActivity
    lateinit var ruleListView: RecyclerView
    lateinit var ruleAdapter: RuleAdapter
    lateinit var undoManager: UndoSnackbarManager<RuleEntity>

    // P2-13: rule writes and the service restart must finish after the page closes (app scope);
    // list reloads are bound to this fragment (lifecycleScope).
    fun autoReloadServiceIfStarted() {
        SagerNet.application.applicationScope.launch(Dispatchers.Default) {
            try {
                // @author 雾晚: a selector-only reload does not apply changed routing rules.
                SagerNet.restartService()
            } catch (e: Exception) {
                Logs.w(e)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::ruleAdapter.isInitialized) lifecycleScope.launch(Dispatchers.Default) { ruleAdapter.reload() }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        activity = requireActivity() as MainActivity

        toolbar.setTitle(R.string.menu_route)
        toolbar.inflateMenu(R.menu.add_route_menu)
        toolbar.setOnMenuItemClickListener(this)
        (toolbar.menu.findItem(R.id.action_search_rules)?.actionView as? androidx.appcompat.widget.SearchView)?.apply {
            queryHint = getString(R.string.route_search_hint)
            setOnQueryTextListener(object : androidx.appcompat.widget.SearchView.OnQueryTextListener {
                override fun onQueryTextSubmit(query: String?) = true.also { clearFocus() }
                override fun onQueryTextChange(newText: String?): Boolean {
                    if (::ruleAdapter.isInitialized) ruleAdapter.setQuery(newText.orEmpty())
                    return true
                }
            })
        }

        ruleListView = view.findViewById(R.id.route_list)
        updateBottomPadding()
        ruleListView.layoutManager = FixedLinearLayoutManager(ruleListView)
        ruleAdapter = RuleAdapter()
        ProfileManager.addListener(ruleAdapter)
        ruleListView.adapter = ruleAdapter
        undoManager = UndoSnackbarManager(activity, ruleAdapter)

        ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP or ItemTouchHelper.DOWN, ItemTouchHelper.START) {

            override fun getSwipeDirs(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
            ) = if (viewHolder is RuleAdapter.DocumentHolder || !ruleAdapter.reorderAllowed) {
                0
            } else {
                super.getSwipeDirs(recyclerView, viewHolder)
            }

            override fun getDragDirs(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
            ) = if (viewHolder is RuleAdapter.DocumentHolder || !ruleAdapter.reorderAllowed) {
                0
            } else {
                super.getDragDirs(recyclerView, viewHolder)
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
                val index = viewHolder.bindingAdapterPosition
                ruleAdapter.remove(index)
                undoManager.remove(index to (viewHolder as RuleAdapter.RuleHolder).rule)
            }

            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder,
            ): Boolean {
                return if (target is RuleAdapter.DocumentHolder) {
                    false
                } else {
                    ruleAdapter.move(viewHolder.bindingAdapterPosition, target.bindingAdapterPosition)
                    true
                }
            }

            override fun clearView(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
            ) {
                super.clearView(recyclerView, viewHolder)
                ruleAdapter.commitMove()
                // 拖拽结束后再刷新优先级序号，拖动过程中不打断手势
                ruleAdapter.refreshPriorities()
            }
        }).attachToRecyclerView(ruleListView)
    }

    /** Optional preset; no startup/default migration rewrites user routing. @author 雾晚 */
    private fun showDomesticRoutingPreset() {
        if (DataStore.globalCustomConfig.isNotBlank()) {
            snackbar(R.string.preset_domestic_custom_config).show()
            return
        }
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.preset_domestic_split)
            .setMessage(R.string.preset_domestic_split_message)
            .setPositiveButton(R.string.apply) { _, _ ->
                val domainName = getString(R.string.preset_domestic_domains)
                val ipName = getString(R.string.preset_domestic_ips)
                // Application scope finishes the atomic save even if this page is closed.
                SagerNet.application.applicationScope.launch(Dispatchers.IO) {
                    try {
                        io.nekohasekai.sagernet.route.DomesticRoutingPreset.apply(
                            domainName, ipName)
                        DataStore.globalMode = false
                        DataStore.enableDnsRouting = true
                        SagerNet.reloadService()
                        withContext(Dispatchers.Main) {
                            if (isAdded && view != null) {
                                ruleAdapter.reload()
                                snackbar(R.string.preset_applied_toast).show()
                            }
                        }
                    } catch (error: CancellationException) { throw error }
                    catch (_: Exception) {
                        withContext(Dispatchers.Main) {
                            if (isAdded && view != null) snackbar(R.string.preset_domestic_failed).show()
                        }
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    fun updateBottomPadding() {
        if (!::ruleListView.isInitialized) return
        ruleListView.clipToPadding = false
        ruleListView.updatePadding(bottom = dp2px(if (DataStore.showBottomBar) 80 else 4))
    }

    override fun onDestroy() {
        if (::ruleAdapter.isInitialized) {
            ProfileManager.removeListener(ruleAdapter)
        }
        super.onDestroy()
    }

    override fun onMenuItemClick(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_new_route -> {
                startActivity(Intent(context, RouteSettingsActivity::class.java))
            }
            R.id.action_reset_route -> {
                // 批次 7：此前误用「确定要清空该分组吗」文案；改为说明对象（路由规则）与后果（删除全部并恢复默认）。
                DangerConfirm.show(
                    requireContext(),
                    getString(R.string.danger_reset_routes_title),
                    getString(R.string.danger_reset_routes_message, ruleAdapter.ruleList.size),
                    R.string.route_reset,
                ) {
                    SagerNet.application.applicationScope.launch(Dispatchers.Default) {
                        SagerDatabase.rulesDao.reset()
                        DataStore.rulesFirstCreate = false
                        ruleAdapter.reload()
                        autoReloadServiceIfStarted()
                    }
                }
            }
            R.id.action_manage_assets -> {
                startActivity(Intent(requireContext(), AssetsActivity::class.java))
            }
            R.id.action_preset_routes -> {
                val presets = arrayOf(
                    getString(R.string.preset_bypass_cn_apps),
                    getString(R.string.preset_proxy_foreign_apps),
                    getString(R.string.route_opt_block_ads),
                    getString(R.string.preset_domestic_split)
                )
                MaterialAlertDialogBuilder(activity)
                    .setTitle(R.string.route_preset_title)
                    .setItems(presets) { _, which ->
                        if (which == 3) {
                            showDomesticRoutingPreset()
                            return@setItems
                        }
                        SagerNet.application.applicationScope.launch(Dispatchers.Default) {
                            when (which) {
                                0 -> {
                                    val rule = RuleEntity(
                                        name = getString(R.string.preset_bypass_cn_apps),
                                        packages = CN_APPS,
                                        outbound = -1L,
                                        enabled = true
                                    )
                                    ProfileManager.createRule(rule)
                                }
                                1 -> {
                                    val rule = RuleEntity(
                                        name = getString(R.string.preset_proxy_foreign_apps),
                                        packages = FOREIGN_APPS,
                                        outbound = 0L,
                                        enabled = true
                                    )
                                    ProfileManager.createRule(rule)
                                }
                                2 -> {
                                    val rule = RuleEntity(
                                        name = getString(R.string.route_opt_block_ads),
                                        domains = "geosite-category-ads-all\ndomain:adservice.google.com\ndomain:admob.com\ndomain:doubleclick.net\ndomain:pangolin-sdk-toutiao.com",
                                        outbound = -2L,
                                        enabled = true
                                    )
                                    ProfileManager.createRule(rule)
                                }
                            }
                            autoReloadServiceIfStarted()
                            onMainDispatcher {
                                snackbar(R.string.preset_applied_toast).show()
                                ruleAdapter.reload()
                            }
                        }
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
            }
        }
        return true
    }

    inner class RuleAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>(), ProfileManager.RuleListener, UndoSnackbarManager.Interface<RuleEntity> {

        val ruleList = ArrayList<RuleEntity>()
        // UI 重设计批次 5：搜索只过滤显示；shown 是 ruleList 的下标，优先级 = 下标 + 1。
        private var query = ""
        private var shown: List<Int> = emptyList()
        val reorderAllowed: Boolean get() = RuleListView.reorderAllowed(query)

        private fun row(rule: RuleEntity) = RuleListView.Row(
            name = rule.displayName(),
            summary = rule.mkSummary(),
            outbound = when {
                rule.policyGroupId != null -> getString(R.string.route_policy_group)
                rule.outbound == 0L -> getString(R.string.route_proxy)
                rule.outbound == -1L -> getString(R.string.route_bypass)
                rule.outbound == -2L -> getString(R.string.route_block)
                else -> ""
            },
            enabled = rule.enabled,
        )

        private fun recomputeShown() {
            shown = if (RuleListView.normalize(query).isEmpty()) ruleList.indices.toList()
            else RuleListView.visibleIndices(query, ruleList.map(::row))
        }

        fun setQuery(text: String) {
            if (text == query) return
            query = text
            recomputeShown()
            notifyDataSetChanged()
        }

        private fun ruleAt(position: Int): RuleEntity =
            if (RuleListView.normalize(query).isEmpty()) ruleList[position - 1] else ruleList[shown[position - 1]]
        private var outboundErrors = emptyMap<Long, io.nekohasekai.sagernet.route.OutboundReferenceValidator.Issue>()
        private val reloadGeneration = java.util.concurrent.atomic.AtomicLong()
        suspend fun reload() {
            val generation = reloadGeneration.incrementAndGet()
            val rules = ProfileManager.getRules()
            // P2-12: reload() is also reached from main-thread callbacks.
            val errors = withContext(Dispatchers.IO) {
                io.nekohasekai.sagernet.route.OutboundReferenceValidator.validate(
                    rules, SagerDatabase.proxyDao.getAll().map { it.id }.toSet(),
                    SagerDatabase.groupDao.allGroups().map { it.id }.toSet()).associateBy { it.ruleId }
            }
            ruleListView.post {
                if (generation != reloadGeneration.get()) return@post
                outboundErrors = errors
                ruleList.clear()
                ruleList.addAll(rules)
                recomputeShown()
                ruleAdapter.notifyDataSetChanged()
            }
        }

        init {
            lifecycleScope.launch(Dispatchers.Default) {
                reload()
            }
        }

        override fun onCreateViewHolder(
            parent: ViewGroup,
            viewType: Int,
        ): RecyclerView.ViewHolder {
            return if (viewType == 0) {
                DocumentHolder(LayoutEmptyRouteBinding.inflate(layoutInflater, parent, false))
            } else {
                RuleHolder(LayoutRouteItemBinding.inflate(layoutInflater, parent, false))
            }
        }

        override fun getItemViewType(position: Int): Int {
            if (position == 0) return 0
            return 1
        }

        fun refreshPriorities() {
            if (itemCount > 1) notifyItemRangeChanged(1, itemCount - 1, PRIORITY_PAYLOAD)
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int, payloads: MutableList<Any>) {
            if (holder is RuleHolder && payloads.isNotEmpty() && payloads.all { it === PRIORITY_PAYLOAD }) {
                holder.bindPriority()
                return
            }
            super.onBindViewHolder(holder, position, payloads)
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            if (holder is DocumentHolder) {
                holder.bind()
            } else if (holder is RuleHolder) {
                holder.bind(ruleAt(position))
            }
        }

        override fun getItemCount(): Int {
            return (if (RuleListView.normalize(query).isEmpty()) ruleList.size else shown.size) + 1
        }

        override fun getItemId(position: Int): Long {
            if (position == 0) return 0L
            return ruleAt(position).id
        }

        private val updated = HashSet<RuleEntity>()
        fun move(from: Int, to: Int) {
            if (from == to) return
            if (!reorderAllowed) return
            updated.addAll(reorderRuleItems(ruleList, from, to))
            recomputeShown()
            notifyItemMoved(from, to)
        }

        fun commitMove() = SagerNet.application.applicationScope.launch(Dispatchers.Default) {
            if (updated.isNotEmpty()) {
                SagerDatabase.rulesDao.updateRules(updated.toList())
                updated.clear()
                autoReloadServiceIfStarted()
            }
        }

        fun remove(index: Int) {
            ruleList.removeAt(index - 1)
            recomputeShown()
            notifyItemRemoved(index)
            notifyItemChanged(0)
        }

        override fun undo(actions: List<Pair<Int, RuleEntity>>) {
            when (RuleListView.undoNotifyMode(query)) {
                RuleListView.UndoNotify.INSERT -> {
                    for ((index, item) in actions) {
                        ruleList.add(index - 1, item)
                        recomputeShown()
                        notifyItemInserted(index)
                    }
                    notifyItemChanged(0)
                }
                // preview.6 复审 P3-7：过滤中被撤回的规则不一定可见，全局下标不能当显示位置用，改为整表刷新。
                RuleListView.UndoNotify.DATASET_CHANGED -> {
                    for ((index, item) in actions) ruleList.add(index - 1, item)
                    recomputeShown()
                    notifyDataSetChanged()
                    notifyItemChanged(0)
                }
            }
        }

        override fun commit(actions: List<Pair<Int, RuleEntity>>) {
            val rules = actions.map { it.second }
            SagerNet.application.applicationScope.launch(Dispatchers.Default) {
                ProfileManager.deleteRules(rules)
                autoReloadServiceIfStarted()
            }
        }

        override suspend fun onAdd(rule: RuleEntity) {
            reload()
            onMainDispatcher { autoReloadServiceIfStarted() }
        }

        override suspend fun onUpdated(rule: RuleEntity) {
            reload()
            onMainDispatcher { autoReloadServiceIfStarted() }
        }

        override suspend fun onRemoved(ruleId: Long) {
            reloadGeneration.incrementAndGet()
            reload()
            onMainDispatcher { autoReloadServiceIfStarted() }
        }

        override suspend fun onCleared() {
            reloadGeneration.incrementAndGet()
            reload()
            onMainDispatcher { autoReloadServiceIfStarted() }
        }

        inner class DocumentHolder(private val binding: LayoutEmptyRouteBinding) : RecyclerView.ViewHolder(binding.root) {
            fun bind() {
                itemView.setOnClickListener {
                    it.context.launchCustomTab("https://t.me/OwnBoxs")
                }
                // UI 重设计批次 5：规则数／已启用、匹配顺序与生效时机（运行中自动重载，未运行则下次连接生效）。
                val summary = RuleListView.summary(ruleList.map(::row))
                binding.routeSummary.text = getString(R.string.route_summary_counts, summary.total, summary.enabled)
                binding.routeOrderHint.text = getString(
                    if (reorderAllowed) R.string.route_order_hint else R.string.route_order_hint_filtered)
            }
        }

        inner class RuleHolder(binding: LayoutRouteItemBinding) : RecyclerView.ViewHolder(binding.root) {

            lateinit var rule: RuleEntity
            val outboundError = binding.outboundError
            val profileName = binding.profileName
            val profileType = binding.profileType
            val routeOutbound = binding.routeOutbound
            val editButton = binding.edit
            val shareLayout = binding.share
            val enableSwitch = binding.enable

            val priority = binding.routePriority

            fun bindPriority() {
                val index = ruleList.indexOfFirst { it.id == rule.id }
                priority.text = if (index >= 0) getString(R.string.route_priority, index + 1) else ""
                priority.contentDescription = if (index >= 0) getString(R.string.route_priority_a11y, index + 1) else null
            }

            fun bind(ruleEntity: RuleEntity) {
                rule = ruleEntity
                bindPriority()
                itemView.alpha = if (rule.enabled) 1f else 0.6f
                val issue = outboundErrors[rule.id]
                outboundError.visibility = if (issue == null) View.GONE else View.VISIBLE
                // N6：缺失策略组用 design.md §10 原句；缺失节点沿用既有条目格式。
                outboundError.text = when (issue?.kind) {
                    io.nekohasekai.sagernet.route.OutboundReferenceValidator.ReferenceKind.POLICY_GROUP ->
                        itemView.context.getString(R.string.route_policy_group_missing)
                    else -> issue?.let { itemView.context.getString(R.string.outbound_reference_item, it.ruleName, it.ruleId, itemView.context.getString(R.string.outbound_reference_type), it.missingId) }.orEmpty()
                }
                outboundError.setTextColor(ContextCompat.getColor(itemView.context, R.color.color_route_block))
                profileName.text = rule.displayName()
                profileType.text = rule.mkSummary()
                routeOutbound.text = rule.displayOutbound()

                // 根据路由类型设置文字颜色
                val colorRes = if (issue != null) R.color.color_route_block else when (rule.outbound) {
                    -2L -> R.color.color_route_block   // 屏蔽：红色
                    -1L -> R.color.color_route_direct  // 直连：绿色
                    0L -> R.color.color_route_proxy    // 代理：蓝色
                    else -> R.color.color_route_config // 配置：紫色
                }
                routeOutbound.setTextColor(ContextCompat.getColor(itemView.context, colorRes))
                profileName.setTextColor(if (issue != null) ContextCompat.getColor(itemView.context, R.color.color_route_block)
                    else itemView.context.getColorAttr(android.R.attr.textColorPrimary))

                itemView.setOnClickListener(null)
                itemView.isClickable = false
                itemView.isFocusable = false
                enableSwitch.setOnCheckedChangeListener(null)
                enableSwitch.isChecked = rule.enabled
                enableSwitch.setOnCheckedChangeListener { _, isChecked ->
                    itemView.alpha = if (isChecked) 1f else 0.6f
                    notifyItemChanged(0)
                    SagerNet.application.applicationScope.launch(Dispatchers.Default) {
                        rule.enabled = isChecked
                        SagerDatabase.rulesDao.updateRule(rule)
                        autoReloadServiceIfStarted()
                    }
                }
                editButton.setOnClickListener {
                    startActivity(Intent(it.context, RouteSettingsActivity::class.java).apply {
                        putExtra(RouteSettingsActivity.EXTRA_ROUTE_ID, rule.id)
                    })
                }
            }
        }

    }

}
