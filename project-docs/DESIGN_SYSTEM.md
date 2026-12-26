# DESIGN_SYSTEM.md — Vela AMap 设计系统（自包含现行版）

> 基线：对齐正式版 Velora 设计规范并补齐高德版新增交互细则与 `CE-017` 导航顶部紧凑引导卡规范（2026-12-26 更新）。
> 本文为高德版仓内**自包含规范**，改动 UI / 动效前必读；唯一真源是 `ui/theme/*`、`ui/component/Slm*.kt` 源码。

---

## 1. 气质与不可违背的决策

1. **目标气质**：Apple 式极简克制 + 真实物理流畅感（可打断弹簧、同心圆角、微压感、高可读性）；**禁止界面堆砌解释性小字和多余弹窗**。
2. **自绘 M3 控件**：设置页/搜索页/诊断页不使用 Material 3 默认 `Switch`、`AlertDialog`、`OutlinedTextField`；统一使用 `ui/component/Slm*.kt`。
3. **动效真源唯一**：业务文件只用 `ui/theme/Motion.kt` 的 `SlmMotion`；**禁止**在业务文件手写重复弹簧/曲线参数或复制 `SlmEase`。
4. **悬浮材质**：**禁止无模糊的“假玻璃”半透明**；浮层一律使用 `slmFloatingCard`（高不透明 `surface` 96%–100% + `0.5dp` 主题自适应 hairline + `alpha ≤ 10%` 轻阴影）。
5. **同心圆角**：`外圆角 = 内圆角 + 间距`（`SlmRadius.concentric`）。
6. **严重超速预警**：**严禁 `LinearEasing`**；使用 `SlmMotion.SineBreathEasing` 轻呼吸或进入时单次弹簧脉冲，主圆弧 / 数字 / 徽章 / `SevereEdgeGlow` 同频；**全端无超速提示音**。
7. **0 组合期读动画值（0 重组）**：所有高频动画值必须在 `Canvas` 绘制期、`graphicsLayer` 块内或 `derivedStateOf` 中读 `State<T>.value`，**禁止**在组合期解包。

---

## 2. 设计 Token（源码真源）

### 2.1 颜色 — `ui/theme/Color.kt` / `Theme.kt`
- `SlmColors`（`@Immutable`）明暗两套：`DarkSlmColors` / `LightSlmColors`；语义别名 `accent = mint`、`accentDim = mintDim`。
- 描边与弱化色明暗分离：`hairline` / `hairlineStrong`、`mintDim` / `redDim` / `amberDim` / `greenDim`；`signInk` 明暗一致、不参与主题色动画。
- `SpeedLimitMeterTheme(darkTheme)` 对核心色做 `animateColorAsState(SlmMotion.ThemeColorSpec)`，减动效时 `snap()`；提供 `LocalSlmColors` / `LocalSlmDarkTheme`。
- 主题切换**不得**调用 `AppCompatDelegate.setDefaultNightMode`（会重建 Activity 并破坏 `TextureMapView` 与系统深浅色真值）。

### 2.2 字体与排版 — `ui/theme/Type.kt`
- `SlmFontFamily`：Inter Latin+数字子集 6 字重，CJK 回落系统无衬线。
- `SlmTypography` 8 档（统一 `includeFontPadding = false`，**最小字号 11sp，禁止更小**）：
  `displayLarge 40/42 SemiBold`、`headlineMedium 22/28 SemiBold`、`titleMedium 17/22 SemiBold`、`bodyLarge 15/20 Medium`、`bodyMedium 14/20 Medium`、`labelLarge 13/18 SemiBold`、`bodySmall 12/16 Normal`、`labelSmall 11/14 Medium`。
- `SlmTypeTokens.tabular`（`tnum`，实时数字）与 `SlmTypeTokens.heroNumber(fontSize, weight = Light)`（`-0.04em` 字距、`0.95em` 行高、`tnum`）。

