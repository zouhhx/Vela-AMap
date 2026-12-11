# Velora 地图功能说明书（2.9.2 基线）

> 交付对象：负责撰写 Velora 总说明书的同学
> 用途：说明「地图这块现在有什么、没有什么、踩过什么坑」，可直接引用，不要写成"自研地图"
> 代码基线：`feature/location-2.8.0` 之上迭代到 **2.9.2 / versionCode 34**（工作区未提交，备份见 §11）

---

## 1. 一句话定位

Velora 的地图 = **百度地图 SDK 9.0.2 的原生地图视图**（底图、道路、POI 全部由百度渲染）
\+ **我们自己的 Compose 界面层**（转向卡、车道胶囊、红绿灯、速度、ETA、顶栏）
\+ **百度导航 SDK**（`ADD_MAP=false`：只跑算路与引导逻辑，不创建它自己的地图）。

**不存在自研地图。** 代码里唯一的"自绘"是 `MapBackdrop`，它只在没有 AK / SDK 不可用时充当占位背景，不是地图。

---

## 2. 版本与依赖

| 项 | 值 |
|---|---|
| 应用版本 | 2.9.2 / 34 |
| 地图与导航 | `com.baidu.lbsyun:BaiduMapSDK_Map-Navi:9.0.2`（**自带地图 SDK，不要再单独加 BaiduMapSDK_Map**） |
| 搜索 | `com.baidu.lbsyun:BaiduMapSDK_Search:9.0.0` |
| AK | `gradle.properties` 的 `baidu.map.ak` → `manifestPlaceholders`；为空则 `BAIDU_MAP_ENABLED=false`，走静态图/占位降级 |

---

## 3. 架构分层与"谁控制相机"

| 层 | 内容 | 谁绘制 / 谁控制 |
|---|---|---|
| 底图 | 道路、POI、水系、标注 | 百度 `TextureMapView`（原生渲染） |
| 地图叠加物 | 车标 `MarkerOptions`、路线 `PolylineOptions` | **百度 overlay API**，我们只提供坐标与样式 |
| 界面层 | 转向卡、车道胶囊、红绿灯、速度、ETA、顶栏、归中按钮 | 我们的 Compose（浮在地图之上，不参与地图绘制） |
| 导航 | 算路、引导、播报、各类回调 | 百度导航 SDK，`ADD_MAP=false` |

**相机所有权（关键概念）**

- 巡航 / 浏览 / 搜索预览：**我们**用 `BaiduMap.setMapStatus(...)` 控制；
- 导航中：**百度导航引擎**控制，我们的相机写入被 `navActive` 门控停掉（否则会和引擎抢相机，表现为地图来回跳）。

---

## 4. 模块地图

| 文件 | 职责 |
|---|---|
| `ui/screen/MapScreen.kt` | `MapLayer`（对外地图组件）/ `LiveBaiduMap`（SDK 视图与相机）/ `MapChrome`（顶栏、限速卡、归中按钮）/ 静态图降级 |
| `ui/screen/CruiseScreen.kt` | `MapTransitionLayer`（主页小地图 ↔ 全屏地图的同一视图缩放位移）/ `MapChromeHost`（地图页 UI 与导航 HUD 宿主）/ `NaviGuideHost`（引导页视图宿主） |
| `ui/nav/NavHud.kt` | 导航 HUD：转向卡、车道胶囊、速度、ETA、「总览/退出」；含全部箭头矢量几何 |
| `ui/nav/NavSearchScreen.kt` | 目的地搜索、结果列表、历史、路线预览 |
| `data/nav/BaiduNavSource.kt` | 算路、引导启停、SDK 回调转 `NavUiState`、生命周期绑定、退出清理 |
| `data/nav/MapSceneController.kt` | 共享地图引擎的场景控制：导航场景进入/退出、日夜配色、图层模式、起终点图层 |
| `data/nav/LaneDrawableMapper.kt` | 车道资源名 → 结构化车道（方向集合 + 是否推荐） |
| `data/nav/NavSentinels.kt` | SDK 哨兵值过滤（限速 500/0、速度 -1 等） |
| `data/nav/NavTrace.kt` | 诊断日志（带前缀，可导出） |
| `ui/component/MapBackdrop.kt` | 无 SDK 时的占位背景（**不是地图**） |
| `data/map/baidu/MapImageCache.kt` | 静态图缓存（`staticimage/v2`，仅降级路径使用） |

---

## 5. 现在有什么（功能清单）

### 5.1 主页地图

