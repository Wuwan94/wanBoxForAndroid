package io.nekohasekai.sagernet

import android.content.Intent
import android.graphics.Bitmap
import android.view.View
import android.widget.RadioGroup
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.test.platform.app.InstrumentationRegistry
import io.nekohasekai.sagernet.database.*
import io.nekohasekai.sagernet.fmt.shadowsocks.ShadowsocksBean
import io.nekohasekai.sagernet.ui.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Run on a clean emulator; fixtures use reserved invalid hosts, never real subscriptions. */
class MinimalUiTest {
    @Test fun navigationSelectionsDisplayControlsAndSettingsWork() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val ids = ArrayList<Long>()
        val oldSelected = DataStore.selectedProxy
        val oldGroup = DataStore.selectedGroup
        val oldLayout = DataStore.groupLayoutMode
        val oldColumns = DataStore.nodeColumnCount
        val oldInfo = DataStore.showSubscriptionInfoCard
        var activity: MainActivity? = null

        val baseOutputDir = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")?.let { File(it) }
            ?: context.externalMediaDirs.firstOrNull()?.resolve("additional_test_output")
            ?: context.getExternalFilesDir(null)
            ?: context.filesDir

        val output = File(baseOutputDir, "minimal-ui").apply {
            if (!exists()) mkdirs()
            assertTrue("Output directory invalid: $absolutePath", isDirectory)
        }

