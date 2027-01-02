// @author 雾晚
package io.nekohasekai.sagernet.ui

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.Spannable
import android.text.SpannableString
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.nekohasekai.sagernet.BuildConfig
import io.nekohasekai.sagernet.R
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Settings landing page; existing preference handlers live in focused subpages. */
class SettingsFragment : ToolbarFragment() {
    private val section get() = arguments?.getString("section")?.let {
        if (it == "backup") it else SettingsSections.resolve(it)
    }
    private val scrollKey get() = arguments?.getString(ARG_SCROLL_KEY)

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(if (section == null) R.layout.layout_settings_home else R.layout.layout_config_settings, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val host = requireActivity() as MainActivity
        val page = section
        if (page == null) {
            toolbar.setTitle(R.string.settings)
            // Phase 2 §4.1/§4.5：首页溢出菜单已删；工具 / 教程文档 / 流量统计改为「系统」卡片行入口。
            // MainActivity.displayFragmentWithId 对 nav_tools / nav_docs / nav_logcat / nav_about 的旧路由保持不变。
            view.findViewById<TextView>(R.id.settings_version).text = BuildConfig.VERSION_NAME
            view.findViewById<View>(R.id.settings_apps).setOnClickListener {
                startActivity(Intent(requireContext(), AppManagerActivity::class.java))
            }
            mapOf(
                R.id.settings_root to "connection", R.id.settings_core to "core", R.id.settings_dns to "dns",
                R.id.settings_network to "network", R.id.settings_security to "security",
                R.id.settings_testing to "testing", R.id.settings_appearance to "appearance",
                R.id.settings_backup to "backup", R.id.settings_maintenance to "maintenance",
            ).forEach { (id, destination) ->
                view.findViewById<View>(id).setOnClickListener { host.displayFragment(forSection(destination)) }
            }
            // UI 重设计：规则已是一级栏；设置里的入口保留，点按切到「规则」栏以保持导航高亮一致。
            view.findViewById<View>(R.id.settings_route).setOnClickListener { host.displayFragmentWithId(R.id.nav_rules) }
            view.findViewById<View>(R.id.settings_tools).setOnClickListener { host.displayFragment(ToolsFragment()) }
            view.findViewById<View>(R.id.settings_docs).setOnClickListener { host.displayFragment(DocsFragment()) }
            view.findViewById<View>(R.id.settings_traffic).setOnClickListener { TrafficChartDialog.show(host) }
            view.findViewById<View>(R.id.settings_logs).setOnClickListener { host.displayFragment(LogcatFragment()) }
            view.findViewById<View>(R.id.settings_about).setOnClickListener { host.displayFragment(AboutFragment()) }
            bindSearch(view, host)
            bindDiagnostics(view, host)
        } else {
            toolbar.setTitle(when (page) {
                "connection" -> R.string.minimal_connection
                "core" -> R.string.minimal_core
                "dns" -> R.string.minimal_dns
                "network" -> R.string.minimal_network
                "security" -> R.string.minimal_security
                "testing" -> R.string.minimal_testing
                "appearance" -> R.string.minimal_appearance
                "maintenance" -> R.string.minimal_maintenance
                "backup" -> R.string.minimal_backup
                else -> R.string.minimal_connection
            })
            toolbar.setNavigationIcon(R.drawable.baseline_arrow_back_24)
            toolbar.setNavigationOnClickListener { host.displayFragmentWithId(R.id.nav_settings) }
            if (childFragmentManager.findFragmentById(R.id.settings) == null) {
                val content: Fragment = if (page == "backup") BackupFragment() else SettingsPreferenceFragment().apply {
                    arguments = Bundle().apply {
                        putString("section", page)
                        scrollKey?.let { putString(ARG_SCROLL_KEY, it) }
                    }
                }
                childFragmentManager.beginTransaction().replace(R.id.settings, content).commit()
            }
        }
    }

