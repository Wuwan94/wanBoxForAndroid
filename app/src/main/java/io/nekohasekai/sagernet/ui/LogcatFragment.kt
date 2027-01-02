package io.nekohasekai.sagernet.ui

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.view.MenuItem
import android.view.View
import androidx.appcompat.widget.SearchView
import androidx.appcompat.widget.Toolbar
import androidx.core.view.doOnLayout
import androidx.lifecycle.lifecycleScope
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.core.CoreRuntime
import io.nekohasekai.sagernet.databinding.LayoutLogcatBinding
import io.nekohasekai.sagernet.ktx.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.matsuri.nb4a.utils.SendLog

/**
 * 日志页（批 C-1）：暂停 / ERROR·WARN·INFO 级别筛选 / 关键字搜索高亮 / 复制筛选结果。
 *
 * 数据读取仍在 [Dispatchers.IO]；读到的原始行（[LogcatFilter.Line]）缓存在本 fragment，
 * 筛选、搜索、暂停变化时只在主线程用缓存快照重建 [SpannableStringBuilder]（应用日志上限 50KB）。
 * 不新增自动刷新轮询：新数据只在进入页面、点「刷新」或「继续」时读取。
 */
class LogcatFragment : ToolbarFragment(R.layout.layout_logcat),
    Toolbar.OnMenuItemClickListener {

    lateinit var binding: LayoutLogcatBinding

    /** 当前展示用的原始行快照（暂停期间冻结，直到「继续」或清空）。 */
    private var rawLines: List<LogcatFilter.Line> = emptyList()
    private var hasSnapshot = false
    private var lastResult: LogcatFilter.Result? = null
    private var query = LogcatFilter.Query()

    /**
     * 暂停语义：暂停期间新数据不进入——「刷新」只读取并统计新行数（累计到「已暂停 · N 条新日志」），
     * 不重建文本、不滚动；切换级别/搜索仍基于冻结快照即时重渲染；「继续」后执行一次刷新。
     */
    private var paused = false
    private var pausedSnapshot: List<LogcatFilter.Line> = emptyList()
    private var pendingNewLines = 0

    private var searchView: SearchView? = null
    private var reloadJob: Job? = null
    private var palette: Palette? = null

    private class Palette(
        val error: Int,
        val warning: Int,
        val connected: Int,
        val secondary: Int,
        val text: Int,
        val hitBg: Int,
        val hitText: Int,
        val primary: Int,
        val onPrimary: Int,
        val outline: Int,
    )

    @SuppressLint("RestrictedApi", "WrongConstant")
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        toolbar.setTitle(R.string.menu_log)

        toolbar.inflateMenu(R.menu.logcat_menu)
        toolbar.setOnMenuItemClickListener(this)

        binding = LayoutLogcatBinding.bind(view)

        if (Build.VERSION.SDK_INT >= 23) {
            binding.textview.breakStrategy = 0 // simple
        }

        val ctx = requireContext()
        palette = Palette(
            error = ctx.getColor(R.color.wb_state_error),
            warning = ctx.getColor(R.color.wb_state_warning),
            connected = ctx.getColor(R.color.wb_state_connected),
            secondary = ctx.getColor(R.color.minimal_secondary),
            text = ctx.getColor(R.color.minimal_text),
            hitBg = ctx.getColor(R.color.wb_logcat_hit_bg),
            hitText = ctx.getColor(R.color.wb_logcat_hit_text),
            primary = ctx.getColor(R.color.wb_action_primary),
            onPrimary = ctx.getColor(R.color.wb_action_primary_on),
            outline = ctx.getColor(R.color.wb_action_outline),
        )

        bindFilterBar()
        bindSearch()
        if (searchView == null) toolbar.post { if (view != null && searchView == null) bindSearch() }
        applyPauseUi()
        reloadSession(scrollToBottom = true)
    }

    private fun bindSearch() {
        val item = toolbar.menu.findItem(R.id.action_search_logcat) ?: return
        val sv = (item.actionView as? SearchView) ?: return
        searchView = sv
        sv.queryHint = getString(R.string.logcat_search)
        sv.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(text: String?): Boolean {
                sv.clearFocus()
                return true
            }

            override fun onQueryTextChange(newText: String?): Boolean {
                val keyword = newText.orEmpty()
                if (query.keyword != keyword) {
                    query = query.copy(keyword = keyword)
                    if (hasSnapshot) render(keepScroll = true)
                }
                return true
            }
        })
    }

    private fun bindFilterBar() {
        binding.logcatFilterGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            val level = when (checkedId) {
                R.id.logcat_filter_error -> LogcatFilter.LevelFilter.ERROR
                R.id.logcat_filter_warn -> LogcatFilter.LevelFilter.WARN
                R.id.logcat_filter_info -> LogcatFilter.LevelFilter.INFO
                R.id.logcat_filter_all -> LogcatFilter.LevelFilter.ALL
                else -> return@addOnButtonCheckedListener
            }
            if (isChecked) {
                styleFilterButtons(checkedId)
                if (query.level != level) {
                    query = query.copy(level = level)
                    if (hasSnapshot) render(keepScroll = true)
                }
            }
        }
        styleFilterButtons(binding.logcatFilterGroup.checkedButtonId)
        binding.logcatFilterClear.setOnClickListener { clearFilter() }
    }

    /** 选中态用主色实心 + 反色文字，未选中保持描边样式（只复用既有语义令牌）。 */
    private fun styleFilterButtons(checkedId: Int) {
        val p = palette ?: return
        val buttons = listOf(
            binding.logcatFilterAll,
            binding.logcatFilterError,
            binding.logcatFilterWarn,
            binding.logcatFilterInfo,
        )
        for (button in buttons) {
            val checked = button.id == checkedId
            if (checked) {
                button.backgroundTintList = ColorStateList.valueOf(p.primary)
                button.setTextColor(p.onPrimary)
                button.strokeColor = ColorStateList.valueOf(p.primary)
            } else {
                button.backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
                button.setTextColor(p.text)
                button.strokeColor = ColorStateList.valueOf(p.outline)
            }
        }
    }

    private fun clearFilter() {
        query = LogcatFilter.Query()
        // 程序化重置控件；监听器里只做样式同步，query 已是默认值不会重复渲染。
        binding.logcatFilterGroup.check(R.id.logcat_filter_all)
        styleFilterButtons(R.id.logcat_filter_all)
        searchView?.let { sv ->
            if (sv.query.isNotEmpty()) sv.setQuery("", false)
        }
        // 折叠已展开的搜索框，回到工具栏图标态。
        toolbar.menu.findItem(R.id.action_search_logcat)?.let {
            androidx.core.view.MenuItemCompat.collapseActionView(it)
        }
        if (hasSnapshot) render(keepScroll = true)
    }

    /**
     * 在 IO 线程读取模块事件（近 40 条）与应用日志（50KB 上限），产出原始行模型；
     * 级别判定与着色共用 [LogcatFilter]，不再各自维护一套 when。
     */
    private suspend fun readLines(ctx: Context): List<LogcatFilter.Line> = withContext(Dispatchers.IO) {
        val out = ArrayList<LogcatFilter.Line>()
        val events = try {
            // 无 Root/模块不可用时不让页面一直等：最多等 3 秒，超时按空处理（应用日志照常显示）。
            kotlinx.coroutines.withTimeoutOrNull(3_000L) {
                io.nekohasekai.sagernet.bg.RootModuleClient.call("logs").events
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (events.isNullOrEmpty()) {
            out.add(
                LogcatFilter.Line(
                    ctx.getString(R.string.module_events_empty),
                    LogcatFilter.Level.OTHER,
                    LogcatFilter.Section.MODULE_EVENTS,
                )
            )
        } else {
            val fmt = SimpleDateFormat("MM-dd HH:mm:ss", Locale.ROOT)
            for (event in events.takeLast(40)) {
                val code = event.code
                val time = if (event.time > 0) {
                    fmt.format(Date(event.time * (if (event.time < 100_000_000_000L) 1000L else 1L)))
                } else "--"
                val text = "$time  ${io.nekohasekai.sagernet.bg.RootModuleErrors.eventLabel(ctx, code)}  [$code]"
                out.add(LogcatFilter.Line(text, LogcatFilter.levelOfModuleEvent(code), LogcatFilter.Section.MODULE_EVENTS))
            }
        }
        for (line in String(SendLog.getNekoLog(50 * 1024)).lines()) {
            out.add(LogcatFilter.Line(line, LogcatFilter.levelOfAppLine(line), LogcatFilter.Section.APP_LOG))
        }
        out
    }

    /**
     * 重新读取日志并重建文本。暂停期间只统计新行数（累计），不重建、不滚动。
     * [scrollToBottom]：刷新/继续且无筛选、无搜索时为 true（等 layout 完滚到底部）；
     * 筛选生效或搜索非空时保持原滚动位置。
     */
    private fun reloadSession(scrollToBottom: Boolean = true) {
        val ctx = requireContext().applicationContext
        reloadJob?.cancel()
        reloadJob = viewLifecycleOwner.lifecycleScope.launch {
            val fresh = try {
                readLines(ctx)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return@launch
            }
            if (paused) {
                // 以冻结快照为基准统计暂停以来的新增行数（重复刷新不会重复计数）。
                pendingNewLines = LogcatFilter.countNewLines(pausedSnapshot, fresh)
                updateFilterUi()
                return@launch
            }
            rawLines = fresh
            hasSnapshot = true
            if (scrollToBottom && !isFiltering()) {
                render(scrollToBottom = true)
            } else {
                render(keepScroll = true)
            }
        }
    }

    private fun isFiltering(): Boolean =
        query.level != LogcatFilter.LevelFilter.ALL || LogcatFilter.keywords(query.keyword).isNotEmpty()

    private fun render(scrollToBottom: Boolean = false, keepScroll: Boolean = false) {
        val result = LogcatFilter.filter(rawLines, query)
        lastResult = result
        val y = binding.scroolview.scrollY
        binding.textview.text = buildSpannable(result)
        binding.textview.clearFocus()
        if (scrollToBottom) {
            // 等 textview 完成最终 layout 再滚动到底部
            binding.textview.doOnLayout {
                binding.scroolview.scrollTo(0, binding.textview.height)
            }
        } else if (keepScroll) {
            // 筛选/搜索/暂停中重建文本后保持原滚动位置，不强制回底。
            binding.textview.post {
                binding.scroolview.scrollTo(0, y)
            }
        }
        updateFilterUi(result)
    }

    private fun colorOf(level: LogcatFilter.Level): Int {
        val p = palette ?: return Color.GRAY
        return when (level) {
            LogcatFilter.Level.ERROR -> p.error
            LogcatFilter.Level.WARN -> p.warning
            LogcatFilter.Level.INFO -> p.connected
            LogcatFilter.Level.OTHER -> p.secondary
        }
    }

    /** 只重建展示文本与 span，不改字符串本身；命中词用背景色 + 高对比文字色。 */
    private fun buildSpannable(result: LogcatFilter.Result): CharSequence {
        val p = palette ?: return ""
        val out = SpannableStringBuilder()
        if (result.lines.isEmpty()) {
            out.append(
                getString(R.string.logcat_filter_empty),
                ForegroundColorSpan(p.secondary),
                SPAN_EXCLUSIVE_EXCLUSIVE,
            )
            return out
        }
        var lastSection: LogcatFilter.Section? = null
        for (index in result.lines.indices) {
            val line = result.lines[index]
            if (line.section != lastSection) {
                lastSection = line.section
                val title = when (line.section) {
                    LogcatFilter.Section.MODULE_EVENTS -> getString(R.string.module_events_title)
                    LogcatFilter.Section.APP_LOG -> getString(R.string.logcat_app_log_title)
                }
                val start = out.length
                out.append(title + "\n")
                out.setSpan(ForegroundColorSpan(p.text), start, out.length, SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            val start = out.length
            out.append(line.text + "\n")
            out.setSpan(
                ForegroundColorSpan(colorOf(line.level)),
                start,
                start + line.text.length,
                SPAN_EXCLUSIVE_EXCLUSIVE,
            )
            for (range in result.hitRanges.getOrElse(index) { emptyList() }) {
                if (range.first < 0 || range.last >= line.text.length || range.first > range.last) continue
                val from = start + range.first
                val to = start + range.last + 1
                out.setSpan(BackgroundColorSpan(p.hitBg), from, to, SPAN_EXCLUSIVE_EXCLUSIVE)
                out.setSpan(ForegroundColorSpan(p.hitText), from, to, SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        return out
    }

    private fun updateFilterUi(result: LogcatFilter.Result? = lastResult) {
        val parts = ArrayList<String>(2)
        if (paused) parts.add(getString(R.string.logcat_paused_new_lines, pendingNewLines))
        if (query.level != LogcatFilter.LevelFilter.ALL) {
            val label = when (query.level) {
                LogcatFilter.LevelFilter.ERROR -> getString(R.string.logcat_level_error)
                LogcatFilter.LevelFilter.WARN -> getString(R.string.logcat_level_warn)
                LogcatFilter.LevelFilter.INFO -> getString(R.string.logcat_level_info)
                LogcatFilter.LevelFilter.ALL -> getString(R.string.logcat_filter_all)
            }
            parts.add(getString(R.string.logcat_filter_status_level, label, result?.hiddenCount ?: 0))
        }
        val status = parts.joinToString(" · ")
        binding.logcatFilterStatus.text = status
        binding.logcatFilterStatus.visibility = if (status.isEmpty()) View.GONE else View.VISIBLE
        val hasFilter = query.level != LogcatFilter.LevelFilter.ALL || query.keyword.isNotEmpty()
        binding.logcatFilterClear.visibility = if (hasFilter) View.VISIBLE else View.GONE
    }

    private fun applyPauseUi() {
        val item = toolbar.menu.findItem(R.id.action_pause_logcat) ?: return
        item.setTitle(if (paused) R.string.logcat_resume else R.string.logcat_pause)
        item.setIcon(if (paused) R.drawable.ic_logcat_play else R.drawable.ic_logcat_pause)
    }

    private fun togglePause() {
        if (paused) {
            // 继续：恢复展示快照并执行一次刷新；无筛选、无搜索时滚到底部。
            paused = false
            pendingNewLines = 0
            applyPauseUi()
            updateFilterUi()
            reloadSession(scrollToBottom = true)
        } else {
            paused = true
            pausedSnapshot = rawLines
            pendingNewLines = 0
            applyPauseUi()
            updateFilterUi()
        }
    }

    private fun copyFiltered() {
        val result = lastResult ?: LogcatFilter.filter(rawLines, query).also { lastResult = it }
        val text = result.lines.joinToString("\n") { it.text }
        val clipboard = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(getString(R.string.logcat_copy_label), text))
        snackbar(getString(R.string.logcat_copied_lines, result.lines.size)).show()
    }

    override fun onMenuItemClick(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_clear_logcat -> {
                viewLifecycleOwner.lifecycleScope.launch(Dispatchers.Default) {
                    try {
                        CoreRuntime.clearLog()
                        Runtime.getRuntime().exec("/system/bin/logcat -c")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        withContext(Dispatchers.Main.immediate) {
                            if (view != null) snackbar(getString(R.string.logcat_clear_failed)).show()
                        }
                        return@launch
                    }
                    withContext(Dispatchers.Main.immediate) {
                        if (view == null) return@withContext
                        // 暂停时也照常清空文本与缓存（含冻结快照与待计数）。
                        rawLines = emptyList()
                        pausedSnapshot = emptyList()
                        pendingNewLines = 0
                        lastResult = null
                        binding.textview.text = ""
                        updateFilterUi(null)
                    }
                }
            }

            R.id.action_send_logcat -> {
                val context = requireContext()
                viewLifecycleOwner.lifecycleScope.launch(Dispatchers.Default) {
                    try {
                        SendLog.sendLog(context, "OWN")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // 发送失败不崩溃、不暴露异常原文。
                    }
                }
            }

            R.id.action_refresh -> {
                // 暂停中只统计新行数；否则按当前筛选状态重读。
                reloadSession(scrollToBottom = !paused && !isFiltering())
            }

            R.id.action_pause_logcat -> togglePause()

            R.id.action_copy_logcat -> copyFiltered()

            else -> return false
        }
        return true
    }
}
