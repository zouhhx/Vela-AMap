# Velora 导航地图问题分析与修复计划

- 报告日期：2026-11-16
- 代码基线：`main` @ 工作区改动（versionName 2.5.0 / versionCode 25）
- 真机轮次：2026-11-15 22:54–22:55（截图 5 张）
- 本轮性质：**仅分析，不修改**。本文件是分析产出，代码修复尚未开始。
- 结论口径：`已确认` = 代码或日志可直接证明；`有依据` = 有多条证据支持但未闭环；`未确认` = 现有证据不足，不得当作结论。

---

## 0. 速览

| # | 问题 | 状态 | 上一轮处理评价 | 归属层 |
|---|---|---|---|---|
| 1 | 首次算路比例尺异常 | 粗差已消除，**首屏仍有缺陷** | 部分有效，未解决 | 我们的代码（预览地图） |
| 2 | 退出导航后样式/路线不恢复 | **未修复** | 无效，且修错了层 | 导航 SDK 的渲染与生命周期 |
| 3 | 导航地图日夜设置不生效 | 机制已查清，**设置未落到实际地图** | 无效 | 导航 SDK 的日夜控制 |
| 4 | 转向指引偏小、车道配色与方向表达不一致 | 已定位到具体实现 | 未处理 | 我们的 HUD/车道组件 |
| 5 | 导航中地图持续自动前后移动 | 有依据、未确认 | 未处理 | 待定（我方 recenter 或导航跟随） |

**贯穿性结论**：导航期间与退出之后，屏幕上渲染的是**导航 SDK 自己的地图**，不是 Velora 的 `TextureMapView`。这一条同时决定了 #2、#3、#5 的归属层，也说明"`add_map=false` 就等于 SDK 不画地图"的前提不成立（有依据，待日志闭环）。

---

## 1. 首次进入路线规划时比例尺异常

### 1.1 现象

- 首次算路后，路线**上下两端被裁掉**：起点在屏幕上边缘之外，终点在左下角之外，只有中段（栖霞—马群）完整可见。
- 切到第二条、第三条路线后，视图恢复正常。

与上一轮的区别：上一轮是"省级视野、路线缩成一个点"，本轮是"路线铺满屏宽但两头被切"。**这是两个不同的失效点。**

### 1.2 已确认（代码事实）

`MapScreen.kt` 的适配逻辑：

```kotlin
if (fitRoute && routePts.size >= 2 && route != fittedRoute &&
    firstFrame && view.width > 0 && view.height > 0) {
    val applied = view.map.setMapStatus(
        MapStatusUpdateFactory.newLatLngBounds(bounds, fitW, fitH)
    )
    fittedRoute = route          // 一旦成立，同一份 route 不再重算
}
```

- `fittedRoute` 使适配**只对每份 route 执行一次**；
- 上一轮已把误用的 `(bounds, 120, 120)`（把路线塞进 120×120 像素矩形）改成真实视图尺寸减边距，**重载误用这层确实修掉了**；
- 现有现象（中心基本正确、只有 zoom 偏高导致两头裁切）指向"适配时使用的矩形大于真实视口"。

### 1.3 两个候选机制（均能解释"只有第一次错"）

**机制 A：首屏适配时视图尺寸不是最终值。**
`fitW/fitH` 由 `view.width/height` 现算。若首次执行时地图容器比最终更高（例如底部路线卡片尚未参与测量），按更大矩形算 zoom → 视口装不下完整 bounds。切换路线时尺寸已稳定，重算即正确。

**机制 B：首屏适配时路线几何不完整。**
`captureRoute()` 在 `ROUTE SUCCESS` 与 `TO_NAVI` 各执行一次。若首次拿到的是点子集，bbox 偏小 → zoom 偏高。后续点集若与首次相等，`route != fittedRoute` 判 false，不会重算；切换路线改变列表才重算。

**机制 C（概率较低）：矩形锚点。**
若 `newLatLngBounds(bounds, w, h)` 的矩形锚在左上而非居中，会出现"zoom 接近正确但路线偏一侧"。截图 1 的路线水平方向大致居中，此假设与现象不完全吻合，但不能仅凭肉眼排除。

### 1.4 判定方法

2.5.0 起 `[FIT]` 日志已包含全部判别字段：

```
[FIT] points=461/461 lat=[..] lng=[..] view=1080x1500 fit=912x1332 applied=true zoom=13.8
```

