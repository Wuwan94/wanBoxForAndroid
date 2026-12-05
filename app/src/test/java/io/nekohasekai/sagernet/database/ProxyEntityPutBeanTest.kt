// @author 雾晚
package io.nekohasekai.sagernet.database

import io.nekohasekai.sagernet.fmt.snell.SnellBean
import io.nekohasekai.sagernet.fmt.socks.SOCKSBean
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** P0-5：putBean 切换类型时必须清掉旧类型的 bean 列，不能残留 snellBean。 */
class ProxyEntityPutBeanTest {

    @Test
    fun switchingFromSnellClearsSnellColumn() {
        val entity = ProxyEntity().putBean(SnellBean())
        assertEquals(ProxyEntity.TYPE_SNELL, entity.type)

        val socks = SOCKSBean()
        entity.putBean(socks)

        assertEquals(ProxyEntity.TYPE_SOCKS, entity.type)
        assertSame(socks, entity.socksBean)
        assertSame(socks, entity.requireBean())
        assertNull(entity.snellBean)
    }

    @Test
    fun switchingToSnellClearsPreviousColumn() {
        val entity = ProxyEntity().putBean(SOCKSBean())
        val snell = SnellBean()

        entity.putBean(snell)

        assertEquals(ProxyEntity.TYPE_SNELL, entity.type)
        assertSame(snell, entity.snellBean)
        assertNull(entity.socksBean)
    }
}
