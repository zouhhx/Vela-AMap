# Velora 新一轮问题分析与修复方案（2026-11-17）

- 代码基线：`feature/location-2.8.0` @ `798816b`（2.8.0 / versionCode 31），工作区干净
- 本轮性质：**只分析、不修改**。全部结论基于当前代码、9.0.2 字节码与本轮 3 张截图
- 分级口径：`【确认】` 代码/字节码可直接证明 · `【较可能】` 多条证据支持但未闭环 · `【未知】` 证据不足

---

## 0. 速览

| # | 问题 | 定性 | 归属 | 依据强度 |
|---|---|---|---|---|
| 1 | 退出导航后路线仍在、单指不能拖 | 真实缺陷 | **项目**（清理不全）+ 待验证（引擎模式） | 【确认】清理缺口；【较可能】手势 |
| 2 | 导航中单指不能拖 | 真实缺陷 | **待定**：SDK 引擎 or 我们的开关 | 【未知】（缺一条日志） |
| 3 | 缺一键归中；首页小地图停在浏览位置 | 真实缺失 | **项目**（纯功能缺口） | 【确认】 |
| 4 | 驾驶态 UI 偏小、车道图标糊在一起 | 真实缺陷 | **项目**（设计+实现） | 【确认】 |
| 5 | 导航中仍显示备选路线 | 真实缺陷 | **项目**（未调用 SDK 开关） | 【确认】 |
| 6 | 导航地图红绿灯无灯态/倒计时 | 数据有、渲染未开 | **项目**（未启用）+ 部分 SDK 能力待验 | 【较可能】 |
| 7 | 只能搜当前城市，外地搜不到 | 真实回归 | **项目**（三段式丢了全国路径） | 【确认】结构；【较可能】具体失败点 |

---

## 1. 退出导航后：路线残留 + 单指不能拖

### 1.1 现象（截图 1）

- 界面已是地图浏览态（顶栏「返回/演示/搜索目的地/设置」都在，左下只有限速牌），说明 `navActive=false`；
- 地图上仍有两个百度自绘的**路线对比气泡**（"更近 慢8分钟 多18个 少1.1公里"、"更近 慢10分钟 多28个 少3.5公里"）与路线残段；
- 单指无法拖动地图。

### 1.2 代码事实

`BaiduNavSource.stop()` 目前只做：

```kotlin
MapSceneController.restoreCruiseScene("pre-destroy")   // 车标层 + 结果层 + 2D + MAP_DAY
manager?.onPause()/onStop()/onDestroy(false)
restoreCruiseScene("post-destroy") / 600ms 后 "verify"
```

`MapSceneController.restoreCruiseScene()` 只调用了：

- `setCarLogoVisible(false)`
- `showCarResultLayer(false)`
- `setMap2DLook(true)`
- `setDayNightMode(MAP_STYLE_TYPE_MAP_DAY)`

**没有**清理路线图层，也**没有**退出导航图层模式。全仓检索确认：

```
grep -c setNaviMapMode / setLayerMode / clearLayer / removeRoute / setIsOnlyDisplayMainRoute  → 全部 0
```

而我们的 `NavUiState` 在 stop 时被重置为空，所以**我们自己的 Polyline 已经被移除**——截图 1 里的线和气泡只能来自引擎层。

### 1.3 判断

- 路线与气泡残留：【确认】，因为 SDK 的路线图层（`MapParams.Const.LayerType.MAP_LAYER_TYPE_ROUTE = 10`）与路线对比气泡属于引擎层，`onDestroy(false)` 不负责清它们；
- 单指不能拖：【较可能】引擎仍停在导航图层模式。SDK 的图层模式常量里 `MAP_LAYER_MODE_BROWSE_MAP = 0`、`MAP_LAYER_MODE_ROUTE_GUIDE = 3`，`BNMapController` 提供 `getLayerMode()/setLayerMode(int)`、`clearLayer(int)`、`showLayer(int,boolean)`——我们一个都没用。

### 1.4 修复方向

在 `stop()` 的 `post-destroy` 阶段追加（全部包 `runCatching` + 打点）：

```kotlin
c.showLayer(MAP_LAYER_TYPE_ROUTE /*10*/, false)   // 或 clearLayer(10)
c.setLayerMode(MAP_LAYER_MODE_BROWSE_MAP /*0*/)   // 退出导航图层模式
```