### 2.3 圆角 — `ui/theme/Shape.kt`
- `SlmRadius`：`xs = 7dp`、`sm = 10dp`、`md = 14dp`、`lg = 20dp`、`card = 24dp`、`pill = 999dp`；`concentric(inner, gap) = inner + gap`。
- 典型同心：设置卡片 `20 → 10 → 10 → 3 → 7dp`；导航顶部一体化引导卡外圆角 `SlmShapes.lg`（`20dp`）；导航 `EtaStrip` `24 → 10 → 14dp`；高德底图快捷菜单 `MapStylePopover` `20dp (SlmShapes.lg) = 6dp 内边距 + 14dp 行圆角 (SlmShapes.md)`。

### 2.4 间距与触控 — `ui/theme/Space.kt`
- `SlmSpace`：`xxs = 3dp`、`xs = 6dp`、`sm = 10dp`、`md = 14dp`、`screenH = 16dp`、`rowV = 13dp`、`sectionGap = 20dp`、`touchMin = 44dp`。

### 2.5 悬浮材质 — `Modifier.slmFloatingCard`
- 默认 `shape = SlmShapes.lg, strongBorder = false, surfaceAlpha = 0.98f, elevation = 10.dp`；`surfaceAlpha` 内部钳制到 `0.96–1.0`，`0.5dp` hairline，环境阴影亮 `0.06/0.08`、暗 `0.10/0.10`。

---

## 3. 动效规范 — `ui/theme/Motion.kt`

| Token | 参数 | 用途 |
|---|---|---|
| `GaugeSpring` | `dampingRatio 0.90 / stiffness 110` | 1 Hz 巡航表盘扫动（无过冲） |
| `AccelGaugeSpring` | `0.90 / 220` | 20 Hz 零百表盘 |
| `InteractiveSpring` | `0.88 / 420` | 路线预览与整层空间过渡 |
| `MapTransitionSpring` | `1.0 / 170` | 首页 ↔ 展开地图（临界阻尼、随时可打断） |
| `SnappySpring` | `0.82 / 620` | 胶囊、限速牌、分段滑块、快捷菜单展开 |
| `PressSpring` | `0.70 / 900` | 按压微反馈 |
| `FadeInSpec` / `FadeOutSpec` | `200ms` / `140ms`（`FastOutSlowIn`） | 透明度交叉淡入淡出、预览/冻帧遮罩淡出 |
| `MapFadeInSpec` / `MapFadeOutSpec` | `320ms` / `240ms` | 与 `MapTransitionSpring` 配对的地图淡入淡出 |
| `ThemeColorSpec` | `240ms` | 主题色与卡片态平滑过渡 |
| `SineBreathEasing` | `CubicBezier(0.45, 0, 0.55, 1)` | 警示呼吸（禁止 `LinearEasing`） |

- **所有**动效经 `SlmMotion.motionOrSnap(reducedMotion, spec)` 门控（由进程级 `SlmReducedMotionCache` 驱动）。
- 交互点击统一用 `Modifier.slmPressable(...)`（关闭默认 Ripple、在 `graphicsLayer` 内读 `pressProgress`、配 `CLOCK_TICK` 触觉）。

---

## 4. 自绘组件清单 — `ui/component/`

| 组件 | 规格要点 |
|---|---|
| `SlmSwitch.kt` | 46×27dp 轨道 / 21dp 拇指 / 3dp 内缩；`SnappySpring` + `ThemeColorSpec`；44dp 热区 |
| `SlmSegmented.kt` | 普通 `Box` + `graphicsLayer` 平移滑块（无 `BoxWithConstraints` 子组合）；标签 `maxLines = 1 + softWrap = false + Ellipsis` |
| `SlmDialog.kt` | `SlmShapes.card` + `slmFloatingCard(strongBorder)` + 40% scrim + `SnappySpring` 0.94f 缩放入场 |
| `SlmToast.kt` | `SlmToastState` + `SlmToastHost`，退出动画保留 `lastMessage` 防中途空白 |
| `SlmTopBar.kt` | 全站唯一顶栏：44dp `SlmBackButton`、16dp 水平边距、17sp SemiBold 标题 |
| 仪表与提醒 | `SpeedGauge`、`LimitSign`/`MiniLimitSign`、`LaneGuide`、`CameraCapsule`、`IntervalAvgCircle`、`SevereEdgeGlow`、`MapBackdrop`、`SettingsButton` |

---

## 5. 页面级硬约束与高德版增量规则