- 一张地图贯穿"角落小地图 ↔ 全屏地图"：**同一个 `TextureMapView`** 用 `scaleX/scaleY + graphicsLayer` 缩放位移，不重建、不闪；
- 展开 620ms / 收起 620ms（`SlmEase`），全屏层淡入 527ms；
- 角落态显示的是**同一张图的缩小版**，不是第二张地图、不是截图；
- 首次露出有"从占位过渡到真实地图"的渐显（`mapAlpha` 0.001 → 1）。

### 5.2 地图页控件

| 控件 | 位置 | 说明 |
|---|---|---|
| 收起 | 左上 | 回主页 |
| 演示 | 顶栏 | 应用内模拟导航（假 HUD，不连 SDK） |
| 搜索目的地 | 顶栏 | 进搜索页 |
| 设置 | 顶栏 | 进设置页 |
| 归中 | 右下 | **回到车 + 复位默认比例尺** |
| 限速卡 | 左下 | 点按 = 收起地图 |

### 5.3 手势

- 支持：单指平移、双指缩放、双指旋转、双击放大（地图页；主页角落态只显示不接受手势）；
- 禁用：俯仰（倾角）手势；指南针不显示；3D 建筑关闭；路况图层关闭。

### 5.4 跟随与归中

- 仅在**定位质量 GOOD** 时持续跟随（`follow=true`），网络定位不追（避免 Wi-Fi 跳点把地图甩来甩去）；
- 跟随死区：`max(20m, 精度 × 0.8)`，小于死区不写相机；
- 归中按钮：回中心 **且复位默认比例尺**；
- 收起地图：回中心但**保持当前缩放**（避免展开/收起时缩放跳变）。

### 5.5 搜索与预览

- 主链路：`searchNearby`（当前位置 5km、距离升序、20 条/页）**与** 全国 `requestSuggestion` **并行**，结果按 uid 合并去重（上限 30）；
- 相关性排序：若本地结果名称都不包含关键词（本地噪声），则**全国结果置顶**；否则本地优先；
- 都为空时回落 `searchInCity`（当前城市）；
- 2.5s 超时兜底，`seq` 令牌丢弃过期响应；
- 结果行展示：名称 / 城市·区县 · 距离 / 地址；
- 历史：保存**选中的地点**（非关键词），最多 10 条，按 uid 去重，点一条直接算路。

### 5.6 导航

- 多方案算路、方案切换、开始/退出；
- 导航 HUD：转向卡（矢量箭头）、车道胶囊（矢量图标）、速度、剩余时间/里程/到达时间、「总览」「退出」；
- **总览**：`IBNRouteGuideManager.fullView(true/false)` 切换全程与驾驶视角，默认驾驶视角（`setStartByFullView(false)`）；
- 车道高亮口径：**只有 `_bright` 算推荐**，plain 中性，`_gray` 不推荐；
- 导航红绿灯：接 `IBNRouteGuideManager.TrafficLightListener`，用 `color` + `countdownTime` 驱动底部胶囊；
- 退出：`onNaviGuideEnd` 与用户退出都走 `stop()`，清理分三段（pre-destroy / post-destroy / 600ms verify），**2.9.2 起为无条件执行**。

### 5.7 日夜与配色

- 用户设置：白天 / 夜间 / 跟随系统；由 `MapSceneController.setDayNightMode` 下发；
- SDK 会按钟点自行切换，我们用 `onDayNightChanged` 纠正回用户选择；
- 导航场景与巡航场景各有一套配色常量（`STYLE_MAP_DAY` / `STYLE_NAV_DAY` / `STYLE_NAV_NIGHT`）。

---

## 6. 现在没有 / 不支持

| 项 | 状态 | 说明 |
|---|---|---|
| 导航中单指拖动地图 | **不支持** | 见 §7.1，属架构边界，不是待办 bug |
| 离线地图 / 室内图 / 3D 建筑 | 无 | 未接入 |
| 自定义瓦片或自绘底图 | 无 | 只有无 SDK 时的占位背景 |
| 导航与巡航同屏 | 无 | 导航与地图共用同一张地图 |
| 地图上的自定义业务图层（如限速路段着色） | 无 | 目前只有车标与路线两种 overlay |
| 导航红绿灯的地图原生灯态 | **未启用** | `setMapTrafficLightEnable` 从未调用；接口存在但数据交付未证实（§7.5） |
| 导航中隐藏备选路线 | **未启用** | `setIsOnlyDisplayMainRoute` 存在但未调用（§7.6） |

---

## 7. 踩过的坑（这部分最重要，写总说明书时请如实保留）

### 7.1 导航中单指拖动无效 —— 架构边界