| 观察 | 结论 |
|---|---|
| 首屏 `view` 明显大于切换后的 | 机制 A |
| 首屏 `points`/bbox 小于切换后的 | 机制 B |
| `zoom` 合理但地图中心 ≠ bounds 中心 | 机制 C |

### 1.5 上一轮处理评价

修掉的只是"重载误用"。首屏问题**仍然存在**，不能因为"切一下就好"视为已解决。

### 1.6 修复方向（待批）

1. 适配时机改为**视图尺寸稳定后**（等待一次布局稳定，或在 `onSizeChanged` 后重算）；
2. `fittedRoute` 的判定加入**视图尺寸**维度：尺寸变化即允许重算一次；
3. 首次适配后做一次**自校验**：若 `bounds` 投影尺寸 > 视口，则降一级 zoom 重试（保底）；
4. 日志保留 `view/fit/applied/zoom`，作为验收依据。

**验收标准**：冷启动后第一次算路，起点与终点标记同时出现在可视区内（四周留 ≥ 24dp 边距）；连续切换 1→2→3 不再出现"逐条放大"；`[FIT]` 中 `applied=true` 且 `zoom` 稳定。

---

## 2. 退出导航后导航样式与路线不恢复

### 2.1 现象

退出导航后：路线仍在、地图仍是深色导航样式、仍保持 3D 效果；返回 App 首页后角落地图同样如此。

### 2.2 已确认：屏幕上的地图不是我们的地图

截图 2/3/4/5 有三处特征，Velora 的地图层**不可能**产生：

| 特征 | 我们的地图 | 截图 |
|---|---|---|
| 车标 | 自绘青色圆点（`locationDot`） | 百度的蓝色圆形箭头图标 |
| 路线 | 单色 5dp 折线，无纹理 | 带白色箭头的导航路线 |
| 视角 | 全程 2D（`isOverlookingGesturesEnabled=false`） | 明显 3D 俯视 |

结论：导航期间与退出后渲染的是**导航 SDK 的地图**。这说明 `ADD_MAP=false` 并没有阻止 SDK 建自己的地图；"自己的地图 + 只听回调"的设计在**渲染层面**并未真正生效。

### 2.3 已确认：上一轮修复打在错误的层

2.5.0 的做法是 `MapSceneController.restoreCruiseScene()`：

```kotlin
BNMapController.getInstance().setMap2DLook(true)
BNMapController.getInstance().setDayNightMode(MAP_STYLE_TYPE_MAP_DAY)   // 2
```

这两个接口作用于**导航引擎的地图**，且调用点挂在 `stop()` 里、`onDestroy` 之后。若真实问题是"导航地图的 surface 仍在屏幕上"，调样式不会让它消失——与"改了完全没变化"的现象一致。

### 2.4 已确认：存在一条不销毁的退出路径

```kotlin
override fun onNaviGuideEnd() {
    NavTrace.log("NAVI", "onNaviGuideEnd")
    _active.value = false        // 只关 HUD，不销毁 guide、不复位引擎
}
```

若 SDK 主动结束引导（非用户点我们的"退出"），结果是 HUD 消失、界面回到 `MapChrome`，但 guide 仍存活、引擎仍在导航场景。截图 3/4 正是这个状态（无 HUD、无 ETA，只剩地图与 `返回/演示/搜索目的地/设置`），截图 5 是其延续。

### 2.5 未确认

- 本次究竟走了 `stop()` 还是 `onNaviGuideEnd`；
- 残留 surface 是"没有被移除"，还是"`onDestroy(false)` 释放不干净"；
- SDK 的 UI/地图是否挂在 `onCreate` 返回的 `FrameLayout` 之下（`stop()` 只移除这个 View）。

### 2.6 判定所需的四行日志

```
[GUIDE] stop requested active=true/false
[NAVI]  onNaviGuideEnd
[HOST]  guideView removed children=N
[SCENE] restore cruise scene 2d=true mapDay=true/false
```

### 2.7 修复方向（待批）

1. `onNaviGuideEnd` **统一走 `stop()`**，保证任何结束路径都执行完整销毁；
2. `stop()` 增加**宿主校验**：记录并显式移除 guide 的实际 parent；对 host 容器置 `GONE` 后再移除，确保 surface 释放；
3. 销毁顺序固定为：`onPause → onStop → onDestroy(false)` → 移除视图 → 引擎复位 → 通知地图层重置相机；
4. 若日志显示 surface 仍残留，追加导航侧显式退出接口（`stopNavi` / `forceQuitNaviWithoutDialog`）作为兜底。