并把 `getLayerMode()` 的值打进日志，用于确认"退出后是否真的回到 0"。

### 1.5 影响面

`MapSceneController` 一处；不动 UI、不动导航启动链路。风险是 `clearLayer` 用错图层常量——所以优先用 `showLayer(10,false)`（可逆、语义明确），并且只在 `stop()` 后调用。

---

## 2. 导航中单指滑动地图

### 2.1 现在是"谁在拦"

- 单指平移受 `UiSettings.isScrollGesturesEnabled` 控制；双指缩放/旋转受另外两个开关控制。
- 现象是"双指可用、单指不可用"，精确对应**只有 scroll 这个开关是关的**。
- 我们三处 `setInteractive(...)` 在导航期传的都是 `true`（`interactive = showStatic = mapSettled`）。
- 2.6.3 起我们在**父容器 `dispatchTouchEvent` 的 ACTION_DOWN** 里强开三个开关，并打了 `[GESTURE]` 日志——但**这一版从未在真机上导出过该日志**，所以无法判断是"Sdk 关了"还是"引擎忽略平移"。

### 2.2 两种可能，结论不同

| 分支 | 判断依据 | 说明 |
|---|---|---|
| A. 开关被 SDK/引擎置回 false | `[GESTURE] down scrollWas=false` | 我们的强开时机正确，但仍被更晚的帧覆盖 → 需要"每次 MOVE 也强开"或"暂停引擎的开关写入" |
| B. 开关是 true，引擎层忽略平移 | `[GESTURE] down scrollWas=true` 且拖不动 | 属于导航地图模式的行为，SDK 对外没有公开"允许平移"开关；只能自己接管单指拖动做**程序化平移** |

### 2.3 SDK 能力边界（已核实的部分）

- 导航 SDK 里**没有任何类引用 `ScrollGestures`**（全量字节码检索），说明它不通过 UiSettings 关手势；
- `BNMapController` 有 `handleSingleTouch(Object)`，暗示导航自己有一套单指处理；
- 没有找到"允许/禁止平移"的公开开关；`setInterruptOverviewAutoZoom` 管的是相机回缩，不是手势。

### 2.4 修复方向

1. 先把 `[GESTURE]` 日志拿到（一次拖动即可），据此选 A 或 B；
2. A → 在 `dispatchTouchEvent` 的 ACTION_MOVE 里也断言一次；
3. B → 接管单指：DOWN 记起点、MOVE 用 `Projection.fromScreenLocation` 换算并 `setMapStatus(newLatLng(...))` 平移；**必须只在导航态启用**，且要在检测到"引擎自己也平移"时退让（否则双倍位移）。

### 2.5 影响面

分支 B 会改变触摸处理，属于 INV-4 的敏感区（不得新增消费触摸的遮罩层）——实现要挂在 `AndroidView` 的触摸回调上，不加 Compose 层。

---

## 3. 一键归中 + 首页小地图跟随

### 3.1 代码事实

- `MapChrome` 顶栏只有 收起/演示/搜索/设置 四个控件，**没有归中按钮**；
- 首页小地图与地图页是**同一个 `TextureMapView`**（`MapTransitionLayer` 只做缩放/位移），相机是同一份；
- "跟随"逻辑（`MapScreen` 的 recenter effect）只在 **经纬度变化** 时触发，用户手动拖走后位置没变，所以相机不会自己回来；
- 收起地图（`mapExpanded=false`）时没有任何相机动作，于是小地图停在用户拖到的位置。

### 3.2 判断

纯功能缺口，与 SDK 无关。`【确认】`

### 3.3 修复方向

1. `MapChrome` 右下（限速牌上方或右下角）加"归中"按钮，图标用定位符号；
2. 新增 `recenterKey: Int` 参数贯通到 `MapLayer`，点击时 +1，effect 里 `animateMapStatus(newLatLngZoom(当前位置, 当前zoom))`；
3. 收起地图时（`mapExpanded → false`）也 +1，让小地图回到车；
4. 注意与用户手势的关系：归中是一次性动作，不做持续跟随（持续跟随已有 `follow` 死区逻辑）。

### 3.4 影响面

`MapScreen`（参数+effect）、`CruiseScreen`（状态+调用）、`MapChrome`（按钮）。不改定位层。

---

## 4. 驾驶态 UI 可读性

