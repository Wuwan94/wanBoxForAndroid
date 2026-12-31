// @author 雾晚
package io.nekohasekai.sagernet.ui

import io.nekohasekai.sagernet.ui.DangerConfirm.dangerContent
import android.app.Activity
import android.content.DialogInterface
import android.content.Intent
import android.os.Bundle
import android.os.Parcelable
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.component1
import androidx.activity.result.component2
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.LayoutRes
import androidx.appcompat.app.AlertDialog
import androidx.preference.EditTextPreference
import androidx.preference.Preference
import androidx.preference.PreferenceDataStore
import androidx.preference.PreferenceFragmentCompat
import com.github.shadowsocks.plugin.Empty
import com.github.shadowsocks.plugin.fragment.AlertDialogFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.Key
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.ProfileManager
import io.nekohasekai.sagernet.database.RuleEntity
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.database.preference.OnPreferenceDataStoreChangeListener
import io.nekohasekai.sagernet.ktx.Logs
import io.nekohasekai.sagernet.ktx.app
import io.nekohasekai.sagernet.ktx.onMainDispatcher
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import io.nekohasekai.sagernet.utils.PackageCache
import io.nekohasekai.sagernet.widget.AppListPreference
import io.nekohasekai.sagernet.widget.OutboundPreference
import kotlinx.parcelize.Parcelize
import moe.matsuri.nb4a.ui.EditConfigPreference
import io.nekohasekai.sagernet.route.RouteRuleEditor
import io.nekohasekai.sagernet.ui.route.RouteRulePreferences
import java.util.concurrent.atomic.AtomicBoolean
import io.nekohasekai.sagernet.core.CoreRuntime

