# Velora 导航问题分析报告

- 日期：2026-11-13
- 当前分析基线：`<workspace>` 工作树，版本 `2.3.6 / versionCode 19` 的源码与构建产物
- 输入证据：用户提供的两张路线规划截图（南京南，路线 1 与路线 3），以及当前代码
- 本轮状态：**仅分析、定位、制定计划；未修改任何业务代码或配置文件**
- 不在本次范围：红绿灯胶囊、车道显示（等待路试反馈）；仪表盘限速显示（已修复，保持不动）

---

## 0. 结论摘要

| 编号 | 问题 | 初步结论 | 定性 |
|---|---|---|---|
| 1 | 路线规划后比例尺过大 | `fitRoute` 被放在 `AndroidView.update` 的侧效应中执行，缺少地图首帧/布局校验和失败重试；`fittedRoute` 无条件写入；没有路线点合法性校验；搜索页还复用了首页/详情页的通用相机 effect | 代码层已确认存在缺陷；路线 3 的具体触发点需日志验证 |
| 2A | 点击开始导航闪退 | 上一轮的 null guard、AppCompat 主题和 guideView 宿主修复没有消除真实导航闪退。已确认的高风险点：路线计划 `SUCCESS` 就允许启动、选路异步未完成即启动、搜索页第二个 `TextureMapView` 销毁与 guide 启动并发、真实导航 + `ADD_MAP=false` 从未验证 | 需要真实 crash 栈最终定性；代码风险已确认 |
| 2B | 只能搜索当前城市 | 代码强制反地理编码当前城市，并只调用 `PoiSearch.searchInCity`；没有 `cityLimit(false)`，没有全国 Sug，没有城市选择器 | **代码/产品设计疏漏**，不是百度权限不足 |

---

## 1. 证据范围与限制

### 1.1 已确认的事实

1. 当前搜索页在选中 POI 后，用 `MapLayer` 绘制路线，并传入 `fitRoute = navState.route.isNotEmpty()`。
2. `MapLayer` 与首页/详情页共用 `LiveBaiduMap`，因此搜索页同时继承了首帧 zoom、详情 zoom 过渡和 GPS recenter 等相机 effect。
3. 路线 fit 在 `AndroidView.update` 中执行，且在调用 `animateMapStatus` 后立即把 `fittedRoute = route`，没有检查调用是否真正生效。
4. 开始导航按钮在路线计划 `MSG_NAVI_ROUTE_PLAN_SUCCESS` 后即可点击，不需要等待 `MSG_NAVI_ROUTE_PLAN_TO_NAVI`。
5. 点击开始导航后，搜索页的 `MapLayer` 被移除，同时 `NaviGuideHost` 创建并挂载百度 guideView；两者可能在同一个 Compose 帧内发生生命周期变化。
6. 当前 `BaiduNavSource.startGuide` 使用 `IS_REALNAVI=true`、`ADD_MAP=false`；Phase 0 探针的 B 方案验证使用的是模拟导航，未验证这组真实导航参数。
7. 搜索页的搜索流程要求 `gpsHasFix`，必须通过逆地理编码得到当前城市后才发起 `searchInCity`。
8. `NavSearchScreen` 没有设置 `PoiCitySearchOption.cityLimit(false)`，也没有使用 `SuggestionSearch` 的全国模式。

### 1.2 未确认/缺少的证据

- 没有 2.3.6 在本机的 crash logcat、Java stack 或 native tombstone，因此导航闪退的最终根因尚未锁定。
- 没有路线 3 的实际 bounds、点数、首尾点和选中索引日志，因此比例尺问题无法区分“fit 未生效”和“fit 到异常 bounds”。
- 没有真车环境下 `ADD_MAP=false + IS_REALNAVI=true` 的可用性结论。

### 1.3 本轮不做的事

- 不修改 `LimitSign`、`CruiseViewModel`、百度 Provider 的限速链路。
- 不调整首页/详情页的共享元素缩放、¼ 快照模糊、DstOut、zoom 连续或 120fps 动画。
- 不修改当前 MiMo 直连 TTS、巡航 AK、地图 AK。
- 不在未拿到 crash 栈前直接改导航启动代码。

---

## 2. 问题一：路线预览比例尺异常

### 2.1 现象

用户截图：

- 路线 3（39 公里 / 44 分钟）选中后，地图显示南京、扬州、镇江、马鞍山、芜湖、宣城等大范围区域，路线只显示为局部一小段，比例尺明显过大。
- 路线 1（27 公里 / 47 分钟）选中后，地图能显示从仙林到南京南站的完整路线，比例尺符合预期。