- **现象**：双指缩放/旋转正常，单指平移无反应。
- **已做的尝试**：① 在 `UiSettings` 里确认 `isScrollGesturesEnabled=true`；② 在父容器 `dispatchTouchEvent` 的 DOWN 处强开；③ 程序化 `setMapStatus` 平移；④ 拖动瞬间把图层模式切到 BROWSE —— **全部无效**。
- **判定依据**：触摸确实到达地图（双指有效）；开关确实是开的；程序化写相机也被覆盖；换模式仍不行。说明**导航引导模式由导航引擎独占相机与平移**。
- **结论**：在"外部 `TextureMapView` + `ADD_MAP=false`"这一组合下，这是 SDK 能力边界。**不要写进"待修复"清单**，否则后来人会重复踩。
- **唯一可能的解法**：把导航页交给导航 SDK 自己（独立 Activity），见 §8。

### 7.2 退出导航后的状态残留（反复出现）

- **现象**：退出后仍显示导航配色、目的地图钉、路线/备选线、"大比例尺"。
- **根因（2.9.2 的判断）**：`stop()` 里整段清理被 `if (manager != null)` 包着；只要 `guideManager` 已为 null（SDK 自己结束过引导），清理与相机复位**整段跳过** → 三种残留同时出现，只有重启进程才恢复。
- **2.9.2 的处理**：改为**无条件执行**清理与 `sceneRevision`；另外显式关闭终点图层（`setEndNodeIconVisible(false)` / `setEndNodeNameVisible(false)`）、`setLayerMode(BROWSE_MAP=0)`、`showLayer(路线层=10,false)`。
- **验证状态**：**未真机验证**。

### 7.3 退出后白屏（已定位为自伤，已回滚）

- 2.9.1 为清残留，在退出 0.9s 后**重建 `TextureMapView`**；实测销毁视图会连带拆掉共享引擎的 GL 上下文，新视图拿不到帧 → 持续白屏、只能重启。
- 2.9.2 已回滚为"同一个地图视图始终存在"。
- **给后人的规则：不要把 `AndroidView` 条件化移除或重建。**

### 7.4 导航默认比例尺"先对后缩"

- 现象：进导航瞬间正确（能看到车道），约 1s 后缩小；手动放大后能保持。
- 判断：我们自己在 onStart 后调的 `BNMapController.setLevel(18f)` 用了错误量纲（导航比例尺档位 ≠ 地图 zoom），反而把地图推远。
- 2.9.2 处理：删掉两处 `setLevel`，改为 onStart+1.2s 用**地图 SDK** 写一次 `newLatLngZoom(车, 17.5f)`。
- 验证状态：**未真机验证**。

### 7.5 导航地图上的红绿灯没有灯态/倒计时

- 接口存在且有数据字段（`BNTrafficLight` / `BNLightData`：`color`、`countdownTime`、`direction`、`isMainFlow`）；
- 我们已接 listener 驱动底部胶囊，但**地图上是否自绘灯态取决于 `setMapTrafficLightEnable`，而它从未被调用**；
- 开启后是否带倒计时**未验证**（可能只画图标）。写说明书时建议表述为"接口可用，实际交付待验证"，不要说"百度不提供"。

### 7.6 导航中仍显示备选路线

- 这是百度默认行为；`BNRouteGuider.setIsOnlyDisplayMainRoute(true)` 可以只显主路线，但我们**没启用**。
- 若启用需真机确认副作用（绕行/更优路线提示是否被一并抑制）。

### 7.7 车道图标曾经画错（安全问题，已修）

- 2.6.2 的组合方向映射有硬缺陷：「左+右」被画成「直行+右转」（方向错），其余组合一律画成直行（丢方向）；
- 2.9.0 已抽成纯函数 `laneGlyphFor()` + `LaneGlyph` 枚举，并有 5 条单测锁定映射表；
- 图形几何也做了修正（分支起点 0.74→0.64、45°发散、描边 0.16→0.11、盒子 38×44→46×54、图标 26→32dp）。

---

## 8. 走过但没走通的方向（供"未来方向"章节引用）

**选项 B：把导航页做成独立 Activity**（SDK 官方集成方式，让 SDK 自己管地图/HUD/手势/销毁）

- 2.9.3 先做了"只改一个 flag"的最小验证（`ADD_MAP=true` + 引导页 `zIndex` 提到地图之上），结果出现五类问题：地图停在北京市、双 HUD 重叠、退出残留、原生设置面板上滑闪退、第二次导航无图；
- 2.10.0 做了独立 `NavActivity` 的完整迁移，但真机反馈仍未收敛，已整体回退到 2.9.2（代码留档，见 §11）；
- **结论**：方向本身没错（在选项 2 下单指拖动确实可用），但它是"换导航页宿主"的工程，不是加个开关。要做需要独立立项，成本约 1–2 个版本。

