# 提案：修复主界面底部导航安全区

## 背景

`v3.0.20-preview.2` 的主界面截图中，底部导航文字和选中背景贴近屏幕下缘。全屏 edge-to-edge 下，主界面内容根原本会统一添加底部安全区 padding，但底栏没有自己的 Insets 处理；同时 `MainActivity` 通过监听底栏实测高度，再手动同步 `fragment_holder.bottomMargin`。导航模式、横竖屏和窗口尺寸变化时，这两种补偿容易时序不一致，造成底栏被系统导航区挤压，或首页滚动内容与底栏占位不准确。

## 目标

- 主界面根容器继续保护顶部与横向安全区；底部导航自行避开底部系统导航区域，避免根和底栏重复增加左右 padding。
- `MainActivity` 内容根不再承担底部 inset；其他 `ThemedActivity` 页面的默认行为保持不变。
- 通过布局结构让 `fragment_holder` 的底边停在底栏上沿，移除运行时测高与 margin 同步。
- 相关底部弹层和标准浮动弹窗仅在检查发现缺少适配时才改动；本次确认 landing-IP BottomSheet 已有底部/横向 Insets 处理，因此保持其行为不变。

## 非目标与边界

- 不重排仪表盘内容，不改四个 Tab 的业务逻辑、标签、字号、图标或导航行为。
- 不修改服务、core、Root module、版本号、`nb4a.properties`；不创建 Release/Tag、不合并 PR。
- 不新增 UI 像素测试；纯函数与源码接线合同测试不能替代 Android 14/15 手势导航、经典三键导航、横屏缺口和 IME 的设备验证。