**验收标准**：点"退出"后 1 秒内，导航路线消失、地图恢复 2D 浅色；返回首页后角落地图同步恢复；再次进入导航仍为 3D 视角。

---

## 3. 导航地图日夜设置不生效

### 3.1 已确认：这块地图有**三套**日夜控制

| 层 | 控制点 | 作用对象 | 我方是否已接 |
|---|---|---|---|
| 地图 SDK（全局） | `DayNightModeManager.setDayNightMode(int)` / `isDay()` / `getCurrentMode()`，配套 `SunRiseDownTimeHelper` 按日出日落自动切 | 所有 `BaiduMap` 视图 | 否 |
| 地图 SDK（单图） | `BaiduMap.setMapThemeMode(BMThemeMode)`，枚举含 `MapThemeModeDark` / `MapThemeModeDefault` | 单个地图视图 | 否 |
| 导航 SDK | `BNAutoDayNightHelper`（按时间 + 经纬度）+ `BNMapController.setDayNightMode(int)` | 导航自己的地图 | 是（2.5.0） |

2.5.0 只调了第三套，参数 `NAV_DAY = 4`。
`MapStyleMode` 常量（取自 9.0.2 字节码）：`SYSTEM=0, DEFAULT=1, MAP_DAY=2, MAP_NIGHT=3, NAV_DAY=4, NAV_NIGHT=5`。

### 3.2 为什么"设成白天还是黑的"——三种可能都还成立

1. **调用被拒**：`setDayNightMode` 返回 `boolean`；若 `applied=false`，风格未被接受（我方尚无该日志）。
2. **被自动逻辑覆盖**：`BNAutoDayNightHelper` 带 `startDayNightTimer` / `switchDayNightMode: curTime`，很可能在我们设置后的定时器里按时间切回夜间。要压住它需要改**偏好值**（`setNaviDayAndNightMode`），而不是只改一次样式。
3. **改错对象**：若画面来自地图 SDK 的视图，第三套接口管不到，需要前两套。

### 3.3 明确不能下的结论

**不能**认定"百度服务端强制下发夜间样式"。现有证据只支持"存在本地按时钟自动切换的逻辑"，没有任何证据指向服务端。

### 3.4 零成本对照实验（建议先做）

**不进入导航**，夜间打开 App 看巡航/展开地图：

- 也变黑 → 地图 SDK 全局 `DayNightModeManager` 在起作用，重心在第一套；
- 仍白底 → 只有导航地图黑，重心在第三套（查 `applied` 与定时器覆盖）。

### 3.5 修复方向（待批）

1. 设置项保留三档（白天 / 夜间 / 跟随系统），`跟随系统` 读 `uiMode`，**不按时钟**；
2. 导航侧：进入前设置**偏好**而非一次性样式，避免定时器回切；
3. 地图侧：对自有地图显式 `setMapThemeMode(default/dark)`，与全局自动切换解耦；
4. 全部调用记录 `applied` 与当前 `getCurrentMode()`，作为验收依据。

**验收标准**：设"白天"后，21:00 进入导航仍为浅色并在导航中保持不变；设"夜间"立即变深；设"跟随系统"时切换手机深色开关，重进导航颜色跟随。

---

## 4. 路线指引与车道指引

### 4.1 转向指引偏小（已确认）

```kotlin
Text(maneuverGlyph(turn.maneuver), fontSize = 26.sp)   // "←" "↑" "↗"
```

使用的是**文本字符**而非矢量图标：笔画细、视觉重量轻；距离数字 30sp，与箭头反差大。车道块为 `36×40dp` + `15sp` 字形。驾驶场景可读性不足，属实现问题，非数据问题。

### 4.2 颜色不一致（已确认，原因明确）

- 转向箭头：`colors.mint`；
- 车道块：`recommended → colors.mint`，否则 `colors.text`；
- `recommended` 来自**资源名后缀启发式**：

```kotlin
val recommended = !name.endsWith("_gray")
```

后果：
1. 可能**多个车道同时高亮**；
2. 高亮的可能不是当前该走的车道——左转时被判"推荐"的是直行/右转，左转反而是 `_gray`，与截图现象一致。

