// @author 雾晚
package io.nekohasekai.sagernet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 分组重载后台查询结束时页面可能已销毁：投递目标取不到就跳过，不得抛异常
 * （旧写法 `groupPager::post` 在后台线程对已置空的视图解引用，进程直接崩溃）。
 */
class GroupReloadHandoffTest {
    @Test fun destroyedPagerSkipsWithoutThrowing() {
        var ran = false
        assertFalse(GroupReloadHandoff.dispatch(immediate = false, activityPoster = { error("activity must not be used") }, pagerPoster = { null }) { ran = true })
        assertFalse(ran)
    }

    @Test fun detachedActivitySkipsImmediateReload() {
        var ran = false
        assertFalse(GroupReloadHandoff.dispatch(immediate = true, activityPoster = null, pagerPoster = { error("pager must not be touched") }) { ran = true })
        assertFalse(ran)
    }

    @Test fun livePagerPostsExactlyOnce() {
        val posted = ArrayList<Runnable>()
        var ran = 0
        assertTrue(GroupReloadHandoff.dispatch(immediate = false, activityPoster = { error("activity must not be used") }, pagerPoster = { { r -> posted += r } }) { ran++ })
        assertEquals(1, posted.size)
        assertEquals("the block only runs when the poster runs it", 0, ran)
        posted.single().run()
        assertEquals(1, ran)
    }

    @Test fun immediateReloadUsesActivityAndNeverLooksUpThePager() {
        val posted = ArrayList<Runnable>()
        assertTrue(GroupReloadHandoff.dispatch(immediate = true, activityPoster = { r -> posted += r }, pagerPoster = { error("pager must not be touched") }) {})
        assertEquals(1, posted.size)
    }

    @Test fun groupPagerReloadGoesThroughTheHandoff() {
        val source = File("src/main/java/io/nekohasekai/sagernet/ui/ConfigurationFragment.kt").readText()
        assertFalse("reload must not dereference groupPager from the background thread", source.contains("groupPager::post"))
        assertTrue(source.contains("GroupReloadHandoff.dispatch("))
    }
}