    /** Phase 3 §P3.2：首页本地搜索。空查询恢复卡片列表；命中首页行执行原点击动作，
     *  命中偏好项 / 核心动作则进入所在子页并滚动到该行。 */
    /**
     * UI 全面重设计批次 6：诊断分层卡。与概览同源（服务状态 + 模块健康上报 + 模块版本流），
     * 页面可见时每 2s 重绘一次（纯内存读取，不触发模块调用）；点按进入「核心与模块」。
     */
    private fun bindDiagnostics(view: View, host: MainActivity) {
        val card = view.findViewById<View>(R.id.diag_card) ?: return
        card.setOnClickListener { host.displayFragment(forSection("core")) }
        fun render() {
            val health = host.lastModuleHealth
            val input = OverviewStatus.Input(
                state = host.serviceState,
                modulePhase = health?.modulePhase.orEmpty(),
                moduleHealth = health?.moduleHealth.orEmpty(),
                moduleError = health?.moduleError.orEmpty(),
                moduleLastReason = health?.moduleLastReason.orEmpty(),
                commFailures = health?.commFailures ?: 0,
                unreachableAfter = io.nekohasekai.sagernet.bg.RootTunService.FAILURES_BEFORE_UNKNOWN,
            )
            DiagnosticsCardBinder.bind(card, DiagnosticsSummary.resolve(
                input, io.nekohasekai.sagernet.bg.RootModuleClient.moduleVersionFlow.value))
        }
        render()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
                while (isActive) {
                    render()
                    delay(2_000)
                }
            }
        }
    }

    private fun bindSearch(view: View, host: MainActivity) {
        val input = view.findViewById<EditText>(R.id.home_search_input)
        val results = view.findViewById<RecyclerView>(R.id.home_search_results)
        val empty = view.findViewById<TextView>(R.id.home_search_empty)
        val content = view.findViewById<View>(R.id.home_scroll)
        val resolve: (Int) -> String = { id -> runCatching { getString(id) }.getOrDefault("") }
        val adapter = SearchResultsAdapter { entry -> openSearchResult(entry, host) }
        results.layoutManager = LinearLayoutManager(requireContext())
        results.adapter = adapter
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                val query = s?.toString().orEmpty()
                val searching = query.isNotBlank()
                val hits = SettingsSearchIndex.search(query, resolve)
                content.visibility = if (searching) View.GONE else View.VISIBLE
                results.visibility = if (searching && hits.isNotEmpty()) View.VISIBLE else View.GONE
                empty.visibility = if (searching && hits.isEmpty()) View.VISIBLE else View.GONE
                adapter.submit(hits, query, resolve)
            }
        })
    }

    private fun openSearchResult(entry: SettingsSearchIndex.Entry, host: MainActivity) {
        if (entry.kind == SettingsSearchIndex.Kind.HOME_ROW) {
            when (entry.homeTarget) {
                SettingsSearchIndex.HomeTarget.SECTION ->
                    host.displayFragment(forSection(entry.section ?: "connection"))
                // 与首页「路由」行一致：经栏 id 切换，底栏同步高亮「规则」（preview.6 复审 P3-1）。
                SettingsSearchIndex.HomeTarget.ROUTE -> host.displayFragmentWithId(R.id.nav_rules)
                SettingsSearchIndex.HomeTarget.TOOLS -> host.displayFragment(ToolsFragment())
                SettingsSearchIndex.HomeTarget.DOCS -> host.displayFragment(DocsFragment())
                SettingsSearchIndex.HomeTarget.TRAFFIC -> TrafficChartDialog.show(host)
                SettingsSearchIndex.HomeTarget.LOGS -> host.displayFragment(LogcatFragment())
                SettingsSearchIndex.HomeTarget.ABOUT -> host.displayFragment(AboutFragment())
                SettingsSearchIndex.HomeTarget.APPS ->
                    startActivity(Intent(requireContext(), AppManagerActivity::class.java))
                null -> Unit
            }
            return
        }
        host.displayFragment(forSection(entry.section ?: "connection", entry.id))
    }

    override fun onBackPressed(): Boolean {
        if (section == null) return false
        (activity as? MainActivity)?.displayFragmentWithId(R.id.nav_settings)
        return true
    }

    private class SearchResultsAdapter(
        private val onClick: (SettingsSearchIndex.Entry) -> Unit,
    ) : RecyclerView.Adapter<SearchResultsAdapter.Holder>() {
        private val items = mutableListOf<SettingsSearchIndex.Entry>()
        private var resolve: (Int) -> String = { "" }
        private var query: String = ""

        fun submit(entries: List<SettingsSearchIndex.Entry>, query: String, resolve: (Int) -> String) {
            this.resolve = resolve
            this.query = query
            items.clear()
            items.addAll(entries)
            notifyDataSetChanged()
        }

        class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val title: TextView = view.findViewById(R.id.search_item_title)
            val path: TextView = view.findViewById(R.id.search_item_path)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder = Holder(
            LayoutInflater.from(parent.context).inflate(R.layout.layout_settings_search_item, parent, false),
        )

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val entry = items[position]
            val title = entry.title(resolve)
            // 批 C-2：命中词只着色、不改文本（读屏仍读到完整标题）；path 行不变。
            val ranges = SearchHighlight.highlightRanges(title, query)
            if (ranges.isEmpty()) {
                holder.title.text = title
            } else {
                val accent = holder.itemView.context.getColor(R.color.wb_search_hit)
                holder.title.text = SpannableString(title).apply {
                    ranges.forEach { range ->
                        setSpan(ForegroundColorSpan(accent), range.first, range.last + 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                }
            }
            holder.path.text = entry.path(resolve)
            holder.itemView.setOnClickListener { onClick(entry) }
        }
    }

    companion object {
        /** Phase 3 §P3.2：搜索命中偏好项 / 核心动作时，携带要滚动到的 preference key。 */
        const val ARG_SCROLL_KEY = "scrollToKey"

        fun forSection(section: String, scrollToKey: String? = null) = SettingsFragment().apply {
            arguments = Bundle().apply {
                putString("section", section)
                scrollToKey?.let { putString(ARG_SCROLL_KEY, it) }
            }
        }
    }
}
