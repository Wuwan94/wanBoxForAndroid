# Theme System Specification — Delta: fix-main-bottom-navigation-safe-area

## ADDED Requirements

### Requirement: 主界面底部导航独立避让系统导航区

`MainActivity` MUST 保护所有可交互内容不被 system bars 或 display cutout 遮挡。主界面内容根 MUST 保留顶部与横向安全区，但 MUST NOT 再额外承担底部导航栏 inset；底部导航 MUST 自行避开底部系统导航区域，并 MUST 保留原始 padding。横向显示缺口由主界面根一次性处理，底栏 MUST NOT 重复叠加左右安全区。其他 `ThemedActivity` 页面 MUST 保持原有根安全区行为。

主界面内容容器 MUST 结构性地结束于底部导航上沿；系统栏 Insets、旋转或窗口尺寸变化 MUST NOT 依赖运行时测量底栏高度或同步底部 margin。

#### Scenario: 经典三键导航下主界面底栏完整可用

- **GIVEN** 主界面运行在 Android 14 或 Android 15，并使用经典三键导航
- **WHEN** 系统分发导航栏 Insets
- **THEN** 底栏图标、文字标签与选中背景完整位于系统导航区域上方
- **AND** 底栏背景延伸至窗口底边，原有布局间距不丢失
- **AND** 仪表盘滚动内容不会进入底栏后方

#### Scenario: 手势导航与横屏显示缺口

- **GIVEN** 主界面使用手势导航，或在带 display cutout 的设备上横屏
- **WHEN** system bars 与 display cutout Insets 到达或重新分发
- **THEN** 底栏与页面内容均避开底部及左右受遮挡区域，左右 Insets 不重复叠加
- **AND** 重复分发不会累加 padding 或改变底栏与内容区的结构边界