### 4.1 现状（代码实测值）

| 元素 | 当前 | 问题 |
|---|---|---|
| 转向卡图标 | 46dp 矢量、描边 0.155×尺寸 | 视觉重量够，但**卡片整体偏小**，距离 34sp 与图标没形成层级 |
| 转向距离/路名 | 34sp / 13sp | 路名偏小，高速上难读 |
| 车道胶囊 | 38×44dp，图标 26dp，描边 0.16 | **组合方向（直行+右转）在同一盒里分叉画，26dp 下主干与分支几乎并在一起** |
| 速度 | 26sp + "KM/H" 8sp | 驾驶时偏小，8sp 几乎不可读 |
| 剩余时间/里程/到达 | 15sp / 11sp | 偏小 |
| 总览/退出 | 12sp 文字胶囊，内边距 12×6（约 30dp 高） | **点击区域小于 48dp**，行驶中易点错 |
| 顶栏按钮 | 42dp | 勉强达标 |

### 4.2 判断

设计问题 + 实现参数问题，与 SDK 无关。`【确认】`

车道图标"糊在一起"的**具体原因**：`forkPath()` 把主干放在 0.36（或 0.64）、分支从 0.74 起，在 26dp 盒子里主干与分支间距约 26×0.38 ≈ 10dp，而描边宽 = 26×0.16 ≈ 4.2dp，两条 4.2dp 的粗线相距 10dp，视觉上黏连。

### 4.3 修复方向（不是统一放大）

1. **车道胶囊**：38×44 → **46×54dp**，图标 26 → 32dp，但**描边比例从 0.16 降到 0.125**（粗线变细一档），并把主干与分支的横向间距从 0.38 拉到 0.44；组合方向改成"主干居中 + 分支 45° 分叉"，保证最小间隙 ≥ 6dp；
2. **转向卡**：图标 46 → 56dp；距离 34 → 40sp；路名 13 → 15sp；卡片内边距 16×12 → 18×14；
3. **速度**：26 → 34sp，KM/H 8 → 10sp；
4. **ETA 行**：15/11 → 19/13sp；
5. **总览/退出**：文字 12 → 14sp，内边距 14×9，最小高度 44dp、最小宽度 72dp；
6. 对比度：把次要信息从 `muted` 提到 `text.copy(alpha=0.78)`，只在真正次要的地址行保留 `dim`。

### 4.4 影响面

纯 UI，集中在 `NavHud.kt`。要检查的是**放大后是否遮挡地图**：转向卡 + 车道行目前占顶部约 126dp，放大后约 160dp；需要确认在 1080×2340 上仍留出足够地图面积（可考虑把车道行改为与转向卡同一行的右侧，或在车道多于 5 条时横向滚动）。

---

## 5. 导航中仍显示备选路线

### 5.1 现象（截图 3）

正式导航时，除了主路线，还有一条暗色备选路线与"更近/更远 慢7分钟"气泡。

### 5.2 SDK 能力（已核实）

`com.baidu.navisdk.comapi.routeguide.BNRouteGuider` 有：

```
setIsOnlyDisplayMainRoute (Z)Z
```

即 **"只显示主路线"是 SDK 提供的开关，默认关闭**。另有 `IBNProfessionalNaviSetting.enableRouteSort(boolean)`、`set3TabShow(boolean)` 等展示项。

### 5.2 判断

- 百度原生导航**默认会展示备选路线**（这是它的产品行为，不是 bug）；
- 我们**从未调用** `setIsOnlyDisplayMainRoute(true)`（全仓 0 处），所以保持默认 → 出现多路线。`【确认】` 属项目未配置，而非 SDK 限制。

### 5.3 修复方向

在 `onStart` 成功后调用：

```kotlin
BNRouteGuider.getInstance().setIsOnlyDisplayMainRoute(true)
```

并打点返回值。恢复时（stop）可置回 false，避免影响下次。

### 5.4 影响面

一处调用；风险是部分版本忽略了主路线之外的高亮（如"更优路线"提示），需要在真机确认"不显示备选后，绕行建议是否还能收到"。

---

## 6. 导航地图的红绿灯灯态与倒计时

### 6.1 已确认的事实

1. **数据是有的，而且我们已经拿到**：`IBNRouteGuideManager.TrafficLightListener.onTrafficLightUpdate(ArrayList<BNTrafficLight>)`，我们目前用它驱动**自己的**胶囊：

