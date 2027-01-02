// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.ui

import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.fmt.http.HttpBean
import io.nekohasekai.sagernet.fmt.socks.SOCKSBean
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * preview.6 复审 P3-2：节点行「显示是否相同」必须覆盖行上展示的每个字段，
 * 尤其是 `lastTestedAt`（决定「上次测速」与「已过期」）。每个字段一条「仅它不同 → false」用例，防止以后再漏。
 */
class NodeSameDisplayTest {
    private fun socks(name: String = "node", address: String = "node.invalid", port: Int = 443) = SOCKSBean().apply {
        initializeDefaultValues()
        this.name = name; serverAddress = address; serverPort = port
    }

    private fun entity(bean: SOCKSBean = socks()) = ProxyEntity(
        id = 7, groupId = 3, type = ProxyEntity.TYPE_SOCKS, tx = 10, rx = 20, status = 1, ping = 42,
        error = null, speedTestMode = "download", speedTestDownloadBitsPerSecond = 1_000,
        speedTestUploadBitsPerSecond = 500, lastTestedAt = 1_700_000_000_000L, socksBean = bean,
    )

    @Test fun identicalFieldsIncludingLastTestedAtAreTheSame() {
        assertTrue(sameNodeDisplay(entity(), entity()))
        val one = entity()
        assertTrue(sameNodeDisplay(one, one))
    }

    @Test fun nullInputIsNeverTheSame() {
        assertFalse(sameNodeDisplay(null, entity()))
        assertFalse(sameNodeDisplay(entity(), null))
        assertFalse(sameNodeDisplay(null, null))
    }

    @Test fun onlyLastTestedAtDiffersIsNotTheSame() {
        assertFalse(sameNodeDisplay(entity(), entity().copy(lastTestedAt = 1_700_000_000_001L)))
        assertFalse(sameNodeDisplay(entity(), entity().copy(lastTestedAt = null)))
    }

    @Test fun eachComparedFieldAloneMakesRowsDifferent() {
        val base = entity()
        val variants = mapOf(
            "status" to entity().copy(status = 2),
            "ping" to entity().copy(ping = 43),
            "error" to entity().copy(error = "timeout"),
            "tx" to entity().copy(tx = 11),
            "rx" to entity().copy(rx = 21),
            "groupId" to entity().copy(groupId = 4),
            "type" to ProxyEntity(
                id = 7, groupId = 3, type = ProxyEntity.TYPE_HTTP, tx = 10, rx = 20, status = 1, ping = 42,
                speedTestMode = "download", speedTestDownloadBitsPerSecond = 1_000, speedTestUploadBitsPerSecond = 500,
                lastTestedAt = 1_700_000_000_000L,
                httpBean = HttpBean().apply { initializeDefaultValues(); name = "node"; serverAddress = "node.invalid"; serverPort = 443 },
            ),
            "speedTestMode" to entity().copy(speedTestMode = "upload"),
            "speedTestDownloadBitsPerSecond" to entity().copy(speedTestDownloadBitsPerSecond = 1_001),
            "speedTestUploadBitsPerSecond" to entity().copy(speedTestUploadBitsPerSecond = 501),
            "displayName" to entity(socks(name = "renamed")),
            "displayAddress" to entity(socks(port = 8443)),
            "lastTestedAt" to entity().copy(lastTestedAt = 1L),
        )
        for ((field, other) in variants) assertFalse("only $field differs", sameNodeDisplay(base, other))
    }
}
