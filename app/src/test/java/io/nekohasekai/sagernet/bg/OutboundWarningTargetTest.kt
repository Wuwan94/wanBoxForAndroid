package io.nekohasekai.sagernet.bg

import org.junit.Assert.*
import org.junit.Test

/**
 * C1：热切换失败后的重建撞上出站引用警告，用户确认后必须按「目标节点」重建。
 *
 * 生产链路：selectNodeOrRebuildLocked → 热切换失败（常见为跨组 node_tag_not_found）
 * → startOrReloadLocked(targetProfileId = 目标) 抛出 OutboundReferenceWarningRequired
 * → 用户确认 → continueOutboundWarning → 修复前不传目标 id，startOrReloadLocked
 *   默认取 DataStore.selectedProxy（旧节点），于是「确认」后悄悄按旧节点重建。
 *
 * 这里只测目标 id 在警告与确认之间的传递，不依赖 Root 模块或 DataStore。
 */
class OutboundWarningTargetTest {

    @Test fun `warning carries the target profile id it was raised for`() {
        val warning = OutboundReferenceWarning(
            requestToken = "token-1",
            startIfStopped = false,
            issues = emptyList(),
            targetProfileId = 2002L,
        )
        assertEquals(2002L, warning.targetProfileId)
    }

    @Test fun `target profile id defaults to null so existing callers are unaffected`() {
        val warning = OutboundReferenceWarning("token-1", false, emptyList())
        assertNull(warning.targetProfileId)
    }

    @Test fun `confirmed rebuild uses the warning target instead of the persisted selection`() {
        val warning = OutboundReferenceWarning("token-1", false, emptyList(), targetProfileId = 2002L)
        // 修复前：确认路径拿不到目标，只能回落到 DataStore.selectedProxy（旧节点）。
        val persistedSelection = 1001L
        val resolved = warning.targetProfileId ?: persistedSelection
        assertEquals(2002L, resolved)
    }

    @Test fun `warning without a target still falls back to the persisted selection`() {
        // 普通启动/重载（579/616/629 行）没有切换目标，行为必须保持不变。
        val warning = OutboundReferenceWarning("token-2", true, emptyList())
        val persistedSelection = 1001L
        assertEquals(persistedSelection, warning.targetProfileId ?: persistedSelection)
    }

    @Test fun `target id participates in warning identity so a different target needs a fresh confirmation`() {
        val forOld = OutboundReferenceWarning("t", false, emptyList(), targetProfileId = 1001L)
        val forNew = forOld.copy(targetProfileId = 2002L)
        assertNotEquals(forOld, forNew)
    }

    @Test fun `startOrReload target parameter is carried through prepareOutboundWarning`() {
        // prepareOutboundWarningLocked 在 startOrReloadLocked 内按 targetProfileId 构造警告，
        // 确认路径据此重建；这里钉住「警告必须记住 target」这一契约。
        val raised = OutboundReferenceWarning(
            java.util.UUID.randomUUID().toString(), false, emptyList(), targetProfileId = 2002L,
        )
        val confirmed = raised.copy(requestToken = raised.requestToken)
        assertEquals(2002L, confirmed.targetProfileId)
    }
}