```kotlin
NavTrafficLight(color(detail.color), detail.countdownTime.takeIf { it > 0 })
```

2. **地图侧的开关我们从未打开**：`IBNProfessionalNaviSetting.setMapTrafficLightEnable(boolean)` 全仓 0 处调用；
3. 截图 2 里路线上的两个红色圆圈（带灯形图标和"0"）是**引擎自绘的红绿灯标记**，但没有灯态/倒计时，与"开关未开"一致。

### 6.2 判断

- "SDK 是否提供数据"：【确认】提供，且我们能收到（灯态 + 倒计时）；
- "地图为什么不画"：【较可能】因为 `setMapTrafficLightEnable` 未开启；也可能是该开关只控制"是否显示灯组图标"，倒计时需要应用自己画（SDK 侧渲染能力**未知**，需真机验证）。

### 6.3 不能下的结论

不能断言"百度不提供"——数据链路已被我们自己的胶囊证明。也不能断言"开了开关就有倒计时"，那需要真机。

### 6.4 修复方向

1. `onStart` 后调用 `setMapTrafficLightEnable(true)`，与 `setIsOnlyDisplayMainRoute` 同一批；
2. 若开启后仍无倒计时 → 结论就是"SDK 只画灯、不画倒计时"，此时可选：
   - 保持现状（我们的胶囊在底部显示灯态 + 倒计时）；
   - 或把倒计时做成地图上的贴片覆盖（需要把 `BNTrafficLight` 的位置信息投影到屏幕，成本和遮挡风险都要评估）。

### 6.5 影响面

一处调用 + 一次真机验证。若走"地图贴片"方案，会影响导航 HUD 的视觉层，需单独评审。

---

## 7. 搜索只能搜当前城市（回归）

### 7.1 代码事实（当前三段式）

```kotlin
runNearby(q, center, seq)            // searchNearby：当前位置 5km，距离升序，20/页
  └─ 空 → runCity(q, city, …)        // searchInCity：city = 当前城市, cityLimit(false), 20/页
       └─ 空 → runSuggestion(q, city, …)   // SuggestionSearch: .city(city) , citylimit(false)
```

关键点：**第 3 段把 `city` 设成了当前城市**（`.city(inCity.ifBlank { "全国" })`，`inCity` 就是反地理编码得到的当前城市）。只有 `city` 为空时才会退成"全国"——也就是"反地理编码失败反而能搜全国"，这本身就是个反证。

### 7.2 为什么"小地点能搜、外地搜不到"

- 小地点变好，是因为第 1 段换成了 `searchNearby`（距离升序、20 条），**覆盖了原来补全接口漏掉的附近 POI**；
- 外地变差，是因为整条链路里**没有任何一段是真正"全国 POI 检索"**：
  - `searchNearby` 只在 5km 内（`radiusLimit` 未开，但中心是当前位置，境外城市不可能命中）；
  - `searchInCity` 的城市参数是当前城市，`cityLimit(false)` 只是"允许超出城市"，不改变它仍以该城市为主检索的事实；
  - `requestSuggestion` 是**关键词补全**，且 city 参数仍是当前城市——补全结果受城市强烈影响，返回条数上限也只有十余条。

### 7.3 三个接口的真实范围（据 SDK 语义 + 本项目实测）

| 接口 | 范围 | 排序 | 条数 |
|---|---|---|---|
| `searchNearby` | 以给定点为中心、半径内（`radiusLimit=false` 时可外溢） | 可指定距离升序 | 20/页，多页 |
| `searchInCity` | 指定城市为主，`cityLimit(false)` 允许外溢 | 综合相关度 | 20/页，多页 |
| `requestSuggestion` | 关键词补全，city 影响强烈，`citylimit(false)` 不强制限制 | 相关度 | ≤10 左右 |

### 7.4 用户三种输入的预期表现（当前）

| 输入 | 当前表现 | 期望 |
|---|---|---|
| "新街口"（本地） | 附近命中，正常 | 正常 |
| "上海外滩" | 附近 0 → 南京城内检索多半 0 → 补全被城市带偏 → 很可能空 | 应命中外滩 |
| "外滩"（外地地名） | 同上，更差 | 应能全国命中 |

### 7.5 判断

