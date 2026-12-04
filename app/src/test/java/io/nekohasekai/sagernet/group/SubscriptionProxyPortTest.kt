// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.group

import io.nekohasekai.sagernet.database.resolveSubscriptionFetchPort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class SubscriptionProxyPortTest {
    @Test fun dedicatedPortNeverEqualsMixedPort() {
        for (mixed in listOf(0, 7890, 7910, 7911, 7912, 7913, 65535)) {
            assertNotEquals(mixed, resolveSubscriptionFetchPort(mixed))
        }
    }

    @Test fun defaultMixedPortKeepsStableDedicatedPort() {
        assertEquals(7910, resolveSubscriptionFetchPort(7890))
        assertEquals(resolveSubscriptionFetchPort(7890), resolveSubscriptionFetchPort(7890))
    }
}