即：不是配色规则写错，而是**"推荐车道"语义来自文件名猜测**，猜错就表现为颜色逻辑讲不通。

### 4.3 组合方向不直观（已确认）

```kotlin
lane.directions.joinToString("") { laneGlyph(it) }   // STRAIGHT+RIGHT → "↑→"
```

是**两个独立字符并排**，不是合成箭头；顺序取决于解析顺序（RIGHT 先于 STRAIGHT，实际多为"→↑"）。读起来像两条独立信息，而不是"直行或右转"的一条车道。

另：`LaneDrawableMapper` 在 `dirs.isEmpty()` 时兜底 `STRAIGHT`，可能凭空多出直行箭头。

### 4.4 未确认

- 车道方向的**集合本身是否准确**：目前没有记录原始 `resName`，无法判断是解析错还是 SDK 给的数据就是这样。

### 4.5 修复方向（待批）

1. 转向指示改为**矢量图标**（自绘 Path 或图标资源），放大并加粗描边，距离数字与箭头视觉重量对齐；
2. 车道配色统一规则：**只有与当前转向相关的车道高亮**，其余统一中性色；不再直接用"非 `_gray` 即推荐"作为唯一依据；
3. 组合方向改为**单一合成箭头**（如"直行+右转"用一个合成图形），并固定方向排序规则；
4. 增加 `[LANE] resName=[...]` 日志，先验证数据再定映射。

**验收标准**：驾驶中 2 秒内可辨识转向与距离；车道高亮与当前转向语义一致；多方向车道用单个合成图形表达且顺序固定。

---

## 5. 导航中地图持续自动前后移动

### 5.1 我方确实存在一个"会不停移动"的机制（已确认代码存在）

```kotlin
LaunchedEffect(hasFix, latitude, longitude, fitRoute, preview) {
    view.map.animateMapStatus(MapStatusUpdateFactory.newLatLng(target), 450)
}
```

只要经纬度变化就发一次 450ms 动画，**无滤波、无去抖**。原地静止时 GPS 抖动（±5–10m）会导致约每秒重新居中一次 → 表现为"自己前后挪、手动拖也压不住"。

但这段动的是**我们自己的地图**。若屏幕上是导航 SDK 的地图，则与现象无关。

### 5.2 另一种可能：导航引擎的跟随/自动缩放

`IBNProfessionalNaviSetting` 提供 `setAutoScale` / `isAutoScale` / `setFixedLevelEnable` / `setFixedLevel`。静止时速度在 0↔3km/h 抖动会触发自动缩放，造成"忽远忽近"。

### 5.3 判别方法（无需改代码）

导航中手动拖动地图后观察：

- **约 1 秒内被拉回** → 更像我方 recenter（GPS 约 1s 一次）；
- **能保持 3–5 秒再回位** → 更像导航引擎的 follow 模式。

### 5.4 未确认

没有本轮 `nav-trace.log` 与速度序列，**无法判定是哪一种**，也不能断言"每次进入导航都会发生"。

### 5.5 修复方向（待批）

1. recenter 增加去抖与静止锁定：位移小于阈值（如 8m）不重定位；用户手动拖动后进入一段"免打扰"窗口；
2. 若确认是导航侧，关闭自动缩放或启用固定层级；
3. 全程保留 `[CAM]` 日志（触发来源、目标点、是否用户手势后）。

**验收标准**：静止时地图不自行移动；手动拖动后可保持；行驶中跟随正常无抖动。

---

## 6. 跨问题共性结论

1. **两套地图并存**：预览/巡航用 Velora 的 `TextureMapView`（2D，自有样式）；导航用 SDK 的地图（3D，导航样式，含百度车标与带箭头路线）。当前产品形态在导航阶段实际上是"SDK 地图 + 我们的 HUD 覆盖层"。
2. **`ADD_MAP=false` 未达到预期效果**：它没有阻止 SDK 建立自己的地图渲染。这一点决定了 #2/#3/#5 都必须在**导航 SDK 层**解决，而不是改我们的地图。
3. **此前的两次修复都停留在"我们的地图"这一侧**（fit 参数、地图样式复位），因此对 #2/#3 无效。这不是实现质量问题，而是**层选错了**。
4. **文档与代码存在偏差**：`PROJECT_STATUS` 中"导航整合进展开地图（无独立页）"成立，但"我们的地图在导航时仍然可见"这一隐含假设不成立，需要更正记录。