---

## 9. 关键参数速查

| 参数 | 值 | 位置 |
|---|---|---|
| 主页等效缩放 | `HOME_MAP_ZOOM = 18f` | `MapScreen.kt` |
| 全屏等效缩放 | `detailMapZoom(homeScale) = 18 + log2(0.38)` ≈ 16.60 | `MapScreen.kt` |
| 主页缩放比例 | `homeScale = 0.38f`（横屏 1f） | `CruiseScreen.kt` |
| 归中动画 | 450ms | `MapScreen.kt` |
| 缩放过渡 | 620ms | `MapScreen.kt` |
| 跟随死区 | `max(20m, 精度 × 0.8)` | `MapScreen.kt` |
| 搜索半径 / 每页 | 5000m / 20 条 | `NavSearchScreen.kt` |
| 合并上限 / 超时 | 30 条 / 2500ms | `NavSearchScreen.kt` |
| 导航默认视野 | `setStartByFullView(false)` | `BaiduNavSource.kt` |
| 图层模式常量 | BROWSE_MAP=0 / ROUTE_GUIDE=3 | `MapSceneController.kt` |
| 路线图层 id | `LAYER_TYPE_ROUTE = 10` | `MapSceneController.kt` |

---

## 10. 诊断与验收

**日志前缀**（`NavTrace`，可导出 `nav-trace.log`）：

| 前缀 | 内容 |
|---|---|
| `[SCENE]` | 场景切换、配色、图层模式、缩放级别 |
| `[GUIDE]` | 导航生命周期、显示开关 |
| `[CAM]` | 相机写入（recenter / 交接 / 自动回正） |
| `[GESTURE]` | 手势（scrollWas / 是否接管） |
| `[FIT]` | 路线适配（视口尺寸、结果） |
| `[SEARCH]` | 搜索（nearby / suggestion / merge 条数、remoteFirst） |
| `[NAVI]` | 导航回调（含红绿灯交付 `TL`） |
| `[MAP]` / `[ROUTE]` / `[INIT]` / `[CALLBACK]` | 地图初始化、算路、SDK 回调异常 |

**自动验证**：`./gradlew testDebugUnitTest` → 113 tests / 0 failures / 2 skipped（live）。

**真机验收要点**：进导航是否即驾驶视角、退出是否残留、连续两次导航、搜索跨城与本地小地点。

---

## 11. 历史与留档

| 版本 | 主题 | 现状 |
|---|---|---|
| 2.6.0 | 导航场景复位、日夜纠正、导航期停写相机 | 保留 |
| 2.6.1 | 算路预览回归、导航总览锁定、车道高亮口径 | 保留 |
| 2.6.2 | 单指拖动尝试、默认比例尺、车道图标矢量 | 部分作废 |
| 2.6.3 | 手势分发入口、相机钉住 | 部分作废 |
| 2.7.0 | 搜索：附近检索 + 历史 + 结果信息 | 保留 |
| 2.8.0 | 定位层多源三级可用性（非地图，但决定地图可用性） | 保留 |
| 2.9.0 | 退出清理、显示开关、归中、HUD 尺寸、搜索合并 | 保留 |
| 2.9.1 | 地图视图重建 | **作废（白屏）** |
| 2.9.2 | 回滚重建、去 `setLevel`、清理无条件化 | **当前基线** |
| 2.9.3 | 选项 2 最小验证（`ADD_MAP=true`） | **作废** |
| 2.10.0 | 导航独立 Activity | **回退，仅留档** |

**备份**

- 2.9.2 基线：`<workspace>\backups\Velora-2.9.2-20261118-0925\`（`source.zip` + `SHA256SUMS.txt` + APK + `RESTORE.md`）
- 2.10.0 留档：`<workspace>\backups\Velora-2.10.0-navactivity-20261118-1048\source.zip`

---

## 12. 写总说明书时的措辞建议

| 建议这样写 | 不要这样写 |
|---|---|
| "地图基于百度地图 SDK 9.0.2" | "自研地图引擎" |
| "导航中受 SDK 限制，不支持单指拖动地图" | "导航中可自由拖动（待优化）" |
| "导航红绿灯：SDK 提供接口，实际交付视路况覆盖而定" | "百度不提供导航红绿灯" |
| "退出导航的状态复位已改进，待完整真机验证" | "退出导航问题已解决" |
| "车道推荐以 SDK 的 `_bright` 标记为准" | "按转向文字推断推荐车道" |
