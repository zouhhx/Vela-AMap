# BUG_TRACKER.md — 现行已知限制、高德 SDK 硬边界与待验证项

> 基线：`1.3.7`（`versionCode 54`，2027-01-01 更新）。
> 状态口径：✅ 已验证（必注明验证方式：单测 / 室内真机 / 模拟导航 / 实车）；🟡 代码与单测完成、待室内复测或**真实道路实车验证**；⛔ SDK / 配额硬边界（不可按 Bug 处理）；❌ 未修/已知缺口；⏸ 暂缓。

---

## 1. 高德 SDK / 配额硬边界（⛔，不可按 Bug 处理）

| 编号 | 项 | 状态 | 事实与边界 |
|---|---|---|---|
| **AMAP-BND-01** | 自由巡航无车道提示 | ⛔ SDK 硬边界（【字节码 + `.so` 反汇编确认】） | `.so` 内 `CruiseModuleLaneExt` 生成的 `LBSNaviCruiseLaneInfoEvent` 仅发往封闭 C++ Eyrie `AMapNaviView` 内部渲染总线，`NaviCruiseScene::bindObserver`（`0x1ab38dc`）仅桥接 4 类 `cruise` 消息至 JNI，未向 `onShowNaviLaneInfo` 转发巡航车道，公开 Search / Web Service HTTP 亦无巡航车道接口；主页巡航无车道属上游硬边界，非端侧漏接。 |
| **AMAP-BND-02** | 巡航与无头导航均无公开红绿灯倒计时回调 | ⛔ SDK 硬边界（【字节码 + C++ 符号确认】） | JNI 虽有 `AMapNaviCoreObserver.onShowTrafficLight()` 且 `SinkGuideObserver` 发送 `what=76`，但 `MessageDispatcher (core.s)` 的 `case 76` 直接空丢弃，公开 `AimlessModeListener` / `AMapNaviListener` 无任何红绿灯倒计时回调；`setTrafficSignalEnable(boolean)` 为空实现，`setIsOpenTrafficLight(String)` 需加密口令且渲染绑定在内置 C++ Eyrie 视图（`AMapNaviView`）；`AMapNaviPath.getLightList()` 仅含坐标不含倒计时；UI 按“无数据即隐藏”处理，Demo 亦已去除红绿灯伪造。 |
| **AMAP-BND-03** | 巡航无常态道路限速与区间中段均速；导航无逐 Link 静态限速且区间均速无覆盖率字段 | ⛔ SDK 硬边界（【字节码 + `.so` 反汇编确认】） | `AimlessMode` 仅下发电子眼/交通设施（`RoadData.speedLimit` 恒 `null`）；巡航 `onUpdateAimlessModeElecCameraInfo` 虽可下发区间起点/终点（`SubCameraExtType = 25/26`，已支持接近胶囊提示），但无 `linkId`、区间中段回调为空且 C++ 不做自由巡航均速追踪；导航态底层 `ae.guide.NaviInfo.curLinkSpeed` 与 `ae.route.RouteLink.getSpeed()` 在 Java 包装层未拷贝丢弃，`getStructuredInfoInRoute/Navi` 亦仅含 POI/基础路线/剩余里程 ETA，公开唯一道路限速回调 `onUpdateNaviSpeedLimitSection(int)` 由云端标注限速路段服务（`SpeedLimitSectionProvider` `/cloudsection`）驱动而非全路网常态静态限速（实车【未验证】）；完整区间测速推进仅在导航态由 `updateIntervalCameraInfo` 原生提供，且 `AMapNaviCameraInfo` 无速度覆盖率字段，均速可见性按 `avg > 0` 门控（实车隧道丢星表现【未验证】）。 |
| **AMAP-BND-04** | 个人搜索配额仅 5,000 次/月 | ⛔ 平台配额边界 | `PoiSearchV2` 与 `Inputtips` 共享个人月配额；已通过 `450ms` 防抖 + `≥2` 字触发 + 弱网超时/报错禁止回退 `PoiSearchV2` 保护配额；有定位的通用分类词打字联想改为单次附近 `PoiSearchV2`（替换 Inputtips，不增加请求数）；配额耗尽时引导用户在设置页填入自有 Key。 |
| **AMAP-BND-05** | 跨模式切回自定义样式须两阶段等待 | ⛔ C++ 引擎边界 | 高德 SDK `11.3.100` 跨 `(mode, time)` 切回自定义样式必须先切 `mapType` 稳定 `180ms` 再写自定义字节；现通过同步冻帧遮罩 + 淡出完全隐藏中间态（总过渡约 `250ms` + `140ms` 淡出）。 |
| **AMAP-BND-06** | 仓库残留未使用的历史百度源码 | ℹ️ 已知工程事实 | `data/map/baidu/*`（仅 `CoordUtil` 仍被共用）与 `provider/baidu/*` 暂未物理删除，但运行时 `AppGraph` 仅走 `AmapCruiseProvider`，`app/build.gradle` 已彻底切断百度凭据读取/注入（仅保留空常量占位供休眠源码编译），且零百度 SDK 依赖。 |