        try {
            runBlocking {
                for (index in 0 until 6) {
                    val subscription = SubscriptionBean().apply {
                        initializeDefaultValues()
                        link = "https://ui-fixture.invalid/${index}"
                        lastUpdated = (System.currentTimeMillis() / 1000 - index * 600).toInt()
                        autoUpdate = false
                    }
                    val group = ProxyGroup(name = "订阅 ${('A'.code + index).toChar()}", type = GroupType.SUBSCRIPTION, subscription = subscription, userOrder = 1000L + index)
                    group.id = SagerDatabase.groupDao.createGroup(group)
                    ids.add(group.id)
                    repeat(2) { node ->
                        val names = listOf("日本 01", "香港 02", "新加坡 01", "台湾 01", "日本 02", "新加坡 02")
                        val bean = ShadowsocksBean().apply {
                            initializeDefaultValues(); name = names[(index * 2 + node) % names.size]
                            serverAddress = "node.invalid"; serverPort = 443
                            method = "aes-128-gcm"; password = "public-ui-fixture"
                        }
                        val profile = ProfileManager.createProfile(group.id, bean)
                        profile.status = 1; profile.ping = 28 + index * 7 + node * 14
                        // Room v12：带测速时间，行上显示「上次测速」而非「已过期」（>30 分钟或时间未知）。
                        profile.lastTestedAt = System.currentTimeMillis()
                        ProfileManager.updateProfile(profile)
                        if (index == 0 && node == 0) DataStore.selectedProxy = profile.id
                    }
                    // UI 全面重设计批次 4：订阅 B 的上次更新整体失败（只存分类码），行上应说明已保留现有节点。
                    if (index == 1) io.nekohasekai.sagernet.group.SubscriptionUpdateHistory.record(
                        io.nekohasekai.sagernet.core.contracts.SubscriptionUpdateAttempt.Failed(
                            group.id, System.currentTimeMillis() - 5_000, System.currentTimeMillis(),
                            io.nekohasekai.sagernet.group.SubscriptionFailureReason.NETWORK_TIMEOUT))
                }
            }
            DataStore.selectedGroup = ids.first()
            DataStore.groupLayoutMode = 1; DataStore.nodeColumnCount = 2
            DataStore.showSubscriptionInfoCard = false
            instrumentation.runOnMainSync { io.nekohasekai.sagernet.utils.AppLocale.apply("zh-CN") }
            activity = instrumentation.startActivitySync(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
            val host = activity!!
            fun idle() { instrumentation.waitForIdleSync() }

            fun screenshot(name: String) {
                idle()
                val bitmap = checkNotNull(instrumentation.uiAutomation.takeScreenshot()) { "takeScreenshot returned null for $name" }
                try {
                    File(output, "$name.webp").outputStream().use { out ->
                        assertTrue(bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, out))
                    }
                } finally {
                    bitmap.recycle()
                }
            }

            fun awaitReady(step: String, predicate: () -> Boolean) {
                repeat(100) {
                    var ready = false
                    instrumentation.runOnMainSync { ready = predicate() }
                    if (ready) return
                    Thread.sleep(100)
                }
                runCatching { screenshot("failure-$step") }
                var diag = ""
                instrumentation.runOnMainSync {
                    runCatching {
                        val curFrag = host.supportFragmentManager.findFragmentById(R.id.fragment_holder)
                        val fragName = curFrag?.javaClass?.simpleName ?: "null"
                        val panelVis = host.findViewById<View>(R.id.node_display_panel)?.visibility ?: -1
                        val nodesSummary = host.findViewById<TextView>(R.id.nodes_summary)?.text?.toString() ?: "null"
                        if (curFrag is ConfigurationFragment) {
                            val pagerItem = runCatching { curFrag.groupPager.currentItem }.getOrDefault(-1)
                            val groupIds = runCatching { curFrag.adapter.groupList.map { it.id } }.getOrDefault(emptyList())
                            val allFrag = curFrag.adapter.groupFragments[ConfigurationFragment.ALL_GROUPS_SENTINEL_ID]
                            val allItemCount = allFrag?.adapter?.itemCount ?: -1
                            diag = "frag=$fragName, panelVis=$panelVis, pagerItem=$pagerItem, groupIds=$groupIds, allItemCount=$allItemCount, nodesSummary=$nodesSummary"
                        } else {
                            diag = "frag=$fragName, panelVis=$panelVis, nodesSummary=$nodesSummary"
                        }
                    }.onFailure { e ->
                        diag = "diag_error=${e.javaClass.simpleName}:${e.message}"
                    }
                }
                fail("Screen did not become ready at step: $step. Diagnostics: [${diag.take(1024)}]")
            }

            fun awaitFrameRendered(step: String) {
                idle()
                repeat(100) {
                    var settled = false
                    instrumentation.runOnMainSync {
                        val decor = host.window?.decorView
                        val decorReady = decor != null && decor.isLaidOut && !decor.isLayoutRequested
                        val curFrag = host.supportFragmentManager.findFragmentById(R.id.fragment_holder)
                        val fragView = curFrag?.view
                        val fragReady = fragView != null && fragView.isShown && fragView.isLaidOut && !fragView.isLayoutRequested

                        val rv = when (curFrag) {
                            is ConfigurationFragment -> curFrag.getCurrentGroupFragment()?.configurationListView
                            is GroupFragment -> fragView?.findViewById<RecyclerView>(R.id.group_list)
                            else -> null
                        }
                        val rvReady = if (rv != null) {
                            rv.isShown && rv.isLaidOut && !rv.isLayoutRequested &&
                                !rv.isComputingLayout && !rv.hasPendingAdapterUpdates() &&
                                rv.itemAnimator?.isRunning != true
                        } else {
                            true
                        }

                        settled = decorReady && fragReady && rvReady
                    }
                    if (settled) {
                        val latch = CountDownLatch(1)
                        val callback = Runnable { latch.countDown() }
                        var registered = false
                        try {
                            instrumentation.runOnMainSync {
                                val decor = host.window?.decorView
                                if (decor != null && decor.isAttachedToWindow && decor.isHardwareAccelerated) {
                                    decor.viewTreeObserver.registerFrameCommitCallback(callback)
                                    decor.invalidate()
                                    registered = true
                                }
                            }
                            if (!registered) {
                                fail("Window decorView is not attached or hardware accelerated at step: $step")
                            }
                            if (latch.await(2000, TimeUnit.MILLISECONDS)) {
                                idle()
                                return
                            } else {
                                runCatching { screenshot("failure-$step") }
                                fail("Frame commit timeout at step: $step")
                            }
                        } finally {
                            if (registered) {
                                instrumentation.runOnMainSync {
                                    host.window?.decorView?.viewTreeObserver?.unregisterFrameCommitCallback(callback)
                                }
                            }
                        }
                    }
                    Thread.sleep(100)
                }
                runCatching { screenshot("failure-$step") }
                fail("UI settled frame timeout at step: $step")
            }

            fun captureScreen(name: String) {
                awaitFrameRendered(name)
                screenshot(name)
            }

            awaitReady("dashboard") { host.findViewById<TextView>(R.id.nodeName)?.text.toString() == "日本 01" }
            captureScreen("01-dashboard")

            instrumentation.runOnMainSync {
                val bottomNav = host.binding.bottomNav
                val minTouchTarget = (48 * context.resources.displayMetrics.density).toInt()
                // UI 全面重设计：窄屏底栏带文字标签（五栏，含「规则」）。
                assertEquals(
                    com.google.android.material.navigation.NavigationBarView.LABEL_VISIBILITY_LABELED,
                    bottomNav.labelVisibilityMode,
                )
                assertEquals(5, bottomNav.menu.size())
                assertEquals(View.VISIBLE, bottomNav.visibility)
                val menu = bottomNav.menu
                (0 until menu.size()).forEach { index ->
                    val menuItem = menu.getItem(index)
                    val itemView = bottomNav.findViewById<View>(menuItem.itemId)
                    assertNotNull("Navigation item ${menuItem.itemId} is missing", itemView)
                    val spoken = menuItem.contentDescription?.takeIf { it.isNotEmpty() } ?: menuItem.title
                    assertEquals(spoken.toString(), itemView.contentDescription.toString())
                    assertTrue("Navigation item ${menuItem.itemId} is not clickable", itemView.isClickable)
                    assertTrue("Navigation item ${menuItem.itemId} is too narrow", itemView.width >= minTouchTarget)
                    assertTrue("Navigation item ${menuItem.itemId} is too short", itemView.height >= minTouchTarget)
                }
            }

            instrumentation.runOnMainSync { host.binding.bottomNav.selectedItemId = R.id.nav_nodes }
            awaitReady("nodes") {
                val fragment = host.supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ConfigurationFragment
                fragment?.isToolbarInitialized == true && fragment.adapter.groupList.isNotEmpty()
            }

            instrumentation.runOnMainSync {
                val fragment = host.supportFragmentManager.findFragmentById(R.id.fragment_holder) as ConfigurationFragment
                val all = fragment.adapter.groupList.indexOfFirst { it.id == ConfigurationFragment.ALL_GROUPS_SENTINEL_ID }
                if (all >= 0) fragment.groupPager.setCurrentItem(all, false)
                fragment.toolbar.menu.findItem(R.id.action_display_settings).let { fragment.toolbar.menu.performIdentifierAction(it.itemId, 0) }
            }
            awaitReady("display-panel") {
                val fragment = host.supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ConfigurationFragment
                host.findViewById<View>(R.id.node_display_panel)?.visibility == View.VISIBLE &&
                    fragment?.adapter?.groupFragments?.get(ConfigurationFragment.ALL_GROUPS_SENTINEL_ID)?.adapter?.itemCount == 12
            }
            captureScreen("02-nodes")

            instrumentation.runOnMainSync { host.findViewById<RadioGroup>(R.id.columnCountGroup).check(R.id.radioMulti) }
            awaitReady("three-columns") {
                val fragment = host.supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ConfigurationFragment
                val hasAnySpan3 = fragment?.adapter?.groupFragments?.values?.any { (it.layoutManager as? GridLayoutManager)?.spanCount == 3 } == true
                val allGroupFrag = fragment?.adapter?.groupFragments?.get(ConfigurationFragment.ALL_GROUPS_SENTINEL_ID)
                val allGroupSpan3 = (allGroupFrag?.layoutManager as? GridLayoutManager)?.spanCount == 3
                val list = allGroupFrag?.configurationListView
                val firstProfileName = list?.getChildAt(0)?.findViewById<TextView>(R.id.profile_name)?.text?.toString()
                hasAnySpan3 && allGroupSpan3 && !firstProfileName.isNullOrBlank()
            }
            idle()
            instrumentation.runOnMainSync {
                val fragment = host.supportFragmentManager.findFragmentById(R.id.fragment_holder) as ConfigurationFragment
                val list = fragment.getCurrentGroupFragment()!!.configurationListView
                val name = list.getChildAt(0).findViewById<TextView>(R.id.profile_name)
                assertTrue("Three-column names need readable width", name.width >= (48 * context.resources.displayMetrics.density).toInt())
            }
            captureScreen("02b-nodes-three-columns")

            // UI 全面重设计批次 3：单列密集列表——平铺行、测速结果标「上次」、选中用形状表达。
            instrumentation.runOnMainSync { host.findViewById<RadioGroup>(R.id.columnCountGroup).check(R.id.radioSingle) }
            awaitReady("dense-list") {
                val fragment = host.supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ConfigurationFragment
                val list = fragment?.getCurrentGroupFragment()?.configurationListView
                list != null && list.layoutManager !is GridLayoutManager && list.childCount > 0 &&
                    list.getChildAt(0).findViewById<TextView>(R.id.profile_status)?.text?.isNotBlank() == true
            }
            instrumentation.runOnMainSync {
                val fragment = host.supportFragmentManager.findFragmentById(R.id.fragment_holder) as ConfigurationFragment
                val list = fragment.getCurrentGroupFragment()!!.configurationListView
                val row = list.getChildAt(0)
                val status = row.findViewById<TextView>(R.id.profile_status).text.toString()
                assertTrue("Latency must be labelled as a past result: $status", status.startsWith(context.getString(R.string.node_last_test_ms, 0).substringBefore("0")))
                val card = row as com.google.android.material.card.MaterialCardView
                assertEquals(0, card.strokeWidth)
                val touch = (48 * context.resources.displayMetrics.density).toInt()
                assertTrue("Dense row keeps a 48dp touch target", row.height >= touch)
                val name = row.findViewById<TextView>(R.id.profile_name)
                assertEquals(Int.MAX_VALUE, name.maxLines)
            }
            captureScreen("02c-nodes-dense-list")

            instrumentation.runOnMainSync {
                host.findViewById<RadioGroup>(R.id.columnCountGroup).check(R.id.radioDouble)
                host.binding.bottomNav.selectedItemId = R.id.nav_subscriptions
            }
            awaitReady("subscriptions") { host.findViewById<TextView>(R.id.subscriptions_summary)?.text?.contains("12") == true }
            // D10c 已移除长按多选：「更新选中」在未选择时保持禁用
            instrumentation.runOnMainSync {
                assertFalse(host.findViewById<View>(R.id.subscriptions_update_selected).isEnabled)
                assertEquals(
                    context.getString(R.string.minimal_update_selected, 0),
                    host.findViewById<TextView>(R.id.subscriptions_update_selected).text.toString(),
                )
            }
            instrumentation.runOnMainSync {
                val list = host.findViewById<RecyclerView>(R.id.group_list)
                val texts = (0 until list.childCount).mapNotNull { list.getChildAt(it).findViewById<TextView>(R.id.group_result) }
                    .filter { it.visibility == View.VISIBLE }.map { it.text.toString() }
                val expected = context.getString(R.string.subscription_row_failed_kept,
                    io.nekohasekai.sagernet.group.SubscriptionUpdateHistory.reasonText(context,
                        io.nekohasekai.sagernet.group.SubscriptionFailureReason.NETWORK_TIMEOUT), 2)
                assertTrue("Failed subscription must say existing nodes were kept: $texts", texts.contains(expected))
            }
            captureScreen("03-subscriptions")

            // UI 全面重设计：规则是一级栏，点按后显示规则页且高亮「规则」。
            instrumentation.runOnMainSync { host.binding.bottomNav.selectedItemId = R.id.nav_rules }
            awaitReady("rules") {
                val fragment = host.supportFragmentManager.findFragmentById(R.id.fragment_holder) as? io.nekohasekai.sagernet.ui.RouteFragment
                fragment?.isToolbarInitialized == true && host.binding.bottomNav.menu.findItem(R.id.nav_rules).isChecked
            }
            instrumentation.runOnMainSync {
                val fragment = host.supportFragmentManager.findFragmentById(R.id.fragment_holder) as io.nekohasekai.sagernet.ui.RouteFragment
                assertNull("Top-level rules page must not show a back arrow", fragment.toolbar.navigationIcon)
                // UI 全面重设计批次 5：页头给出规则数／已启用与生效时机；有规则时首行带优先级 #1。
                val adapter = fragment.ruleAdapter
                val header = adapter.onCreateViewHolder(fragment.ruleListView, adapter.getItemViewType(0))
                adapter.onBindViewHolder(header, 0)
                val total = adapter.ruleList.size
                val enabled = adapter.ruleList.count { it.enabled }
                assertEquals(context.getString(R.string.route_summary_counts, total, enabled),
                    header.itemView.findViewById<TextView>(R.id.route_summary).text.toString())
                if (total > 0) {
                    val row = adapter.onCreateViewHolder(fragment.ruleListView, adapter.getItemViewType(1))
                    adapter.onBindViewHolder(row, 1)
                    assertEquals("#1", row.itemView.findViewById<TextView>(R.id.route_priority).text.toString())
                }
                assertNotNull(fragment.toolbar.menu.findItem(R.id.action_search_rules))
            }
            captureScreen("03b-rules")

            // preview.6 复审 P3-7：删除一条规则 → 输入不匹配的过滤词 → 撤销；过滤中不得按全局下标插入（否则
            // RecyclerView 不一致崩溃）。直接调用适配器的删除/撤销（不经提示条，不提交数据库），不依赖滑删手势。
            var rulesBefore = 0
            instrumentation.runOnMainSync {
                val fragment = host.supportFragmentManager.findFragmentById(R.id.fragment_holder) as io.nekohasekai.sagernet.ui.RouteFragment
                rulesBefore = fragment.ruleAdapter.ruleList.size
            }
            if (rulesBefore > 0) {
                instrumentation.runOnMainSync {
                    val fragment = host.supportFragmentManager.findFragmentById(R.id.fragment_holder) as io.nekohasekai.sagernet.ui.RouteFragment
                    val adapter = fragment.ruleAdapter
                    val removed = adapter.ruleList[0]
                    adapter.remove(1)
                    adapter.setQuery("zz-no-such-rule-p37")
                    adapter.undo(listOf(1 to removed))
                }
                awaitFrameRendered("rules-undo-filtered")
                instrumentation.runOnMainSync {
                    val fragment = host.supportFragmentManager.findFragmentById(R.id.fragment_holder) as io.nekohasekai.sagernet.ui.RouteFragment
                    val adapter = fragment.ruleAdapter
                    assertEquals(rulesBefore, adapter.ruleList.size)
                    assertEquals("Filtered list shows only the header", 1, adapter.itemCount)
                    assertEquals(adapter.itemCount, fragment.ruleListView.adapter!!.itemCount)
                    adapter.setQuery("")
                }
                awaitFrameRendered("rules-undo-cleared")
                instrumentation.runOnMainSync {
                    val fragment = host.supportFragmentManager.findFragmentById(R.id.fragment_holder) as io.nekohasekai.sagernet.ui.RouteFragment
                    val adapter = fragment.ruleAdapter
                    assertEquals(rulesBefore + 1, adapter.itemCount)
                    val header = adapter.onCreateViewHolder(fragment.ruleListView, adapter.getItemViewType(0))
                    adapter.onBindViewHolder(header, 0)
                    assertEquals(context.getString(R.string.route_summary_counts, rulesBefore, adapter.ruleList.count { it.enabled }),
                        header.itemView.findViewById<TextView>(R.id.route_summary).text.toString())
                }
            }

            instrumentation.runOnMainSync { host.binding.bottomNav.selectedItemId = R.id.nav_settings }
            awaitReady("settings") {
                val fragment = host.supportFragmentManager.findFragmentById(R.id.fragment_holder) as? SettingsFragment
                fragment?.toolbar?.title?.toString() == context.getString(R.string.settings) &&
                    host.findViewById<View>(R.id.settings_dns)?.isShown == true &&
                    host.findViewById<View>(R.id.settings_network)?.isShown == true
            }
            // UI 全面重设计批次 6：设置首页顶部诊断分层卡，四层都有文字（读不到时为「未知」而非空白）。
            instrumentation.runOnMainSync {
                assertTrue(host.findViewById<View>(R.id.diag_card).isShown)
                for (id in listOf(R.id.diag_root, R.id.diag_module, R.id.diag_service, R.id.diag_config)) {
                    assertTrue("Diagnostics line $id must not be blank", host.findViewById<TextView>(id).text.isNotBlank())
                }
            }
            captureScreen("04-settings")

            instrumentation.runOnMainSync {
                assertTrue(host.binding.bottomNav.menu.findItem(R.id.nav_settings).isChecked)
                assertTrue(host.binding.fragmentHolder.bottom <= host.binding.bottomNav.top)
            }

            // preview.6 复审 P3-1：设置搜索命中「路由」首页行（HomeTarget.ROUTE）→ 进入规则栏且底栏高亮「规则」。
            // 用「路由」而非「规则」：「规则」还命中多条偏好项，标题优先排序下路由行位置不稳定；按标题定位结果行。
            instrumentation.runOnMainSync {
                host.findViewById<android.widget.EditText>(R.id.home_search_input).setText(context.getString(R.string.menu_route))
            }
            awaitReady("settings-search-route") {
                val list = host.findViewById<RecyclerView>(R.id.home_search_results)
                list?.isShown == true && (0 until list.childCount).any {
                    list.getChildAt(it).findViewById<TextView>(R.id.search_item_title)?.text?.toString() == context.getString(R.string.menu_route)
                }
            }
            instrumentation.runOnMainSync {
                val list = host.findViewById<RecyclerView>(R.id.home_search_results)
                (0 until list.childCount).map { list.getChildAt(it) }.first {
                    it.findViewById<TextView>(R.id.search_item_title)?.text?.toString() == context.getString(R.string.menu_route)
                }.performClick()
            }
            awaitReady("settings-search-opens-rules") {
                val fragment = host.supportFragmentManager.findFragmentById(R.id.fragment_holder) as? io.nekohasekai.sagernet.ui.RouteFragment
                fragment?.isToolbarInitialized == true && host.binding.bottomNav.menu.findItem(R.id.nav_rules).isChecked
            }
            instrumentation.runOnMainSync {
                assertTrue(host.supportFragmentManager.findFragmentById(R.id.fragment_holder) is io.nekohasekai.sagernet.ui.RouteFragment)
                assertTrue(host.binding.bottomNav.menu.findItem(R.id.nav_rules).isChecked)
                assertFalse(host.binding.bottomNav.menu.findItem(R.id.nav_settings).isChecked)
            }

            // 批 C-1：日志页筛选条（全部/ERROR/WARN/INFO）+ 搜索/暂停/复制菜单项；点 WARN 后文本变化，清除后恢复。
            // 走公开路由 displayFragmentWithId(R.id.nav_logcat)，与底栏旧路由一致，release 通道保留该方法。
            instrumentation.runOnMainSync { assertTrue(host.displayFragmentWithId(R.id.nav_logcat)) }
            awaitReady("logcat-filter-bar") {
                val fragment = host.supportFragmentManager.findFragmentById(R.id.fragment_holder) as? io.nekohasekai.sagernet.ui.LogcatFragment
                fragment?.isToolbarInitialized == true &&
                    host.findViewById<View>(R.id.logcat_filter_bar)?.isShown == true &&
                    host.findViewById<TextView>(R.id.textview)?.text?.isNotEmpty() == true
            }
            var beforeFilter = ""
            instrumentation.runOnMainSync {
                val fragment = host.supportFragmentManager.findFragmentById(R.id.fragment_holder) as? io.nekohasekai.sagernet.ui.LogcatFragment
                assertNotNull(fragment)
                val group = host.findViewById<com.google.android.material.button.MaterialButtonToggleGroup>(R.id.logcat_filter_group)
                assertNotNull(group)
                for (id in listOf(R.id.logcat_filter_all, R.id.logcat_filter_error, R.id.logcat_filter_warn, R.id.logcat_filter_info)) {
                    assertNotNull("missing filter button $id", host.findViewById<View>(id))
                }
                assertEquals(R.id.logcat_filter_all, group.checkedButtonId)
                val toolbar = host.findViewById<androidx.appcompat.widget.Toolbar>(R.id.toolbar)
                assertNotNull("missing logcat toolbar", toolbar)
                for (menuId in listOf(R.id.action_search_logcat, R.id.action_pause_logcat, R.id.action_copy_logcat)) {
                    assertNotNull("missing logcat menu item $menuId", toolbar.menu.findItem(menuId))
                }
                assertNotNull("missing legacy logcat menu items", toolbar.menu.findItem(R.id.action_refresh))
                assertNotNull(toolbar.menu.findItem(R.id.action_send_logcat))
                assertNotNull(toolbar.menu.findItem(R.id.action_clear_logcat))
                beforeFilter = host.findViewById<TextView>(R.id.textview).text.toString()
                assertTrue(beforeFilter.isNotEmpty())
                host.findViewById<View>(R.id.logcat_filter_warn).performClick()
            }
            awaitReady("logcat-filter-warn") {
                val group = host.findViewById<com.google.android.material.button.MaterialButtonToggleGroup>(R.id.logcat_filter_group)
                val clear = host.findViewById<View>(R.id.logcat_filter_clear)
                val status = host.findViewById<TextView>(R.id.logcat_filter_status)
                val text = host.findViewById<TextView>(R.id.textview)?.text?.toString()
                group?.checkedButtonId == R.id.logcat_filter_warn &&
                    clear?.visibility == View.VISIBLE && status?.visibility == View.VISIBLE &&
                    text != null && text != beforeFilter
            }
            captureScreen("logcat-filter")
            instrumentation.runOnMainSync {
                host.findViewById<View>(R.id.logcat_filter_clear).performClick()
            }
            awaitReady("logcat-filter-cleared") {
                val group = host.findViewById<com.google.android.material.button.MaterialButtonToggleGroup>(R.id.logcat_filter_group)
                val clear = host.findViewById<View>(R.id.logcat_filter_clear)
                val status = host.findViewById<TextView>(R.id.logcat_filter_status)
                val text = host.findViewById<TextView>(R.id.textview)?.text?.toString()
                group?.checkedButtonId == R.id.logcat_filter_all &&
                    clear?.visibility != View.VISIBLE && status?.visibility != View.VISIBLE &&
                    text == beforeFilter
            }

            // 批 C-2：设置搜索命中词着色（标题为 Spanned 且含 ForegroundColorSpan，文本内容不变）；
            // 点击结果进入子页后目标行出现 1.8s 圆角描边（foreground 为 GradientDrawable），到期清除，且不触发该项点击。
            instrumentation.runOnMainSync { assertTrue(host.displayFragmentWithId(R.id.nav_settings)) }
            awaitReady("settings-home-for-search") {
                val fragment = host.supportFragmentManager.findFragmentById(R.id.fragment_holder) as? SettingsFragment
                fragment?.isToolbarInitialized == true && host.findViewById<View>(R.id.settings_dns)?.isShown == true
            }
            instrumentation.runOnMainSync {
                host.findViewById<android.widget.EditText>(R.id.home_search_input).setText("MTU")
            }
            awaitReady("settings-search-highlight-title") {
                val list = host.findViewById<RecyclerView>(R.id.home_search_results)
                if (list?.isShown != true || list.childCount == 0) return@awaitReady false
                val title = list.getChildAt(0).findViewById<TextView>(R.id.search_item_title)?.text
                title is android.text.Spanned && title.toString() == "MTU" &&
                    title.getSpans(0, title.length, android.text.style.ForegroundColorSpan::class.java).isNotEmpty()
            }
            instrumentation.runOnMainSync {
                val list = host.findViewById<RecyclerView>(R.id.home_search_results)
                list.getChildAt(0).performClick()
            }
            awaitReady("settings-search-highlight-outline") {
                val landing = host.supportFragmentManager.findFragmentById(R.id.fragment_holder) as? SettingsFragment
                val page = landing?.childFragmentManager?.findFragmentById(R.id.settings) as? SettingsPreferenceFragment
                val listView = page?.listView ?: return@awaitReady false
                val adapter = listView.adapter as? androidx.preference.PreferenceGroupAdapter ?: return@awaitReady false
                val position = adapter.getPreferenceAdapterPosition("mtu")
                if (position < 0) return@awaitReady false
                val itemView = listView.findViewHolderForAdapterPosition(position)?.itemView
                itemView?.foreground is android.graphics.drawable.GradientDrawable
            }
            captureScreen("settings-search-highlight")
            awaitReady("settings-search-highlight-cleared") {
                val landing = host.supportFragmentManager.findFragmentById(R.id.fragment_holder) as? SettingsFragment
                val page = landing?.childFragmentManager?.findFragmentById(R.id.settings) as? SettingsPreferenceFragment
                val listView = page?.listView ?: return@awaitReady false
                val adapter = listView.adapter as? androidx.preference.PreferenceGroupAdapter ?: return@awaitReady false
                val position = adapter.getPreferenceAdapterPosition("mtu")
                if (position < 0) return@awaitReady false
                val itemView = listView.findViewHolderForAdapterPosition(position)?.itemView ?: return@awaitReady true
                itemView.foreground !is android.graphics.drawable.GradientDrawable
            }
            instrumentation.runOnMainSync {
                // 描边只是视觉提示：仍停留在设置子页，没有触发目标项点击跳走。
                val landing = host.supportFragmentManager.findFragmentById(R.id.fragment_holder)
                assertTrue(landing is SettingsFragment)
                val page = landing!!.childFragmentManager.findFragmentById(R.id.settings) as? SettingsPreferenceFragment
                assertNotNull("settings subpage should stay open after highlight", page)
            }
        } finally {
            activity?.let { host -> instrumentation.runOnMainSync { host.finish() } }
            ids.forEach { id -> runBlocking {
                GroupManager.deleteGroup(id)
                io.nekohasekai.sagernet.group.SubscriptionUpdateHistory.delete(id)
            } }
            DataStore.selectedProxy = oldSelected; DataStore.selectedGroup = oldGroup
            DataStore.groupLayoutMode = oldLayout; DataStore.nodeColumnCount = oldColumns
            DataStore.showSubscriptionInfoCard = oldInfo
        }
    }
}
