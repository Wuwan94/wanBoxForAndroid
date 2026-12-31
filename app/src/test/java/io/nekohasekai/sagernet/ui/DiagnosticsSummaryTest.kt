// @author 雾晚
package io.nekohasekai.sagernet.ui

import io.nekohasekai.sagernet.bg.BaseService.State
import io.nekohasekai.sagernet.ui.DiagnosticsSummary.Detail
import io.nekohasekai.sagernet.ui.DiagnosticsSummary.Kind
import io.nekohasekai.sagernet.ui.DiagnosticsSummary.Level
import org.junit.Assert.assertEquals
import org.junit.Test

/** 批次 6：诊断分层只用已知来源；读不到就是「未知」，不推测「正常」。 */
class DiagnosticsSummaryTest {
    private fun lines(input: OverviewStatus.Input, version: Int = 0) =
        DiagnosticsSummary.resolve(input, version).associateBy { it.kind }

    @Test fun freshInstallWithoutAnyReportIsUnknownNotOk() {
        val l = lines(OverviewStatus.Input(State.Idle))
        assertEquals(Level.UNKNOWN, l[Kind.ROOT]!!.level)
        assertEquals(Level.UNKNOWN, l[Kind.MODULE]!!.level)
        assertEquals(Detail.STOPPED, l[Kind.SERVICE]!!.detail)
        assertEquals(Detail.NOT_RUNNING, l[Kind.CONFIG]!!.detail)
        assertEquals(Level.UNKNOWN, DiagnosticsSummary.worst(l.values.toList()))
    }

    @Test fun healthyRunningModuleIsOkEverywhere() {
        val l = lines(OverviewStatus.Input(State.Connected, modulePhase = "running", moduleHealth = "healthy"), version = 2060)
        assertEquals(listOf(Level.OK, Level.OK, Level.OK, Level.OK), Kind.values().map { l[it]!!.level })
        assertEquals(2060, l[Kind.MODULE]!!.versionCode)
    }

    @Test fun rootDeniedMissingAndMismatchLandOnTheirOwnLayer() {
        assertEquals(Detail.DENIED, lines(OverviewStatus.Input(State.Stopped, moduleError = "root_required"))[Kind.ROOT]!!.detail)
        val missing = lines(OverviewStatus.Input(State.Stopped, moduleError = "module_disabled_or_missing"))
        assertEquals(Detail.MISSING, missing[Kind.MODULE]!!.detail)
        val mismatch = lines(OverviewStatus.Input(State.Stopped, moduleLastReason = "module_bundle_mismatch"), version = 2050)
        assertEquals(Level.ERROR, mismatch[Kind.MODULE]!!.level)
        assertEquals("module_bundle_mismatch", mismatch[Kind.MODULE]!!.code)
    }

    @Test fun unreachableModuleMakesRootAndConfigUnknown() {
        val l = lines(OverviewStatus.Input(State.Connected, moduleHealth = "healthy", commFailures = 3), version = 2060)
        assertEquals(Level.UNKNOWN, l[Kind.ROOT]!!.level)
        assertEquals(Detail.UNREACHABLE, l[Kind.MODULE]!!.detail)
        assertEquals(Level.UNKNOWN, l[Kind.CONFIG]!!.level)
        assertEquals(Level.ERROR, DiagnosticsSummary.worst(l.values.toList()))
    }

    @Test fun failedPhaseAndDegradedAreConfigProblems() {
        val failed = lines(OverviewStatus.Input(State.Stopped, modulePhase = "cleanup_required"), version = 2060)
        assertEquals(Detail.CONFIG_FAILED, failed[Kind.CONFIG]!!.detail)
        assertEquals("cleanup_required", failed[Kind.CONFIG]!!.code)
        val degraded = lines(OverviewStatus.Input(State.Connected, moduleHealth = "degraded"), version = 2060)
        assertEquals(Level.WARN, degraded[Kind.CONFIG]!!.level)
    }
}