---

## 2. 已知缺口 / 谨慎保留项

| 编号 | 项 | 状态 | 说明 |
|---|---|---|---|
| **AMAP-GAP-01** | `AimlessMode` 双回调枚举空间已按 `.so` 实证分离，正 `limitSpeed` 兜底待更多实车样本核验 | 🟡 待实车 | 经 `.so` 反汇编（`0x1ab3580` / `0x211505c`）与 2026-12-25 实车日志（`src=camera raw=[13:37:0,17:267:0,14:401:0,17:452:0]`）证实：`onUpdateTrafficFacility` 用 `NaviLimitType`（`4=测速`），而 `onUpdateAimlessModeElecCameraInfo` 用 `SubCameraExtType`（`7=单点限速`、`25/26=区间起终点`，`4` 非测速）；`AmapMappers` 已按 `AimlessFacilitySource` 物理隔离两套码表，后续实车继续观察正 `limitSpeedKmh` 兜底分支是否还需进一步收敛。 |
| **AMAP-GAP-02** | 谨慎保留的稳定链路（评估风险 > 收益，暂不盲改） | ℹ️ 有意保留 | ① `MapScreen` 手动 `Bitmap.recycle()`（对 SDK `BitmapDescriptor`/`onMapScreenShot` 强行回收有 GL 线程 SIGSEGV 风险）；② `AmapSdk.initialize`/`AMapNavi.getInstance` 主线程初始化（移出主线程易触 SDK Handler/Looper 崩溃）；③ `CruiseScreen`/`MapScreen` 现有 120 FPS 渲染调度与冻帧两阶段保护；④ `android:pageSizeCompat="enabled"`（待 16 KB 真机冒烟后再评估移除）。 |

---

## 3. 待验证清单（严格区分室内真机 vs 真实道路实车）

> **原则**：室内冒烟 / 模拟导航 ≠ 真实道路可用。以下各项未获对应层级实测证据前，一律不得标为已验收。

### 3.1 待室内真机 / 模拟导航复测（P0，【未验证】）