@Suppress("UNCHECKED_CAST")
class RouteSettingsActivity(
    @LayoutRes resId: Int = R.layout.layout_settings_activity,
) : ThemedActivity(resId),
    OnPreferenceDataStoreChangeListener {

    private var unsavedChangesCallback: OnBackPressedCallback? = null

    fun init(packageName: String?) {
        RuleEntity().apply {
            if (!packageName.isNullOrBlank()) {
                packages = setOf(packageName)
                name = app.getString(R.string.route_for, PackageCache.loadLabel(packageName))
            }
        }.init()
    }

    fun RuleEntity.init() {
        DataStore.routeName = name
        DataStore.serverConfig = config
        DataStore.routeDomain = domains
        DataStore.routeIP = ip
        DataStore.routePort = port
        DataStore.routeSourcePort = sourcePort
        DataStore.routeNetwork = network
        DataStore.routeSource = source
        DataStore.routeProtocol = protocol
        DataStore.routeRuleset = ruleset
        DataStore.routeOutboundRule = outbound
        DataStore.routeOutbound = when (outbound) {
            0L -> 0
            -1L -> 1
            -2L -> 2
            else -> OutboundPreference.VALUE_SELECT_PROFILE.toInt()
        }
        // N6：组目标默认不启用（0）；用户显式选择后才生效。
        DataStore.routePolicyGroup = policyGroupId ?: 0L
        DataStore.routePackages = packages.joinToString("\n")
    }

    fun RuleEntity.serialize() {
        name = DataStore.routeName
        config = DataStore.serverConfig
        domains = DataStore.routeDomain
        ip = DataStore.routeIP
        port = DataStore.routePort
        sourcePort = DataStore.routeSourcePort
        network = DataStore.routeNetwork
        source = DataStore.routeSource
        protocol = DataStore.routeProtocol
        ruleset = DataStore.routeRuleset
        outbound = when (DataStore.routeOutbound) {
            0 -> 0L
            1 -> -1L
            2 -> -2L
            else -> DataStore.routeOutboundRule
        }
        // N6：组目标默认不启用（0）；用户显式选择后才生效，与节点出站正交。
        policyGroupId = DataStore.routePolicyGroup.takeIf { it > 0L }
        packages = DataStore.routePackages.split("\n").filter { it.isNotBlank() }.toSet()

        if (DataStore.editingId == 0L) {
            enabled = true
        }
    }

    private lateinit var editConfigPreference: EditConfigPreference
    private var rulePreferences: RouteRulePreferences? = null
    private val saving = AtomicBoolean(false)

    fun needSave(): Boolean {
        return DataStore.dirty
    }

    fun PreferenceFragmentCompat.createPreferences(
        savedInstanceState: Bundle?,
        rootKey: String?,
    ) {
        addPreferencesFromResource(R.xml.route_preferences)

        editConfigPreference = findPreference(Key.SERVER_CONFIG)!!
        rulePreferences = RouteRulePreferences(this).also { it.bind() }
    }

    override fun onResume() {
        super.onResume()
        syncUnsavedChangesBackCallback()

        if (::editConfigPreference.isInitialized) {
            editConfigPreference.notifyChanged()
            rulePreferences?.refresh()
            if (::policyGroup.isInitialized) refreshPolicyGroupSummary()
        }
    }

    val selectProfileForAdd = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { (resultCode, data) ->
        if (resultCode == Activity.RESULT_OK) lifecycleScope.launch(Dispatchers.Default) {
            val profile = ProfileManager.getProfile(
                data!!.getLongExtra(
                    ProfileSelectActivity.EXTRA_PROFILE_ID, 0
                )
            ) ?: return@launch
            DataStore.routeOutboundRule = profile.id
            onMainDispatcher {
                outbound.value = OutboundPreference.VALUE_SELECT_PROFILE
            }
        }
    }

    val selectAppList = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { (_, _) ->
        apps.postUpdate()
    }

    lateinit var outbound: OutboundPreference
    lateinit var apps: AppListPreference
    lateinit var policyGroup: Preference

    /** 编辑态策略组目标的摘要：组名，未指定时显示未设置。 */
    fun refreshPolicyGroupSummary() {
        lifecycleScope.launch(Dispatchers.Default) {
            val groupId = DataStore.routePolicyGroup
            val name = if (groupId > 0) SagerDatabase.groupDao.getById(groupId)?.displayName() else null
            onMainDispatcher {
                if (::policyGroup.isInitialized) {
                    policyGroup.summary = name ?: getString(R.string.route_policy_group_not_set)
                }
            }
        }
    }

    /** N6：策略组选择器（组列表 + 清除项）；只写编辑态，不直接改规则。 */
    fun showPolicyGroupPicker() {
        lifecycleScope.launch(Dispatchers.Default) {
            val groups = SagerDatabase.groupDao.allGroups()
            onMainDispatcher {
                val names = (groups.map { it.displayName() } + getString(R.string.route_policy_group_none))
                    .toTypedArray()
                MaterialAlertDialogBuilder(this@RouteSettingsActivity)
                    .setTitle(R.string.route_policy_group_pick)
                    .setItems(names) { _, which ->
                        val selected = groups.getOrNull(which)
                        DataStore.routePolicyGroup = selected?.id ?: 0L
                        DataStore.dirty = true
                        policyGroup.summary = selected?.displayName()
                            ?: getString(R.string.route_policy_group_not_set)
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
            }
        }
    }

    fun PreferenceFragmentCompat.viewCreated(view: View, savedInstanceState: Bundle?) {
        outbound = findPreference(Key.ROUTE_OUTBOUND)!!
        apps = findPreference(Key.ROUTE_PACKAGES)!!
        policyGroup = findPreference(Key.ROUTE_POLICY_GROUP)!!
        refreshPolicyGroupSummary()

        policyGroup.setOnPreferenceClickListener {
            showPolicyGroupPicker()
            true
        }

        outbound.setOnPreferenceChangeListener { _, newValue ->
            if (newValue.toString() == OutboundPreference.VALUE_SELECT_PROFILE) {
                selectProfileForAdd.launch(
                    Intent(
                        this@RouteSettingsActivity, ProfileSelectActivity::class.java
                    ).apply {
                        ProfileManager.getProfile(DataStore.routeOutboundRule)?.let {
                            putExtra(ProfileSelectActivity.EXTRA_SELECTED, it)
                        }
                    }
                )
                false
            } else {
                true
            }
        }

        apps.setOnPreferenceClickListener {
            selectAppList.launch(
                Intent(
                    this@RouteSettingsActivity, AppListActivity::class.java
                )
            )
            true
        }
    }

    fun displayPreferenceDialog(preference: Preference): Boolean {
        return false
    }

    class UnsavedChangesDialogFragment : AlertDialogFragment<Empty, Empty>() {
        override fun AlertDialog.Builder.prepare(listener: DialogInterface.OnClickListener) {
            setTitle(R.string.unsaved_changes_prompt)
            setPositiveButton(R.string.yes) { _, _ ->
                SagerNet.application.applicationScope.launch(Dispatchers.Default) {
                    (requireActivity() as RouteSettingsActivity).saveAndExit()
                }
            }
            setNegativeButton(R.string.no) { _, _ ->
                requireActivity().finish()
            }
            setNeutralButton(android.R.string.cancel, null)
        }
    }

    @Parcelize
    data class ProfileIdArg(val ruleId: Long) : Parcelable
    class DeleteConfirmationDialogFragment : AlertDialogFragment<ProfileIdArg, Empty>() {
        override fun AlertDialog.Builder.prepare(listener: DialogInterface.OnClickListener) {
            dangerContent(
                getString(R.string.danger_delete_rule_title),
                getString(R.string.danger_delete_rule_message),
                R.string.delete,
            ) {
                SagerNet.application.applicationScope.launch(Dispatchers.Default) {
                    ProfileManager.deleteRule(arg.ruleId)
                    runCatching { SagerNet.restartService() }
                }
                requireActivity().finish()
            }
        }
    }

    companion object {
        const val EXTRA_ROUTE_ID = "id"
        const val EXTRA_PACKAGE_NAME = "pkg"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        unsavedChangesCallback = object : OnBackPressedCallback(false) {
            override fun handleOnBackPressed() {
                UnsavedChangesDialogFragment().apply { key() }
                    .show(supportFragmentManager, null)
            }
        }.also { onBackPressedDispatcher.addCallback(this, it) }
        syncUnsavedChangesBackCallback()
        setSupportActionBar(findViewById(R.id.toolbar))
        supportActionBar?.apply {
            setTitle(R.string.cag_route)
            setDisplayHomeAsUpEnabled(true)
            setHomeAsUpIndicator(R.drawable.ic_navigation_close)
        }

        if (savedInstanceState == null) {
            val editingId = intent.getLongExtra(EXTRA_ROUTE_ID, 0L)
            DataStore.editingId = editingId
            lifecycleScope.launch(Dispatchers.Default) {
                if (editingId == 0L) {
                    init(intent.getStringExtra(EXTRA_PACKAGE_NAME))
                } else {
                    val ruleEntity = SagerDatabase.rulesDao.getById(editingId)
                    if (ruleEntity == null) {
                        onMainDispatcher {
                            finish()
                        }
                        return@launch
                    }
                    ruleEntity.init()
                }

                onMainDispatcher {
                    supportFragmentManager.beginTransaction()
                        .replace(R.id.settings, MyPreferenceFragmentCompat())
                        .commit()

                    DataStore.dirty = false
                    syncUnsavedChangesBackCallback()
                    DataStore.profileCacheStore.registerChangeListener(this@RouteSettingsActivity)
                }
            }


        }
        else {
            // @author 雾晚: restored Preference edits must still participate in unsaved-change protection.
            DataStore.profileCacheStore.registerChangeListener(this)
        }

    }

    suspend fun saveAndExit(allowCatchAll: Boolean = false) {
        if (!saving.compareAndSet(false, true)) return
        try {

        if (!needSave()) {
            onMainDispatcher {
                MaterialAlertDialogBuilder(this@RouteSettingsActivity).setTitle(R.string.empty_route)
                    .setMessage(R.string.empty_route_notice)
                    .setPositiveButton(android.R.string.ok, null)
                    .show()
            }
            return
        }

        // @author 雾晚: validate a copy; a rejected edit must never mutate the stored rule.
        val editingId = DataStore.editingId
        val candidate = (if (editingId == 0L) RuleEntity() else SagerDatabase.rulesDao.getById(editingId)?.copy())
            ?: return
        candidate.serialize()
        if (candidate.packages.isNotEmpty() && DataStore.serviceMode != Key.MODE_ROOT) {
            onMainDispatcher { MaterialAlertDialogBuilder(this@RouteSettingsActivity).setTitle(R.string.rr_invalid)
                .setMessage(R.string.rr_apps_modes).setPositiveButton(android.R.string.ok, null).show() }
            return
        }
        val problems = RouteRuleEditor.problems(candidate)
        val errors = problems.filterNot { it.error == RouteRuleEditor.Error.EMPTY }
        if (errors.isNotEmpty()) {
            onMainDispatcher {
                val messages = errors.joinToString("\n") { problem ->
                    val reason = when (problem.error) {
                        RouteRuleEditor.Error.JSON -> R.string.rr_json_error
                        RouteRuleEditor.Error.UNSUPPORTED -> R.string.rr_unsupported_error
                        RouteRuleEditor.Error.ACTION_OPTIONS -> R.string.rr_action_error
                        else -> R.string.rr_value_error
                    }
                    getString(R.string.rr_problem, problem.field, getString(reason))
                }
                MaterialAlertDialogBuilder(this@RouteSettingsActivity).setTitle(R.string.rr_invalid)
                    .setMessage(messages).setPositiveButton(android.R.string.ok, null).show()
            }
            return
        }
        if (!allowCatchAll && problems.any { it.error == RouteRuleEditor.Error.EMPTY }) {
            onMainDispatcher {
                MaterialAlertDialogBuilder(this@RouteSettingsActivity).setTitle(R.string.rr_invalid)
                    .setMessage(R.string.rr_empty).setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(R.string.yes) { _, _ -> SagerNet.application.applicationScope.launch(Dispatchers.Default) { saveAndExit(true) } }.show()
            }
            return
        }
        if (candidate.outbound > 0 && RouteRuleEditor.needsOutbound(candidate.config, candidate.outbound) &&
            ProfileManager.getProfile(candidate.outbound) == null) {
            onMainDispatcher { MaterialAlertDialogBuilder(this@RouteSettingsActivity).setTitle(R.string.rr_invalid)
                .setMessage(R.string.rr_value_error).setPositiveButton(android.R.string.ok, null).show() }
            return
        }
        // N6：节点与组目标互斥，拒绝保存并定位到目标字段。
        if (io.nekohasekai.sagernet.route.RouteGroupTarget.mutualExclusionViolation(candidate)) {
            onMainDispatcher {
                (supportFragmentManager.findFragmentById(R.id.settings) as? MyPreferenceFragmentCompat)
                    ?.scrollToPreference(Key.ROUTE_POLICY_GROUP)
                MaterialAlertDialogBuilder(this@RouteSettingsActivity).setTitle(R.string.rr_invalid)
                    .setMessage(R.string.route_policy_group_conflict)
                    .setPositiveButton(android.R.string.ok, null).show()
            }
            return
        }
        // N6：无法确认插入位置（多条件/logical/invert，或自定义配置可能改写 route.rules）
        // 时交给 JSON 编辑器，表单拒绝保存。
        if (candidate.policyGroupId != null) {
            val hasCustomConfig = DataStore.globalCustomConfig.isNotBlank() ||
                runCatching {
                    ProfileManager.getProfile(DataStore.selectedProxy)?.requireBean()?.customConfigJson
                }.getOrNull()?.isNotBlank() == true
            if (!io.nekohasekai.sagernet.route.RouteGroupTarget.canUseForm(candidate, hasCustomConfig)) {
                onMainDispatcher {
                    MaterialAlertDialogBuilder(this@RouteSettingsActivity).setTitle(R.string.rr_invalid)
                        .setMessage(R.string.route_policy_group_json_editor)
                        .setPositiveButton(android.R.string.ok, null).show()
                }
                return
            }
            if (SagerDatabase.groupDao.getById(candidate.policyGroupId!!) == null) {
                onMainDispatcher {
                    MaterialAlertDialogBuilder(this@RouteSettingsActivity).setTitle(R.string.rr_invalid)
                        .setMessage(R.string.route_policy_group_missing)
                        .setPositiveButton(android.R.string.ok, null).show()
                }
                return
            }
        }
        try {
            // Constructor + close only: actual pinned core schema/Go RE2 validation, no Start(),
            // TUN creation, DNS downloads or change to the running proxy instance.
            // @author 雾晚 (B 路线): 本地 schema/RE2 校验依赖内嵌核心，瘦版交给模块侧 --check。
            if (CoreRuntime.available) {
                libcore.Libcore.newTestSingBoxInstance(RouteRuleEditor.validationConfig(candidate), null).close()
            }
        } catch (e: Exception) {
            onMainDispatcher { MaterialAlertDialogBuilder(this@RouteSettingsActivity).setTitle(R.string.rr_invalid)
                .setMessage(getString(R.string.rr_core_error, e.message.orEmpty()))
                .setPositiveButton(android.R.string.ok, null).show() }
            return
        }
        if (editingId == 0L) {
            if (intent.hasExtra(EXTRA_PACKAGE_NAME)) {
                setResult(RESULT_OK, Intent())
            }

            ProfileManager.createRule(candidate)
        } else {
            val entity = SagerDatabase.rulesDao.getById(DataStore.editingId)
            if (entity == null) {
                finish()
                return
            }
            ProfileManager.updateRule(candidate)
        }
        // @author 雾晚: rebuild routing/DNS, including when the selected group is a selector.
        runCatching { SagerNet.restartService() }.onFailure {
            onMainDispatcher { Toast.makeText(this@RouteSettingsActivity, R.string.rr_reload_error, Toast.LENGTH_LONG).show() }
        }
        onMainDispatcher { finish() }
        } catch (e: Exception) {
            Logs.w(e)
            onMainDispatcher { MaterialAlertDialogBuilder(this@RouteSettingsActivity).setTitle(R.string.rr_invalid)
                .setMessage(R.string.rr_save_error).setPositiveButton(android.R.string.ok, null).show() }
        } finally { saving.set(false) }

    }

    val child by lazy { supportFragmentManager.findFragmentById(R.id.settings) as MyPreferenceFragmentCompat }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.profile_config_menu, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) { onBackPressedDispatcher.onBackPressed(); return true }
        return (supportFragmentManager.findFragmentById(R.id.settings) as? MyPreferenceFragmentCompat)
            ?.onOptionsItemSelected(item) ?: super.onOptionsItemSelected(item)
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackPressedDispatcher.onBackPressed()
        return true
    }

    private fun syncUnsavedChangesBackCallback() {
        unsavedChangesCallback?.isEnabled = needSave()
    }

    override fun onDestroy() {
        DataStore.profileCacheStore.unregisterChangeListener(this)
        super.onDestroy()
    }

    override fun onPreferenceDataStoreChanged(store: PreferenceDataStore, key: String) {
        if (key != Key.PROFILE_DIRTY) {
            DataStore.dirty = true
        }
        syncUnsavedChangesBackCallback()
    }

    class MyPreferenceFragmentCompat : PreferenceFragmentCompat() {

        var activity: RouteSettingsActivity? = null

        override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
            preferenceManager.preferenceDataStore = DataStore.profileCacheStore
            try {
                activity = (requireActivity() as RouteSettingsActivity).apply {
                    createPreferences(savedInstanceState, rootKey)
                }
            } catch (e: Exception) {
                Toast.makeText(
                    SagerNet.application,
                    "Error on createPreferences, please try again.",
                    Toast.LENGTH_SHORT
                ).show()
                Logs.e(e)
            }
        }

        override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
            super.onViewCreated(view, savedInstanceState)

            setDivider(null)
            setDividerHeight(0)

            activity?.apply {
                viewCreated(view, savedInstanceState)
            }
        }

        override fun onOptionsItemSelected(item: MenuItem) = when (item.itemId) {
            R.id.action_delete -> {
                if (DataStore.editingId == 0L) {
                    requireActivity().finish()
                } else {
                    DeleteConfirmationDialogFragment().apply {
                        arg(ProfileIdArg(DataStore.editingId))
                        key()
                    }.show(parentFragmentManager, null)
                }
                true
            }

            R.id.action_apply -> {
                SagerNet.application.applicationScope.launch(Dispatchers.Default) {
                    activity?.saveAndExit()
                }
                true
            }

            else -> false
        }

        override fun onDisplayPreferenceDialog(preference: Preference) {
            activity?.apply {
                if (displayPreferenceDialog(preference)) return
            }
            super.onDisplayPreferenceDialog(preference)
        }

    }

    object PasswordSummaryProvider : Preference.SummaryProvider<EditTextPreference> {

        override fun provideSummary(preference: EditTextPreference): CharSequence {
            val text = preference.text
            return if (text.isNullOrBlank()) {
                preference.context.getString(androidx.preference.R.string.not_set)
            } else {
                "\u2022".repeat(text.length)
            }
        }

    }

}
