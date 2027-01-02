// @author 雾晚
package io.nekohasekai.sagernet.ui

/**
 * 分组重载在后台查完数据库后，把结果投递回主线程的那一步。
 *
 * 查询期间页面可能已经销毁（`onDestroyView` 把 ViewPager 置空）。此时取不到投递目标就跳过本次结果：
 * 不对已置空的视图解引用（旧写法 `groupPager::post` 在后台线程抛 IllegalArgumentException，进程崩溃）。
 * 页面重建后会自己重新发起重载，跳过不丢数据。
 */
object GroupReloadHandoff {
    /**
     * @param immediate true 走 Activity.runOnUiThread（首次加载），false 走 ViewPager.post。
     * @param activityPoster Activity 已分离时传 null。
     * @param pagerPoster 仅在需要时才取；页面已销毁时返回 null。
     * @return 是否已投递。
     */
    fun dispatch(
        immediate: Boolean,
        activityPoster: ((Runnable) -> Unit)?,
        pagerPoster: () -> ((Runnable) -> Unit)?,
        block: Runnable,
    ): Boolean {
        val poster = (if (immediate) activityPoster else pagerPoster()) ?: return false
        poster(block)
        return true
    }
}
