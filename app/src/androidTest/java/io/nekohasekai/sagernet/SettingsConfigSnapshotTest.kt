package io.nekohasekai.sagernet

import androidx.test.platform.app.InstrumentationRegistry
import io.nekohasekai.sagernet.database.BackupRestore
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.database.preference.PublicDatabase
import io.nekohasekai.sagernet.fmt.buildConfig
import io.nekohasekai.sagernet.fmt.socks.SOCKSBean
import java.io.File
import org.junit.Test

/** Run the same fixture against the baseline and candidate; compare raw exported bytes, not parsed JSON. */
class SettingsConfigSnapshotTest {
    @Test fun writesRetainedSettingConfigFixtures() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val outputRoot = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")?.let(::File)
            ?: context.externalMediaDirs.firstOrNull()?.resolve("additional_test_output") ?: context.filesDir
        val output = outputRoot.resolve("settings-config").apply { mkdirs() }
        val settings = PublicDatabase.kvPairDao.all()
        val rules = SagerDatabase.rulesDao.allRules()
        val bean = SOCKSBean().apply {
            initializeDefaultValues()
            name = "settings-fixture"
            serverAddress = "192.0.2.9"
            serverPort = 1080
        }
        val proxy = ProxyEntity(id = 98001, groupId = 98002).putBean(bean)
        try {
            BackupRestore.apply(BackupRestore.Plan(null, null, emptyList(), emptyList()), false, true, true)
            DataStore.serviceMode = Key.MODE_ROOT
            for (variant in 0..3) {
                DataStore.bypassLan = variant and 1 != 0
                DataStore.bypassLanInCore = variant and 2 != 0
                DataStore.strictRoute = variant and 1 == 0
                DataStore.mtu = listOf(1400, 1450, 1500, 9000)[variant]
                DataStore.disableMixedInbound = variant == 2
                DataStore.enableDnsRouting = variant != 1
                DataStore.enableFakeDns = variant and 1 != 0
                DataStore.remoteDns = "https://remote-$variant.example.invalid/dns-query"
                DataStore.directDns = "https://direct-$variant.example.invalid/dns-query"
                DataStore.resolveDestination = variant >= 2
                DataStore.concurrentDial = variant >= 2
                DataStore.enableTLSFragment = variant != 0
                DataStore.fragmentLength = "100-200"
                DataStore.globalCustomConfig = ""
                output.resolve("config-$variant.json").writeText(buildConfig(proxy, forExport = true).config)
            }
        } finally {
            BackupRestore.apply(BackupRestore.Plan(null, null, rules, settings), false, true, true)
        }
    }
}