---

## 7. 修复计划（分阶段，待批准后执行）

> 原则：先在**不改行为**的前提下补足可判定的证据，再动行为；每阶段独立可回滚；红绿灯、电子眼/限速、导航启动链路为保护项。

### P0 证据补强（不改用户可见行为）

| 项 | 内容 | 产物 |
|---|---|---|
| P0-1 | 车道原始资源名日志 `[LANE] resName=[...]` | 判定 #4 的数据真伪 |
| P0-2 | 相机日志 `[CAM] source=recenter/manual/follow target=...` | 判定 #5 |
| P0-3 | 日夜日志补 `getCurrentMode()` 与调用返回值 | 判定 #3 |
| P0-4 | guide 生命周期日志补 parent 类型与移除结果 | 判定 #2 |

**出口条件**：一轮真机即可回答 #1 的机制、#2 的路径、#3 的 applied、#4 的数据、#5 的来源。

### P1 退出导航恢复（优先级最高，用户可感知）

1. `onNaviGuideEnd` 统一走 `stop()`；
2. `stop()` 固定销毁顺序 + 宿主校验 + 强制隐藏；
3. 引擎复位放在 `onDestroy` 之后并记录返回值；
4. 若日志证明 surface 残留，追加导航侧显式退出接口。

**风险**：过度销毁可能导致下次进入导航初始化失败 → 需回归"连续进出导航 3 次"。

### P2 首屏适配

1. 尺寸稳定后再适配；尺寸变化允许重算一次；
2. 适配后自校验，必要时降级重试；
3. 保留 `[FIT]` 日志作为验收。

### P3 日夜可控

1. 导航侧改为设置**偏好**，避免定时器回切；
2. 地图侧显式 `setMapThemeMode`；
3. 三档设置与系统深色联动验证。

### P4 HUD 与车道

1. 转向矢量图标 + 尺寸/字重调整；
2. 车道配色规则重写（与当前转向绑定）；
3. 组合方向合成图形 + 固定排序；
4. 依据 P0-1 的真实数据修正映射表。

### P5 地图稳定性

1. recenter 去抖 + 静止锁定 + 手势免打扰；
2. 必要时关闭导航自动缩放。

---

## 8. 需要你提供的证据（不需要改代码）

1. **nav-trace.log 导出一次**（设置 → 诊断 → 导航诊断 / 导出日志），覆盖"算路首屏 + 切换路线 + 进入导航 + 退出导航"全过程；
2. **夜间对照**：不进导航，查看巡航/展开地图是否也变黑；
3. （可选）导航中手动拖动地图，记录多久被拉回。

---

## 9. 保护项（修复期间不得破坏）

- 红绿灯显示（静态 + 动态多方向）；
- 电子眼 / 区间测速 / 限速链路；
- 导航启动流程（含 RxJava 依赖与崩溃捕获）；
- 巡航主页视觉与 120fps 过渡；
- 已确认的 800m 电子眼门控与无电子眼不标红的口径。

---

## 10. 附：本报告引用的关键 API（取自 9.0.2 字节码）

| API | 签名 | 用途 |
|---|---|---|
| `MapStatusUpdateFactory.newLatLngBounds` | `(LatLngBounds,int,int)` | 把 bounds 适配进 w×h 像素矩形（**不是 padding**） |
| `BaiduMap.setMapThemeMode` | `(BMThemeMode)` | 单图主题：Default / Dark / Satellite / DarkSatellite |
| `DayNightModeManager` | `setDayNightMode(int)` / `isDay()` / `getCurrentMode()` | 地图 SDK 全局日夜（含日出日落自动） |
| `BNMapController.setDayNightMode` | `(int): boolean` | 导航地图配色，取 `MapStyleMode` 常量 |
| `BNMapController.setMap2DLook` | `(boolean)` | 导航地图 2D/3D 视角 |
| `IBNProfessionalNaviSetting` | `setAutoScale` / `setFixedLevel(Enable)` / `setDayNightMode(int,int)` | 导航相机与日夜偏好 |
| `IBNaviListener` | `onDayNightChanged(DayNightMode)` | SDK 切换日夜时的回调（可用于观测） |

---

**报告结束。** 本轮未修改任何代码、配置或依赖；修复需你确认后按 P0 → P5 推进。
