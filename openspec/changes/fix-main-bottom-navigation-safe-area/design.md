# 设计：主界面底部导航安全区

## Insets 归属

普通 `ThemedActivity` 仍由内容根处理四边系统栏与 display cutout 安全区，默认策略不变。`MainActivity` 是带固定底栏的例外：内容根保留顶部与横向安全区，但关闭根底部 inset；`BottomNavigationView` 自己调用共享安全区策略，`includeTop = false`、`includeHorizontal = false`、`includeBottom = true`。横向缺口由父根统一处理，避免底栏再叠加一次左右 padding。共享策略继续以视图原始 padding 为基线，重复分发时重算而不累加；XML 不写死底部安全区 padding。

## 结构性占位

外层 `CoordinatorLayout` 保持为主界面根与 Snackbar 宿主。内部使用纵向 `LinearLayout`：`fragment_holder` 以 `0dp` 高度和权重占据剩余空间，`BottomNavigationView` 按内容高度布局并在自身底部 padding 内避让系统导航区。由此内容容器天然结束于底栏上沿，不依赖 `addOnLayoutChangeListener`、实测高度或手动 margin。底栏背景仍延伸至窗口底边，四项内容位于安全区域内。

## 弹层检查

`LandingIpBottomSheet` 已使用 `includeTop = false` 的共享 padding 策略，默认保留左右与底部 system bars/display cutout Insets；本次不改其布局或 Insets。标准 Material 浮动 Dialog 继续由系统/组件提供窗口安全边界；透明全屏节点选择窗口继续使用自身显式 Insets 策略。

## 验证 seam 与限制

- 纯 Kotlin padding 函数测试：保留原始四边间距，覆盖左右与底部安全区、经典三键底部避让、横屏左右缺口，以及重复分发幂等。
- 源码/布局接线合同测试：验证 `ThemedActivity` 默认仍处理根底部 inset、`MainActivity` 关闭根底部 inset、底栏仅额外处理底部 Insets、横向安全区只由父根承担、内容区由纵向结构预留，且不再使用运行时高度同步。
- 不增加 UI 像素测试。上述测试只证明计算和源码接线，不代替 Android 14/15 真机或模拟器上的手势/三键导航、横屏缺口、IME、首帧及浅深色/字体缩放检查。