| 编号 | 项 | 当前状态 | 待验证内容 |
|---|---|---|---|
| **AMAP-NAV-01** | 进导航静止初始朝向与白箭头方向（`51256d0`） | 🟡 单测通过 / 室内【未验证】 | 原地 `0 km/h` 进导航，相机与 3D 车标立刻朝向规划路线切线方向（不被 GPS `0°`/漂移带偏），宽幅路况色带白箭头朝行驶前方。 |
| **AMAP-NAV-02** | 导航「总览 ↔ 跟随 / 回正」与 3D 前瞻偏移（`51256d0` + M29） | ✅ `58°` 倾角、距底约 `21%–22%` 落点、正圆车标/罗盘与 VSync 丝滑跟车已在模拟导航确认（2026-12-28） / 🟡 总览滑行与回正【未验证】 | `520ms` 指数缩放耦合总览滑行是否丝滑、无乱甩、无中途整屏空白；单指拖图后浮现「回正」与 6s 自动回正正常。 |
| **AMAP-NAV-03** | 精简语音中途连播/多音字加固 & 复合车道单分支高亮与三向箭头（`e52e549` + M14） | ✅ 复合车道 `frontLane` 单分支高亮已真机确认（2026-12-20 用户确认）/ 🟡 精简语音连播、多音字与三向箭头【未验证】 | 复合车道 `frontLane` 分支级高亮已真机确认通过；剩余待验项：精简语音跨多节点连播不被 1 Hz 距离刷新取消、「左转」在 `米，` 停顿与 `user` 读音提示下读音稳定、高德原生语音无双播、`FORK_BOTH` 三向箭头宽画布无翼片碰撞、路口 3D 转向箭头（`NavigateArrow`）与已走路线置灰（`setEraseTexture`）。 |
| **AMAP-MAP-01** | 深色模式退出导航 & 快捷菜单跨模式切换（`7fe4efd`） | ✅ 浅色夜间退出 4/4 已室内真机确认 / 🟡 深色模式与快捷菜单【未验证】 | 全局深色模式下退出导航（`velora:6 → velora_dark`）以及 `MapChrome` 右下角从「高德导航 / 高德标准(夜间)」切回「极简自定义」均稳定生效且无高德标准底图闪现。 |
| **AMAP-MAP-02** | 冷启动小地图首显与同城短途预览（`30b6e5e` + `7fe4efd`） | ✅ 长途首显 4/4 与 M13 预览交互/过路费/横滑均已真机确认 / 🟡 冷启动速度与短途预览【未验证】 | 冷启动首屏小地图不再被边缘截图阻塞；5 km 内短途预览快速掀开。 |
| **AMAP-SEARCH-01** | 搜索排序与分类附近召回（`251b83c`） | ✅ 真机联网确认（2026-12-18 用户反馈） | 输入「地铁站」与「羊山公园地铁站」等场景实测通过：5 km 内最近站按距离靠前、主站优先于公交站/编号出入口/公园、明确意图词不被误降权。 |
| **AMAP-NAV-05** | 到达目的地播报语料修正（`676799b`） | ✅ 真机确认（2026-12-18 用户反馈） | 到达目的地播报语料修正实测通过：接近终点播报「前方X米，到达目的地」，不再出现「到达进入目的地」；到达后播报「已到达目的地」。 |
| **AMAP-NAV-06** | 到达后自动返回主大底图与 TTS 播完协同（`a66329d` → `697eda8` → M22） | 🟡 构建 + 单测通过 / 真机【未验证】 | 到达目的地后 HUD 显示「已到达目的地」并播报，等待到达 TTS 播完再留 1.5 秒缓冲（最短 4 秒横幅停留、最长 10 秒硬上限兜底）后自动结束导航回主大底图（巡航恢复、地图交互正常）；弱网/原生到达播报不被 4 秒硬计时掐断；锁屏/切后台状态下到达仍应稳定触发且恢复后状态一致；期间手动点「退出」可立即返回，无竞态或重复 stop。 |

### 3.2 待真实道路 / 实车路测（P1，【未验证】）