- "是否被限制在当前城市"：【确认】第 2、3 段都以当前城市为参数；
- "三段式是否导致退化"：【确认】结构上丢了全国路径（旧版本第 1 段是 `city("全国")` 的补全，天然全国）；
- "为什么外地一个都没有"：`【较可能】` 是"补全在城市约束下返回空"或"第 2 段返回了本地噪声结果、于是永远不走第 3 段"。这两种都需要一条 `[SEARCH]` 日志区分（我们已有 `nearby/city/suggestion n=` 打点）。

### 7.6 修复方向（保留附近能力，恢复全国）

推荐组合，而不是退回旧逻辑：

1. **第 3 段的 city 改成"全国"**：`runSuggestion` 用 `"全国"`（或干脆不传 city），这是最小改动、直接恢复全国；
2. **加"城市识别"**：从 query 里识别城市前缀（如"上海 外滩"/"上海外滩"），命中时用该城市走 `searchInCity`，命中率会明显高于纯全国补全；
3. **加范围切换 UI**："附近 / 全国"两个 chip。附近=当前三段式前两段；全国=补全（全国）+ 按识别城市检索。这是最可控、也最符合"两种能力都不能丢"的做法；
4. 顺带修一个逻辑缺陷：第 2 段返回非空就终止，即使结果明显不相关——建议第 3 段**不只在为空时触发**，而是在"第 2 段结果与 query 的城市意图不符"时也触发（实现上可先做简单版：query 含外地城市名 → 直接走城市识别分支）。

### 7.7 影响面

`NavSearchScreen` 一段逻辑 + 一个 UI chip；不改 `SearchHistoryStore`、不改算路链路。风险是"全国结果里混入远处同名地点"——用距离与城市标签展示已经能区分（2.7.0 已加）。

---

## 8. 需要真机/日志才能定论的清单

| # | 需要什么 | 能定什么 |
|---|---|---|
| 1 | 退出导航后 `[SCENE] restore(...)` 与 `getLayerMode()` 的值 | 引擎是否仍处于 ROUTE_GUIDE 模式 |
| 2 | 导航中拖动的 `[GESTURE] down scrollWas=?` | 单指失败是"开关被关"还是"引擎忽略" |
| 5 | 调 `setIsOnlyDisplayMainRoute(true)` 后的真机表现 | 是否只剩主路线、绕行提示是否还在 |
| 6 | 调 `setMapTrafficLightEnable(true)` 后看地图 | SDK 是否自绘灯态/倒计时 |
| 7 | 一次 `[SEARCH]` 日志（搜"上海外滩"） | 是第 2 段给了噪声，还是第 3 段被城市带偏 |

---

## 9. 建议的实施顺序（待确认后执行）

1. **P1 退出清理**（问题 1）：图层 + 图层模式，一次真机即可验证，且能顺带回答"手势是否跟着恢复"；
2. **P2 三处 SDK 开关**（问题 5、6 + 问题 2 的 A 分支）：`setIsOnlyDisplayMainRoute` / `setMapTrafficLightEnable` / 手势断言，改动小、收益直观察；
3. **P3 归中与首页跟随**（问题 3）：纯项目功能，无 SDK 风险；
4. **P4 驾驶态 UI**（问题 4）：纯 UI，建议先出一版尺寸方案给你看，再落地；
5. **P5 搜索全国化**（问题 7）：先做"第 3 段全国 + 城市识别"，范围切换 UI 视你的产品意见再定。

以上五项互不耦合，可以逐项做、逐项真机验证，不必等全部完成。

---

## 10. 一句话回答你的几个直接疑问

- **单指滑动是 SDK 限制吗？** 现在还不能定。SDK 没有公开的"允许平移"开关，但我们自己的 UiSettings 是开的；需要一条日志区分"被关"与"被忽略"。若是后者，可以自己接管单指拖动实现。
- **备选路线是 SDK 默认行为吗？** 是默认展示，但 SDK 提供了 `setIsOnlyDisplayMainRoute(true)`，我们没调 → 属项目未配置。
- **导航红绿灯数据有吗？** 有，而且我们已经在用（驱动底部胶囊）；地图上不显示是因为 `setMapTrafficLightEnable` 从未开启，开启后是否带倒计时需真机确认。
- **搜索是被限制在当前城市吗？** 是。第 2、3 段都以当前城市为参数，整条链路没有全国路径——这是"小地点变好、外地变差"的直接原因。
