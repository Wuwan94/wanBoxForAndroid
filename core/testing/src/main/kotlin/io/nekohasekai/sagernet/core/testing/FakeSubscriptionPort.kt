// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.core.testing

import io.nekohasekai.sagernet.core.contracts.ModuleError
import io.nekohasekai.sagernet.core.contracts.SubscriptionPort
import io.nekohasekai.sagernet.core.contracts.SubscriptionResult

/** 可脚本化的订阅端口：记录被解析的组，可按需返回成功、部分失败或抛错。 */
class FakeSubscriptionPort(
    private var nextResult: SubscriptionResult = SubscriptionResult(
        updated = 0,
        failed = 0,
        skipped = 0,
        errors = emptyList(),
    ),
) : SubscriptionPort {

    val resolvedGroups = mutableListOf<Long>()
    var failure: ModuleError? = null

    /** 任意异常（含 CancellationException），用于验证用例的兜底与取消语义。 */
    var thrown: Throwable? = null

    fun setNext(result: SubscriptionResult) {
        nextResult = result
    }

    override suspend fun refresh(subscriptionId: Long): SubscriptionResult {
        failure?.let { throw it }
        return nextResult
    }

    override suspend fun resolve(groupId: Long): SubscriptionResult {
        thrown?.let { throw it }
        failure?.let { throw it }
        resolvedGroups += groupId
        return nextResult
    }

    override suspend fun cleanup(): Int = 0
}