| 编号 | 项 | 当前状态 | 待验证内容 |
|---|---|---|---|
| **AMAP-CRUISE-01** | 自由巡航电子狗（`startAimlessMode(3)`）实车表现（含 `v1.3.3` 双枚举空间隔离与区间起终点接近提示） | 🟡 单测通过 / 实车【未验证】 | 2026-12-25 实车已首次确认 `onUpdateAimlessModeElecCameraInfo` 回调链路触发（非测速子类型 `13/14/17` 正常过滤）；仍待实车经过真实测速眼（`SubCameraExtType = 7`）与区间起终点（`25 / 26`）验证坐标打点、距离递减、`limitSpeed` 数值、过点空数组清除与 `STALE_CAMERA_MS = 18s` 过点过期、以及仅依电子眼自身限速触发的标红与全屏四边红光闪烁。 |
| **AMAP-NAV-04** | 真实道路导航引导、路段限速、电子眼、区间测速与偏航重算（含 `v1.3.3` 单通道重算与脱敏偏航埋点） | 🟡 单测通过 / 实车【未验证】 | 真实道路（尤其城市快速路/高速主线）`onNaviInfoUpdate`、`AMapNaviDriveListener.onUpdateNaviSpeedLimitSection`（云端限速路段静态牌）、`updateCameraInfo`（固定/流动测速与原始 `[AMAP_CAM]` 日志样本）、`updateIntervalCameraInfo`（区间进出状态与均速圆盘）、故意偏航/主辅路高架平行路下的 `[AMAP_MATCH]` / `[AMAP_PARALLEL]` / `[AMAP_NOTIFY]` 与单通道 `AMAP_ROUTE calcType` 重算表现、实车 GPS 下 3D 车标跟车平滑度与 3D 建筑流畅度。 |
| **AMAP-TTS-01** | MiMo TTS 实车与锁屏/后台连续播报（含 `CE-014` / `CE-015` / `CE-022` 修复） | 🟡 单测通过 / 实车与锁屏【未验证】 | 实车环境、锁屏（含三星强管控机型配合电池“不受限制”）与车载蓝牙连接下的四档实距报数、不截断路名、生僻地名读音、弱网 `4.5s` 总超时与离线系统 `TextToSpeech` 自动兜底、音乐 ducking 焦点归还、导航态 `PARTIAL_WAKE_LOCK` 连续保活与到达自动退出表现。 |
| **AMAP-ACCEL-01** | 零百加速实车验证（继承自 v3.1.1） | 🟡 模拟验收 / 实车【未验证】 | 实车 1 Hz 0–100 精度、`12 km/h` 松油门/动能回收终点容差、实车振动误触率与蓝牙播报。 |

---

## 4. 已修复并已室内真机确认记录（摘要）