1. **主页竖屏锚定与底部胶囊**：主 `SpeedGauge` 固定 160 km/h 满表并由安全区锚定，禁止被下方胶囊顶入右上角小地图；底部胶囊贴底三档自适应；根部只订阅低频 `CruiseShellSettings`，严禁根部订阅全量 1 Hz `CruiseUiState`。
2. **120 FPS 单 `TextureMapView` 展开**：`MapTransitionLayer` 纯 GPU 1:1 平移 + 零 Offscreen `MapFeatherCurtains`；`CruiseLayer` 与 `MapChromeHost` 隐藏时须同时 `layout(0, 0) {}` + `clearAndSetSemantics {}` + `emptyFlow()`。
3. **高德底图快捷菜单（`MapChrome` → `MapStylePopover`）**：采用同心圆角浮层（`SlmShapes.lg` / `6dp` 内缩 / `SlmShapes.md` 选中行），跟随 `chromeActive` 自动收起并响应返回键，不滞留屏上。
4. **路线预览加载遮罩（`NavSearchScreen`）**：加载态保持极简纯净——仅顶部「规划路线中…」+ 中间 `colors.mapBg` 圆角占位（`0.5dp` `colors.hairline`，不加多余旋转菊花或说明文案）+ 底部禁用态 CTA；遮罩以 `SlmMotion.FadeOutSpec` + `graphicsLayer { alpha }`（0 重组）淡出，阻断穿透使用 `.pointerInput(Unit) {}`。
5. **跨模式底图切换冻帧遮罩（`MapLayer`）**：进入覆盖必须用 `snap()` 瞬间上屏（零延迟，搭配 `withFrameNanos` 双帧提交后再执行高德模式切换），退出使用 `SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeOutSpec)` 淡出并及时置空位图引用。
6. **导航顶部一体化紧凑引导卡（`NavHud` → `UnifiedNavGuideCard` / `NavCompactTurnRow`，`CE-017`）**：
   - 外层采用 `SlmShapes.lg`（`20dp`）+ `strongBorder = true`，层间使用 `0.5dp` `colors.hairline` 分隔；
   - **转向层**：单行横向恒定最小高度 `56dp`（`NavTopCardSpec.TURN_MIN_HEIGHT_DP`），图标 + 距离数字/单位基线对齐（`alignByBaseline()`，`-0.03em` 字距，不可省略）+ 路名 `weight(1f)` 单行省略（`maxLines = 1` + `TextOverflow.Ellipsis`，禁止设 `softWrap = false`）；由纯函数 `resolveNavTurnRowMetrics` 按 `cardWidthDp = (screenWidthDp - 24).coerceAtLeast(240)` 与 `fontScale` 在 `REGULAR`（图标 `38dp` / 距离 `32sp` / 单位 `14sp` / 路名 `17sp` 或 ≥8 字 `15.5sp`）与 `COMPACT`（图标 `34dp` / 距离 `28sp` / 单位 `13sp` / 路名 `15sp`）两档自适应；
   - **嵌入车道托盘与提醒条**：车道单格保持 `46dp`、上下内边距 `5dp`（总高 `56dp`）；嵌入式测速/区间提醒条保留内部 `36dp` 限速标 / `20dp` 图标 / `15sp` 文案 / `19sp` 距离与配色不变，收紧至最小高度 `48dp`（水平 `14dp` / 垂直 `6dp`）；三层全开总高 `161dp`；
   - **退场防闪塌**：三层 `AnimatedVisibility` 均缓存最后非空内容（`renderedTurn` / `renderedLanes` / `renderedBanner`），收起动画期间不瞬塌为空。
7. **统一诊断页（`AmapDiagActivity`）**：遵循本设计系统（`SlmTopBar` / `SlmSegmented` / `SlmToastHost` / `slmPressable` / 深浅色联动），仅留「日志 / 实时」切换、「清空」与一键「分享日志」。
8. **避坑约束**：
   - 不自绘 Activity 进退转场（沿用平台默认转场，避免双侧 `<alpha>` 叠影）；
   - 禁止在父容器消费 `PointerEventPass.Final`（用 `.pointerInput(Unit) {}` 或独立 Activity）；
   - `Modifier.blur` 仅限 API 31+；
   - `init {}` 引用的 Kotlin 属性必须声明在 `init {}` 之前。