### 2.2 调用链

```text
NavSearchScreen 选中 POI
  -> source.plan(start, end, uid)
  -> BaiduNavSource.captureRoute() 取 routeInfoLatLngLists
  -> NavSearchScreen MapLayer(
         route = navState.route,
         fitRoute = navState.route.isNotEmpty()
     )
  -> MapScreen.LiveBaiduMap.update
     -> 构造 LatLngBounds
     -> animateMapStatus(newLatLngBounds(bounds, 120, 120), 300)
     -> fittedRoute = route
```

关键位置：

- 搜索页传参：[NavSearchScreen.kt:163](file:///<workspace>/app/src/main/java/com/zouhu/speedlimit/ui/nav/NavSearchScreen.kt#L163)、[NavSearchScreen.kt:173](file:///<workspace>/app/src/main/java/com/zouhu/speedlimit/ui/nav/NavSearchScreen.kt#L173)
- `fittedRoute` 状态：[MapScreen.kt:357](file:///<workspace>/app/src/main/java/com/zouhu/speedlimit/ui/screen/MapScreen.kt#L357)
- 首次相机：[MapScreen.kt:454](file:///<workspace>/app/src/main/java/com/zouhu/speedlimit/ui/screen/MapScreen.kt#L454)
- GPS recenter：[MapScreen.kt:490](file:///<workspace>/app/src/main/java/com/zouhu/speedlimit/ui/screen/MapScreen.kt#L490)
- fit 逻辑：[MapScreen.kt:571](file:///<workspace>/app/src/main/java/com/zouhu/speedlimit/ui/screen/MapScreen.kt#L571)

### 2.3 已确认的代码缺陷

| 缺陷 | 位置 | 说明 |
|---|---|---|
| fit 依赖 `AndroidView.update` 的副作用 | `MapScreen.kt:571` | `update` 只保证 Compose 侧有变化，不保证地图已经首帧、已经测量布局、`animateMapStatus` 会被 SDK 接受 |
| fit 调用失败也会写 `fittedRoute` | `MapScreen.kt:577` | 一旦写入，后续同一条路线不会再次 fit；路线 3 可能永远停留在错误视野 |
| 没有路线点合法性/范围检查 | `MapScreen.kt:570-576` | 任意一个越界点或错误点都会放大 bounds，产生截图 1 的大范围 |
| fit 只由布尔值触发，没有路线 key | `NavSearchScreen.kt:173` | 路线 1/2/3 切换、相同点数复用、地图重建时没有明确的“必须重新 fit”信号 |
| 搜索页复用首页/详情页的相机 effect | `MapScreen.kt:454/490` | 首次 zoom、detail zoom 过渡、GPS recenter 与 route fit 相互竞争 |
| 没有 fit 完成后的状态校验 | 整个 `LiveBaiduMap` | 没有比较 fit 前后的 `MapStatus`，无法判断是否真的到达目标 bounds |

### 2.4 推测原因（按可能性排序）

1. **route 3 的 bounds 或点集异常**  
   最符合截图：fit 到了一条跨度过大的路线/异常点，导致地图缩到省级范围；由于折线远端在屏幕外，只看到局部线段。需要打印每条路线的经纬度范围才能确认。
2. **fit 发生在首帧或布局完成之前**  
   `animateMapStatus` 可能被地图 SDK 忽略，但 `fittedRoute` 已经写入，之后不再重试；地图保持初始/默认视野。
3. **路线索引与几何错位**  
   `selectRoute(index)` 立即把本地 `routePaths[index]` 写入 state，而 SDK 的 `selectRoute` 回调是异步的；如果 tabs、paths 数量或顺序不一致，地图可能拿到另一条路线。
4. **相机 effect 竞争**  
   `LaunchedEffect(interactive, hasFix)` 的 GPS recenter 可能在 fit 后运行；虽然它保留 zoom，但如果 fit 本身未成功，就会把地图留在默认 zoom/中心。
5. **路线数据坐标系统不一致**  
   路线点被标注为 bd09 并直接绘制；如果某条路线混入 WGS84/GCJ02 点，局部可能看起来正常，但 bounds 会异常；需要日志验证。

### 2.5 需要验证的数据

建议在临时诊断构建中打印以下内容（不改 UI、不改业务）：

```text
selectedRouteIndex
routeTabs.size
routePaths.size
每条路线：
  pointCount
  firstPoint / lastPoint
  minLat / maxLat / minLng / maxLng
  routeTabInfos[i].routemMD5 / length / passTime
MapStatus before fit:
  target / zoom
MapStatus after fit:
  target / zoom
firstFrameDraw / view.width / view.height
```

判定标准：

- 39 公里路线的经纬度跨度如果超过几十公里，优先排查异常点/索引错位。
- 如果 fit 前后 `MapStatus.zoom` 没有变化，优先排查地图未首帧或 `animateMapStatus` 未生效。
- 如果路线 3 的点集首尾与用户选中路线不一致，优先排查 `routePaths` 与 tabs 的对应关系。

### 2.6 推荐修复方案

**推荐方案：搜索页专用路线预览相机控制器，不直接复用首页/详情页的 fit 副作用。**

| 步骤 | 修改点 | 说明 | 影响 |
|---|---|---|---|
| P1-1 | `NavSearchScreen` / `MapLayer` 增加稳定的 `routeFitKey` | 例如选中索引 + 点数 + first/last，或 SDK 路线 MD5；路线切换一定变化 | 只影响预览地图调用参数 |
| P1-2 | `LiveBaiduMap` 将 fit 从 `update` 侧效应移到可重试的 effect | 在 `firstFrame && hasFix && view.width>0` 后 fit；fit 成功才记录 key | 解决首帧/布局竞态 |
| P1-3 | 校验路线点 | 过滤非 finite、越界、明显离群点；异常时用起点/终点/有效点做保守 bounds | 防止异常路线把视野拉到全省/全国 |
| P1-4 | 避免相机 effect 竞争 | 预览期间禁止 GPS recenter 覆盖 fit，或 recenter 后重新 fit | 保持 fit 结果 |
| P1-5 | 选中路线时立即更新 `routeFitKey` | 不依赖列表对象相等；路线 1/2/3 每次切换都重新 fit | 解决“选中了但地图没变” |
| P1-6 | 真机回归 | 路线 1/2/3、反复搜索、关闭再开、有无 GPS、手动缩放后再切换 | 三条路线都应稳定填满预览区 |

**备选方案**：如果诊断证明 route 3 数据本身异常，则在 `BaiduNavSource.captureRoute` 中修正路线索引/点集，而不是在 UI 层强行 fit。这个方案更根本，但需要先拿到实际 bounds 日志。

**边界要求**：上述修改只能作用于导航搜索页的预览地图，不得改动首页/详情页的共享缩放、模糊、DstOut 和 zoom 连续逻辑。

---

## 3. 问题二 A：点击开始导航闪退

### 3.1 现象

- 路线规划成功，三条路线卡片正常显示。
- 点击“开始导航”后应用直接回到桌面，没有可用的站内错误提示。
- 具体是 Java 异常还是 native crash 尚未确认。

### 3.2 启动调用链

```text
NavSearchScreen "开始导航"
  -> source.startGuide(simulate = false)
  -> BaiduNavSource.startGuide
     -> manager.onCreate(activity, BNGuideConfig)
     -> _guideView.value = view
     -> NaviGuideHost 挂载 view（alpha=0，位于主地图下方）
     -> startWhenLaidOut 等待 attach/布局
     -> manager.onStart()
     -> manager.onResume()
  -> onStartNav()
     -> showSearch = false
     -> 搜索页 MapLayer 销毁
     -> NavHud 显示
```

关键位置：

- 开始按钮：[NavSearchScreen.kt:214](file:///<workspace>/app/src/main/java/com/zouhu/speedlimit/ui/nav/NavSearchScreen.kt#L214)
- 路线成功/TO_NAVI：[BaiduNavSource.kt:184](file:///<workspace>/app/src/main/java/com/zouhu/speedlimit/data/nav/BaiduNavSource.kt#L184)
- 选路：[BaiduNavSource.kt:235](file:///<workspace>/app/src/main/java/com/zouhu/speedlimit/data/nav/BaiduNavSource.kt#L235)
- `startGuide`：[BaiduNavSource.kt:290](file:///<workspace>/app/src/main/java/com/zouhu/speedlimit/data/nav/BaiduNavSource.kt#L290)
- `onCreate`：[BaiduNavSource.kt:316](file:///<workspace>/app/src/main/java/com/zouhu/speedlimit/data/nav/BaiduNavSource.kt#L316)
- guide 宿主：[CruiseScreen.kt:150](file:///<workspace>/app/src/main/java/com/zouhu/speedlimit/ui/screen/CruiseScreen.kt#L150)
- 搜索页移除：[CruiseScreen.kt:473](file:///<workspace>/app/src/main/java/com/zouhu/speedlimit/ui/screen/CruiseScreen.kt#L473)

### 3.3 已确认的代码风险

| 风险 | 位置 | 说明 |
|---|---|---|
| **SUCCESS 就允许启动** | `BaiduNavSource.kt:184-193` | `routeReady = true`、`onResult(true)` 在 `MSG_NAVI_ROUTE_PLAN_SUCCESS` 就发生；没有等待 `MSG_NAVI_ROUTE_PLAN_TO_NAVI` |
| **选路回调未完成即可启动** | `BaiduNavSource.kt:235-258` | 本地 `_state.route` 立即更新，SDK `selectRoute` 的 `onSelectComplete` 可能尚未回调 |
| **搜索页地图销毁与 guide 启动并发** | `CruiseScreen.kt:473`、`NaviGuideHost` | 搜索页有第二个 `TextureMapView`；点击开始后该地图销毁，同时 guide 创建/启动；Phase 0 探针没有覆盖这个组合 |
| **真实导航 + ADD_MAP=false 未验证** | `BaiduNavSource.kt:311` 附近 | G0 探针使用模拟导航；真实导航可能要求地图实例或不同的初始化顺序 |
| **guideView 隐藏且位于地图下方** | `CruiseScreen.kt:150` | alpha=0 是否能满足真实导航的 native 渲染/生命周期要求，未验证 |
| **缺少崩溃诊断** | 全局 | 没有针对 Java crash 的文件日志/上报；native 崩溃只能靠 logcat/tombstone |

### 3.4 推测原因（按可能性排序）

1. **路线状态时序问题**：SUCCESS 后过早启动，SDK 内部 RoutePlanModel/导航状态尚未完成，`onCreate/onStart` 触发 native crash。
2. **双地图生命周期冲突**：搜索页的 `TextureMapView` 在 guide 启动前后被销毁，百度地图/导航 native 层发生资源冲突。
3. **真实导航不支持 `ADD_MAP=false`**：B 方案只在模拟导航验证过；真实导航可能必须提供地图 View 或使用专业导航 View。
4. **guideView 不可见/被覆盖**：alpha=0、位于主地图下方，可能不满足真实导航渲染要求。
5. **百度导航内置 TTS**：项目没有引入 `NaviTts`，真实导航可能尝试初始化内置 TTS；我们使用 MiMo 直连语音，两者机制未协调。
6. **主题/Activity 仍不满足某些 layout 要求**：虽然已使用 AppCompat，真实导航可能还要求 MaterialComponents 或特定主题属性。

### 3.5 诊断矩阵

在未拿到 crash 栈前，建议先做**只加日志、不改业务**的诊断包，按以下变量逐一隔离：

| 变体 | 临时改动 | 目的 |
|---|---|---|
| A | 保持当前真实导航 | 复现并抓 crash |
| B | 临时 `IS_REALNAVI=false` | 若 B 不崩，问题在真实导航/TTS；若 B 也崩，问题在 guide 宿主/主题/地图 |
| C | 等 `MSG_NAVI_ROUTE_PLAN_TO_NAVI` 后再启用开始按钮，并延迟 300–500ms | 验证路线状态时序 |
| D | 启动前先销毁搜索页地图，等待一帧；或改用主地图预览 | 验证双地图冲突 |
| E | guideView 改为可见/alpha=1，或移到地图上方 | 验证隐藏视图/位置 |
| F | 使用 `ADD_MAP=true` 或专业导航 View | 验证 B 方案在真实导航是否可行 |
| G | 检查/关闭导航内置 TTS | 验证 TTS 初始化 |

每次只改变一个变量，使用同一路线、同一设备、同一构建签名。

### 3.6 日志采集

需要用户或测试设备提供：

```bash
adb logcat -c
adb logcat -v threadtime > navi-crash.log
adb logcat -b crash -v threadtime
adb shell ls /data/tombstones
```

重点过滤：

- `AndroidRuntime`
- `libc`
- `DEBUG`
- `baidu`
- `BNavi`
- `VeloraNav`

判读：

- 如果最后一条是 `VeloraNav: guide onCreate...` 后直接 native 退出，说明是 SDK/native 崩溃。
- 如果出现 Java 异常，栈会直接指出 `BaiduNavSource`、Activity、主题或布局问题。
- 如果 `onCreate` 返回空，当前代码已经会拒绝启动，不应再调用 `onStart`；若仍崩溃，重点看 `onCreate` 内部/native。

### 3.7 推荐修复方向（待日志确认后选择）

| 方向 | 方案 | 影响 |
|---|---|---|
| 启动时序 | 只在 `TO_NAVI` 后启用开始按钮；选路完成前禁止启动 | 启动略慢，降低未完成状态风险 |
| 地图生命周期 | 导航启动前先释放搜索页地图，或搜索预览复用主地图；保证启动时只有一个 TextureMapView 参与 | 需要改搜索页地图宿主，但不动首页转场/模糊 |
| guide 宿主 | 真实导航要求可见时，改为透明可见层或独立 AppCompat 导航宿主 | 可能需要调整导航态布局，需要与前端确认 |
| B 方案可用性 | 如果真实导航 + `ADD_MAP=false` 确认不可用，准备 A 方案（专业导航 View + Velora 胶囊）或 `IBNMapManager` 方案 | 影响导航视觉，但保证可用 |
| 语音 | 明确关闭导航 SDK 内置 TTS，继续 MiMo 直连 | 不改变现有直连架构 |
| 诊断 | 增加 Java 崩溃文件日志与关键生命周期日志 | 不影响正常业务，便于后续定位 |

---

## 4. 问题二 B：目的地搜索只能搜当前城市

### 4.1 已确认的代码事实

[NavSearchScreen.kt:82-119](file:///<workspace>/app/src/main/java/com/zouhu/speedlimit/ui/nav/NavSearchScreen.kt#L82)：

1. 要求 `gpsHasFix`；
2. 使用 `GeoCoder.reverseGeoCode` 从当前定位解析城市；
3. `city` 为空时直接返回“等待定位以确定城市…”；
4. 使用 `PoiCitySearchOption().city(city).keyword(query)` 调用 `searchInCity`；
5. 没有 `cityLimit(false)`，没有全国 Sug，没有城市选择。

因此当前只能搜索当前城市，且没有 GPS 时完全不能搜索。

### 4.2 百度 SDK 与权限结论

百度官方 POI 文档说明：

- `PoiCitySearchOption.city` 是必填字段；
- `cityLimit(false)` 时，当前城市无结果会把召回范围扩大到全国；
- Sug 检索支持把 city 设为“全国”，但官方不建议，因为会降低检索精度；也可设置 `citylimit(false)`；
- Android `PoiSearch` 没有单独的“全国关键字检索”方法，主要提供城市内、周边、矩形区域三类检索。

结论：

- **不是百度权限不足**：当前 Android AK 在 Phase 0 已通过 Search/Sug/POI/UID 验证。
- **不是 SDK 完全不具备能力**：Sug、`cityLimit(false)` 和 Web 地点检索都可以实现全国范围。
- **主要是代码/产品设计疏漏**：当前实现只做了当前城市 POI 检索，并且硬依赖 GPS 城市。

### 4.3 推荐修复方案

| 方案 | 说明 | 优点 | 限制 |
|---|---|---|---|
| A. 最小改动 | `PoiCitySearchOption().cityLimit(false)` | 改动小，本地无结果时可扩到全国 | 当前城市有结果时仍可能优先本地；不解决无 GPS |
| B. 推荐 | 输入时用 `SuggestionSearch` 全国建议，选中后按 UID/坐标算路；POI 城市检索兜底 | 真正支持全国目的地；UID 提高算路准确性 | 需要搜索 UI 增加建议列表和错误状态 |
| C. 体验补齐 | 增加“当前城市/全国”模式或城市选择；无 GPS 也可全国搜索 | 用户意图明确，不依赖定位 | UI 需要调整，需前端确认 |
| D. 备选 | 使用百度 Web 地点检索 `/place/v2/search`（region 可选） | 全国检索能力强 | 需要网络/AK/配额/结果映射，增加维护面 |

推荐组合：**B + C**。先用全国 Sug 解决目的地选择，再保留 `cityLimit(false)` 作为 POI 兜底；城市选择/全国模式用于明确用户意图。

### 4.4 搜索修复计划

| 编号 | 工作项 | 文件 | 验收 |
|---|---|---|---|
| P2B-1 | `PoiCitySearchOption` 增加 `cityLimit(false)` | `NavSearchScreen.kt` | 当前城市无结果时能搜到外城市 |
| P2B-2 | 接入全国 `SuggestionSearch`，选中建议后使用 UID/坐标算路 | `NavSearchScreen.kt`、`BaiduNavSource.kt` | 任意城市目的地可通过建议列表选中 |
| P2B-3 | 增加当前城市/全国模式或城市选择；无 GPS 也能全国搜索 | `NavSearchScreen.kt` | 不再被“等待定位确定城市”阻塞 |
| P2B-4 | 跨城市搜索真机验证 | 真机 | 南京搜外省目的地、无 GPS 搜索均正常 |
| P2B-5 | 结果为空、网络失败、AK 错误的状态显示 | `NavSearchScreen.kt` | 用户能看到明确原因，不静默失败 |

---

## 5. 综合修复计划与优先级

### 5.1 建议顺序

1. **P0 · 诊断（不改业务）**
   - 路线 3 bounds/zoom 日志；
   - 导航启动生命周期日志；
   - 真实 crash 栈/tombstone；
   - 只加日志的调试包，不改 UI。
2. **P1 · 路线比例尺**
   - 路线预览相机控制器、fit key、首帧校验、点集校验、最近相机 effect 隔离。
3. **P2B · 全国搜索**
   - `cityLimit(false)` + 全国 Sug + 城市/全国模式。
4. **P2A · 导航闪退**
   - 根据 crash 结果选择：TO_NAVI 门控、地图生命周期串行、guide 可见性、真实 B 方案回退。
5. **回归**
   - 首页限速/模糊/缩放/胶囊不变；
   - 导航路线 1/2/3、开始/退出/重算、后台恢复；
   - 全国搜索跨城市/无 GPS。

### 5.2 总体验收标准

- 路线 1/2/3 选中后，地图比例尺能完整、合理地展示对应路线；切换路线有明确 fit 变化。
- 点击开始导航不闪退；能进入导航态；退出后地表/HUD/地图正常恢复。
- 当前城市、外城市、无 GPS 场景都能搜索目的地；错误状态可见。
- 首页限速显示、地图模糊/DstOut/共享缩放/zoom 连续/胶囊动画无回归。
- 红绿灯和车道不改，等待后续真车测试。

---

## 6. 严格保持项

- 仪表盘限速显示与限速数据链路：**不改**。
- 红绿灯、车道显示：**不分析、不改**，等待路试反馈。
- 首页/详情页共享元素缩放、¼ 快照模糊、双蒙版、DstOut 边缘、zoom 18/16.604、120fps：**不改**。
- MiMo 直连 TTS、巡航 AK、地图 AK：**不改**。
- 不发布新包、不提交代码，直到计划确认。

---

## 7. 需要补充的证据与确认

1. 当前安装的 APK 是否确为 `2.3.6 / versionCode 19`。
2. 导航闪退的 `logcat -b crash` / `AndroidRuntime` / tombstone；如果无法连接 adb，需要允许我做一个只加日志、不改 UI 的诊断包。
3. 路线 3 的选中索引、路线点数和 bounds；建议先做 P0 日志验证。
4. 全国搜索的产品形态：只做“本地无结果自动扩全国”，还是提供“当前城市/全国”切换/城市选择。
5. 是否接受导航真实 B 方案验证失败后回退到百度专业导航 View（A 方案）。

---

## 8. 证据来源

- 本仓库代码：
  - [NavSearchScreen.kt](file:///<workspace>/app/src/main/java/com/zouhu/speedlimit/ui/nav/NavSearchScreen.kt)
  - [MapScreen.kt](file:///<workspace>/app/src/main/java/com/zouhu/speedlimit/ui/screen/MapScreen.kt)
  - [BaiduNavSource.kt](file:///<workspace>/app/src/main/java/com/zouhu/speedlimit/data/nav/BaiduNavSource.kt)
  - [CruiseScreen.kt](file:///<workspace>/app/src/main/java/com/zouhu/speedlimit/ui/screen/CruiseScreen.kt)
  - [PHASE0_G0.md](file:///<workspace>/docs/PHASE0_G0.md)
- 百度 POI 检索官方文档：<https://lbs.baidu.com/index.php?title=androidsdk/guide/search/poi>
- 百度地点检索文档（cityLimit 说明）：<https://lbsyun.baidu.com/index.php?oldid=14901&title=%E5%9C%B0%E7%82%B9%E6%A3%80%E7%B4%A2>

---

**当前状态：分析完成，等待确认后再实施。**