| 编号 | 问题 | 修复与验证方式 |
|---|---|---|
| **AMAP-FIX-01** | 小地图展开/收起与大地图拖动卡顿 | ✅ `68dbdc1` 统一 `16.8f` 缩放 + 零 Offscreen `MapFeatherCurtains` + 离布局常驻 + 事件驱动 `RENDERMODE_CONTINUOUSLY`，室内真机确认 120 FPS 丝滑。 |
| **AMAP-FIX-02** | 夜间自定义导航刺眼白路与日间光照白楼 | ✅ `30b6e5e` 夜间导航（`navActive && darkMap`）直切内置 `MAP_TYPE_NAVI_NIGHT`，室内真机确认清晰不刺眼。 |
| **AMAP-FIX-03** | 退出夜间导航闪现高德标准底图 / 单阶段退化 | ✅ `7fe4efd` 恢复两阶段保护 + 同步抓 `TextureView` 冻帧遮罩 + `FadeOutSpec` 淡出，2026-12-13 室内真机 4/4 `twoPhase ok=true frame=true` 确认零闪现、稳定切回 `velora_light`。 |
| **AMAP-FIX-04** | 路线预览页地图分块逐批加载 & 冷缓存长途半屏露馅 | ✅ `7fe4efd` `NavSearchScreen` 中性遮罩 + `MapScreen` `moveCamera` 直跳 + 连续渲染 + 连续 2 次 `status == 1` 确认（3.2s 兜底），2026-12-13 室内真机 4/4 冷缓存跨省（昆山南/徐州站/武汉/郑州）全部 `complete=true` 一次性呈现。 |
| **AMAP-FIX-05** | 公开包 Debug 暴露面、百度凭据残留与导航/巡航/搜索竞态收口 | ✅ `c1ab9c4`【代码 + 单测 + Release 构建确认】搭建 `tools/release-apk.ps1`、`AmapDiagActivity` 迁入 `main`（限容轮转 + 去原始坐标）且全部非入口 Activity `exported="false"`；切断 `build.gradle` 百度凭据注入；修复算路 `PlanRequestOwner` 竞态与 15s 超时、进导航清巡航快照、停车车速归零、导航区间端点隔离、弱网搜索禁双发 `PoiSearchV2`、`Q-30` 排序、服务健康状态机与主页 `≤500m` 区间文案；已产出 `Velora-AMap-v1.0.0-beta-public.apk` 并替换 GitHub Release（真机/实车仍待复测）。 |
| **AMAP-FIX-06** | 路线预览页地图手势与路线卡片全部无响应、长途缺过路费、3 路线宽屏适配 | ✅ `b051ad1`【单测 + Release 构建 + 室内真机确认，2026-12-17】根因为 `NavSearchScreen` 中无 key `remember { derivedStateOf { previewRevealState != READY \|\| ... } }` 永久捕获旧局部值 `LOADING`，致透明遮罩 `Box`（含 `.pointerInput(Unit) {}`）淡出后永不卸载并拦截下层触摸；已改用 `rememberUpdatedState` + `shouldShowPreviewCover` 彻底卸载遮罩，补提 `AMapNaviPath.tollCost`（`> 0` 首行右侧示 `¥XX`），切避堵多路线策略并实现 `≥3` 卡单屏 2 卡横滑防截断；已发布至 GitHub Release `v1.0.0-beta` 并经 Release 包真机实测通过。 |
| **AMAP-FIX-07** | 高德搜索「地铁站」只返回远距离结果、「羊山公园地铁站」主站被公交站/出入口压后 | ✅ `251b83c`【单测 + 构建 + 真机联网确认，2026-12-18 用户反馈】分类词打字联想改用单次附近 `PoiSearchV2` + `setDistanceSort(true)`（替换 Inputtips，不增加请求数）；`SearchRanking` 标点无关匹配、公交站/编号出入口降权、地铁↔公交模式错配降权（`AMAP-SEARCH-01`）。 |
| **AMAP-FIX-08** | M22 代码复核修复：分类词 5 km 硬半径高速/郊区搜空、`SearchRanking` 错配降权死代码/地铁分类出入口/尾括号漏匹配、到达 4 秒硬计时掐断 MiMo TTS 与回调线程竞态 | 🟡 `a236f45`（`v1.1.1`）【双端单测 + Release 构建确认，真机待复测】`NEARBY_CATEGORY_RADIUS_M` 放宽至 50 km（保持 `setDistanceSort(true)`，0 额外配额）；`specificBucket` 前置 `isTransitModeMismatch`、地铁分类排序降权编号出入口且不误伤地库充电站、`NUMBERED_EXIT_SUFFIX` 同步匹配去尾括号后的名称；`AmapNavSource` 到达回调收口主线程 + 代数令牌，精简态走 `speakAndWait` 播完留 1.5s 缓冲（最短 4s / 上限 10s），原生播报态在播放中顺延至播完或上限。 |
| **AMAP-FIX-09** | 导航顶部一体化引导卡纵向过高遮挡前方路网与车道退场闪空（`CE-017`） | ✅ `v1.3.4`（M28）【双端单测 + Debug/Release 校验 + 真机确认，2026-12-26 用户装包确认满意】原样移植百度 `2a0b40d` 扁平紧凑方案至 `NavHud.kt`：转向层改单行横向恒定 `56dp`（`resolveNavTurnRowMetrics` 两档自适应，距离/单位基线对齐不可省略，路名单行省略）、车道托盘 `56dp`（单格 `46dp` 不变）、测速/区间提醒条 `48dp`（三层全开 `161dp`）、外圆角 `SlmShapes.lg`（`20dp`）及三层 `AnimatedVisibility` 退场缓存（`renderedTurn`/`renderedLanes`/`renderedBanner`），高德业务数据源与警示逻辑零改动。 |
| **AMAP-FIX-10** | 导航默认 `58°` 立体视角、车标距底约 `21%–22%` 落点、大倾角车标椭圆变形、1 Hz 跟车顿挫抖动与切换倾角回弹 | ✅ `v1.3.5`（M29）【字节码 + 双端单测 + Debug/Release 校验 + 模拟导航真机确认，2026-12-28 用户验收满意】正式默认倾角升至 `58°` + `drivingLookaheadOffsetDp` 落点下移至距底约 `21%–22%`（附小屏/横屏保护）；导航车标与罗盘改屏幕朝向 `.setFlat(false)` + `toAmapScreenMarkerAngle` 保持 100% 正圆；单循环 `withFrameNanos` VSync 帧锁插值替代 `320ms animateCamera` 消除 1 Hz 顿挫与车标抖动；为 `navDrivingTiltDeg`/`navCameraHeight` 补 `rememberUpdatedState` 与 `endPoseProvider` 修复切换后弹回；并新增脱敏 `[AMAP_CROSS]` 路口图探针实锤个人 Key 收到 `500×320` 实景图与 `3KB` 3D 路口数据。 |
| **AMAP-FIX-11** | 在线 MiMo TTS 长尾无总超时/缺离线兜底（`CE-022`）、搜索结果未回顶（`CE-020`）、Bucket 2 短子串误抢（`CE-021`）与巡航/浏览态蓝点 1–2s 跳动（`CE-019`） | 🟡 `v1.3.6`（M30）【双端单测 + Debug/Release 校验确认，真机/实车待复测】`TtsPlaybackPolicy` 配 `callTimeout=4.5s`、`≤1.5s` 非超时单次快重试、`>6s` 过期丢弃、`LocalTtsFallback` 离线系统 `TextToSpeech` 并行预热兜底（共享导航音频焦点、`AndroidManifest.xml` `<queries>` `TTS_SERVICE`、`CruiseScreen` `tts.release()`）与 `TtsHttpTimingListener` 脱敏分阶段耗时日志；`NavSearchScreen` 提升 `rememberLazyListState()` 在发布/清空同步 `requestScrollToItem(0)`；`SearchRanking.specificBucket` 增加 `isSubstantialQuerySubmatch` 占比门控；`BrowseCarMarkerSmoother` + `MapScreen` `withFrameNanos` 落地浏览态蓝点纯显示层线性补间（首页小地图仅补间时限 `60 fps`、到点回落 `WHEN_DIRTY`、零回流）。 |
| **AMAP-FIX-12** | 巡航/浏览态车标平滑后背景地图仍按 `20 m+` 死区周期性硬回中跳动（`CE-025`） | 🟡 `v1.3.7`（M31，`a1aeb7e`）【双端单测 + Debug/Release 校验确认，真机与实车【未验证】】新增纯显示层状态机 `BrowseMapCameraFollower` 接入 `MapScreen` 与 `CE-019` 共用同一 `withFrameNanos` 循环：行驶中或室外良好定位（`accuracyM <= 25 m`）零死区同帧锁中、仅静止低精度保留室内防抖、`420 ms` 三次缓出相对偏移衰减平滑收敛（不按单帧位移误判高速掉帧）、展开浏览态单指拖图脱离/双指缩放旋转暂停并保留缩放与旋转、回中/收起/退导航自动恢复且显式动画期让权；首页小地图锁 `60 fps`（不被程序化 `moveCamera` 震荡至 `120 fps`），收敛/隐藏/切后台即时回落 `WHEN_DIRTY` + `runOnDrawFrame()`；`shouldScheduleHomeEdgeSnapshot` 在跟车期抑制 `MapEdgeBlur` 重复 GL 回读并在停稳/展开收起/切页/切后台干净恢复。 |
