# ARCHITECTURE.md — Vela AMap 真实技术架构

> 基线：`1.3.6`（`versionCode 53`，2026-12-29 更新）。
> 本文只描述**当前源码实际存在**的结构、数据流与渲染机制；所有 SDK 坑点与红线见 `DECISIONS_AND_BOUNDARIES.md`。

---

## 1. 总览

```text
MainActivity (AppCompatActivity + Compose, 全局 appearanceMode)
  └─ CruiseScreen (ThemePolicy.resolve 联动底图/NavHud/状态栏，根部仅订阅 7 字段 CruiseShellSettings 与 2 字段 CruiseShellNavState)
      ├─ CruiseViewModel ── combine(AmapCruiseProvider.observeRoadData, LocationRepository, SettingsRepository, ServiceStatusStore)
      ├─ MapTransitionLayer / MapLayerHost (单 TextureMapView 不重建，1:1 GPU 平移 + 零 Offscreen MapFeatherCurtains)
      │    └─ MapScreen / LiveAmapView
      │         ├─ 底图样式：AmapMapStyle（离线 velora_light/velora_dark + 内置 standard/navi/navi_night + 冻帧两阶段遮罩）
      │         ├─ 渲染调度：shouldUseContinuousMapRender / syncRenderMode（事件驱动 120 FPS <-> WHEN_DIRTY）
      │         └─ 自绘导航图层：路况纹理色带 + 已走置灰 + 3D 转向箭头 + 3D 车标指南针 + 3D 建筑 + 前瞻相机/指数耦合总览
      ├─ CruiseLayer（离布局常驻，收起 0 冷组合成本）
      └─ MapChromeHost（冷启动 750ms 后离布局预热）
           ├─ MapChrome（顶栏/限速卡/右下角 3 档底图快捷选单 + 路况 + 归中）
           ├─ NavSearchScreen（高德搜索 V2 + 路线预览双确认中性遮罩 + 方案切换）
           └─ NavHud（无头导航 HUD，夜间防眩目切深色主题，无 AMapNaviView）

独立子页 Activity（平台默认原生转场，均跟随全局 appearanceMode，全部 exported=false）
  ├─ SettingsActivity / DataServicesActivity（SettingsScreen，高德 Key/SHA-1/MiMo Key/底图风格/巡航状态）
  ├─ AccelActivity（AccelScreen + AccelViewModel + 离线 MiMo WAV + Debug 模拟面板）
  ├─ AmapDiagActivity（app/src/main/，Release 与 Debug 均通过 7 连点版本号唤出：日志/实时双 Tab、限容轮转、去原始坐标一键分享）
  └─ Debug 专属开发者选项（app/src/debug/，Release 完全剔除，全部 exported=false）：
       ├─ AmapEmulatorNavActivity（高德真实模拟导航 NaviType.EMULATOR = 2，复用生产 MapLayer + NavHud + TtsPlayer）
       ├─ NavAlertDemoActivity（仅反映高德真实导航能力的提醒演示）
       └─ CruiseDemoActivity（仅反映高德真实自由巡航能力的电子眼演示）

AppGraph（单高德数据主链路）
  ├─ LocationRepository ── MultiSourceLocationSource（fused / gps / network + LocationOwnerGate 引用计数）
  ├─ SettingsRepository（DataStore slm_settings + SecretStore EncryptedSharedPreferences）
  ├─ AmapSdk + AmapNaviCoordinator（四端隐私合规 + Key 注入 + startAimlessMode <-> startNavi 主线程序列化互斥）
  └─ AmapCruiseProvider（AimlessModeListener -> AmapMappers -> RoadData）
```

---

## 2. 模块与包结构

| 路径 | 职责 | 关键类/文件 |
|---|---|---|
| `data/map/amap/` | 高德 SDK 初始化、互斥协调与底图样式 | `AmapSdk`、`AmapNaviCoordinator`、`AmapMapStyle` |
| `provider/amap/` | 高德自由巡航电子狗与纯函数映射 | `AmapCruiseProvider`、`AmapMappers` |
| `data/nav/` | 高德无头导航引擎与自绘几何/相机计算 | `AmapNavSource`、`AmapNavRouteVisuals`、`NavCameraConfig`、`NavTrace`、`GuideStartGate` |
| `ui/screen/` | 主页、地图渲染与设置页 | `CruiseScreen`、`MapScreen`、`BrowseCarMarkerSmoother`、`SettingsActivity`、`SettingsScreen` |
| `ui/nav/` | 搜索 V2、路线预览与导航 HUD | `NavSearchScreen`、`NavHud`、`NavStartGate`、`NavStartWindow` |
| `ui/component/` | 极简仪表与自绘控件 | `SpeedGauge`、`LimitSign`、`LaneGuide`、`CameraCapsule`、`IntervalAvgCircle`、`SevereEdgeGlow`、`Slm{Switch,Segmented,Dialog,Toast,TopBar}` |
| `ui/theme/` | 设计 Token、动效与昼夜策略 | `ThemePolicy`、`Theme`、`Color`、`Motion`、`Type`、`Shape`、`Space` |
| `data/location/` | 多源定位与三级可用性 | `LocationRepository`、`MultiSourceLocationSource`、`LocationQuality` |
| `data/search/` | 搜索模型、历史与排序 | `SearchHistoryStore`、`SearchRanking` |
| `data/tts/` | MiMo TTS 直连、离线系统 TTS 兜底与双来源播报调度 | `TtsPlayer`、`TtsPlaybackPolicy`、`LocalTtsFallback`、`TtsHttpTimingListener`、`CompactTtsDispatcher`、`NativeTtsDispatcher`、`NavSpeaker`、`NavVoiceText`、`VoiceConfig` |
| `data/settings/` | 持久化设置、加密凭据与脱敏 | `SettingsRepository`、`SecretStore`、`AppSigningInfo`、`SecretRedaction` |
| `domain/engine/` | 限速/超速/区间/导航提醒纯逻辑 | `OverspeedDetector`、`NavAlertResolver`、`IntervalEngine`、`SpeedFilter`、`DistanceFormat` |
| `feature/accel/` | 零百加速与离线 WAV 语音 | `AccelViewModel`、`AccelScreen`、`AccelMilestoneTracker`、`AccelVoiceCuePlayer`、`AccelAssistSensor` |
| `di/` & `service/` | 依赖装配与前台巡航服务 | `AppGraph`、`CruiseService` |
| `app/src/main/.../diag/` | Release & Debug 共用统一诊断与日志导出 | `AmapDiagActivity`、`DiagFileProvider`、`AmapDiagLogger` |
| `app/src/debug/.../diag/` | Debug 专属高德模拟导航与离线演示 | `AmapEmulatorNavActivity`、`AmapEmulatorConfig`、`NavAlertDemoActivity`、`CruiseDemoActivity` |
| `app/src/main/assets/map_styles/` | 离线 GeoHUB 自定义底图二进制 | `velora_light/`、`velora_dark/`（含 `style.data`、`style_extra.data`） |

> 注：`data/map/baidu/CoordUtil.kt`（纯本地离线 `wgs84ToGcj02`）与 `BaiduMappers.haversine` 仍被高德链路复用；其余历史 `provider/baidu/*` 文件未进入运行时主链路。

---

## 3. 核心机制详解

### 3.1 120 FPS 地图展开/收起与事件驱动渲染
- **统一比例尺**：首页右上角小地图与全屏展开大地图统一固定在 `MAP_DEFAULT_ZOOM = 16.8f`，展开/收起全程 0 LOD 跳变、不触发高德 30 fps 相机缩放动画（仅当用户在展开态平移/缩放/旋转离开后，收起时才平滑回位）。
- **零 Offscreen 过渡**：`CruiseScreen` 的 `MapTransitionLayer` 以纯 GPU `translationX/Y` 移动 1:1 地图，配合 `MapFeatherCurtains`（背景色线性渐变遮罩，无全屏 `CompositingStrategy.Offscreen` FBO 拷贝）；Android 12+ 边缘模糊仅在主页静止态 `homeSettled` 淡入，且 `isMapEdgeReady` 恒返回 `true`，冷启动绝不阻塞在异步 `getMapScreenShot`。
- **离布局常驻**：`CruiseLayer` 与 `MapChromeHost`（冷启动 `750ms` 空闲预热）在隐藏态均采用 `layout(0, 0) {}` + `clearAndSetSemantics {}` + `emptyFlow()`，并将 `visible`/`active` 透传至 `SpeedGauge`/`IntervalAvgCircle`/`TrafficLightCapsule` 停转后台无限动画与 250ms 倒计时循环（不清空行防收回首帧闪烁）；根部 `CruiseScreen` 仅订阅低频 `CruiseShellNavState(route, fullView)`，全量 1 Hz `NavUiState` 下沉至 `NavHud` 按需订阅，避免首次展开或收起出现 Frame-0 冷组合卡顿及隐藏态空转。
- **事件驱动渲染模式**（`MapScreen.shouldUseContinuousMapRender` / `syncRenderMode`）：
  - 仅在 `touchActive || cameraMoving`（交互/导航态）、`cameraAnimating`、`previewSettling`（预览瓦片加载）、`styleSwitching`（两阶段样式切换）或 `navActive && drivingInterpolating`（导航行进 VSync 插值期）时切至 `RENDERMODE_CONTINUOUSLY` + `setRenderFps(120)`，解除高德默认 40 fps 手势 / 30 fps 滑行上限；
  - 静止后立刻切回 `RENDERMODE_WHEN_DIRTY` + `setRenderFps(-1)`，并补调 `aMap.runOnDrawFrame()` 唤醒刚下载完的远端瓦片。

### 3.2 底图样式解析与跨模式冻帧两阶段遮罩
- `AmapMapStyle.resolve(styleId, darkMap, navActive)` 统一解析 3 档底图：
  - **极简自定义（`velora`，默认）**：日间浏览与日间导航统一 `MAP_TYPE_NORMAL` + `map_styles/velora_light`（同模式 0 切换）；夜间浏览用 `MAP_TYPE_NORMAL` + `map_styles/velora_dark`；**夜间导航（`navActive && darkMap`）直切内置 `MAP_TYPE_NAVI_NIGHT`**（`customAssetDir = null`）；
  - **高德标准（`standard`）**：浏览 `NORMAL/NIGHT`，导航 `NAVI/NAVI_NIGHT`；
  - **高德导航（`navi`）**：`NAVI/NAVI_NIGHT`。
- **冻帧两阶段保护**（解决高德 C++ `nativeSetMapModeAndStyle` 异步重载冲掉自定义样式与 180ms 标准图闪现）：
  - 当 `AmapMapStyle.needsTwoPhaseStyleSwitch(previous, desired)` 为真（如退出夜间导航 `velora:6 → velora_light/velora_dark` 或快捷菜单从内置样式切回极简）：
    1. `captureCurrentMapFrame(view)` 同步抓取 `TextureView` 半分辨率实时画面（~1–2ms；兜底为 `colors.mapBg`），以 `snap()` 瞬间盖在地图上方；
    2. `withFrameNanos { }; withFrameNanos { }` 确保遮罩已上屏，开启 `styleSwitching = true`；
    3. Phase 1：`prepareModeSwitch` 关闭自定义 + 切 `mapType = MAP_TYPE_NORMAL` + `runOnDrawFrame()`，等待 `180ms` 让 C++ 模式重载彻底完成；
    4. Phase 2：`applyCustomStyleOnly` 写入离线自定义字节 + `runOnDrawFrame()`，等待 `70ms` 让新样式在 GL 线程画齐；
    5. 关闭 `styleSwitching`，冻帧遮罩以 `SlmMotion.FadeOutSpec`（140ms，`graphicsLayer { alpha }`）柔滑淡出并释放位图。

### 3.3 自绘无头导航视觉与相机
- **路况色带与已走置灰**：`AmapNavSource.extractRouteGeometry` 提取每段 `AMapNaviLink` 的坐标与 `trafficStatus`（5 档：未知蓝 / 畅通绿 / 缓行琥珀 / 拥堵红 / 严重深红），`MapScreen` 使用自绘朝上白箭头纹理 `navRouteStripBitmap`（`y = 0` 朝前）+ `PolylineOptions.setEraseTexture(true, navPassedRouteTexture)` + `setShownRange(passed, maxIdx)` 实时置灰已驶过路段。
- **路口 3D 转向箭头**：`AmapNavRouteVisuals.extractTurnArrowPoints` 沿即将到来的转向点前后截取短折线（后 28m / 前 34m，500m 内显示），由 `AMap.addNavigateArrow` 绘制 3D 白色立面箭头。
- **车标、指南针与 3D 建筑**：导航态显示屏幕朝向正圆 3D 方向车标（`.setFlat(false)` + `toAmapScreenMarkerAngle`）+ 正圆指南针环（在大倾角 `58°` 下不发生椭圆压缩，四向指北方位随相机实时旋转），仅 3D 行车态（`navActive && !navFullView`）开启 `showBuildings(true)`。
- **相机、VSync 跟车插值与总览滑行**：
  - 进导航初始姿态取 `computeRouteBearingAt(points, 0f)`，静止（`< 3 km/h`）不被 GPS `0°` 或漂移带偏；
  - 3D 行车态默认倾角 **`58°`**（`DEFAULT_DRIVING_TILT_DEG = 58f`），通过 `computeDrivingCameraTarget` + `drivingLookaheadOffsetDp` + `drivingLookaheadScaleForTilt` 计算前瞻中心偏移（不再调用 `setPointToCenter`），使竖屏车标稳定落于距底约 **`21%–22%`**（罗盘环距底部 ETA 条保持约 `18–29dp` 净空，小屏/横屏自动收紧防压底）；
  - 1 Hz 导航定位到达后，由单循环 `withFrameNanos` VSync 帧锁插值（`interpolateDrivingPose` + `resolveDrivingInterpDurationMs` 80ms 缓冲）在**同一显示帧内**同步推进相机 `moveCamera`、车标/罗盘位置与角度以及已走路线置灰 `setShownRange`，消除 1 Hz 顿挫与车标抖动，停车/暂停即回落 `WHEN_DIRTY`；并通过 `rememberUpdatedState` 保证运行中切换倾角或视角高度实时生效；
  - 「总览 ↔ 跟随 / 回正」由 `glideCameraTo`（支持 `endPoseProvider` 动态跟踪移动车辆）+ `interpolateCameraGlide` 以 `520ms / 440ms` VSync 协程驱动，中心坐标按 `2^(-z)` 指数缩放耦合插值，消除高缩放直飞中途空白；单指拖图进入脱离态（`navDetached`），浮现「回正」按钮并配 `6s` 无操作自动回正。

### 3.4 搜索 V2 与路线预览双确认遮罩
- **搜索链路**（`NavSearchScreen.kt`）：`GeocodeSearch` 仅定位就绪后异步反查当前城市一次（存 `cityRef` 不触发重搜闪烁）；打字联想 `450ms` 防抖 + `≥2` 字：有定位的通用分类词（`SearchRanking.isCategoryQuery` 为真，如「地铁站」「充电」「服务区」）直接走单次附近 `PoiSearchV2`（`SearchBound(center, 50km, true)` + `setDistanceSort(true)`，替换 Inputtips 不增加请求数且兼顾高速/郊区召回），其余词走单次 `Inputtips`；显式提交搜索（分类词同样优先附近范围）或 Inputtips 空结果回退走 `PoiSearchV2`（`ShowFields(CHILDREN | NAVI)`，支持最多 4 个子 POI 芯片与导航入口点 `poiNavi.enter`）；`SearchRanking` 对分类词剥离「附近/最近」前缀后按相关性档→地铁/公交模式匹配→子设施（地铁出入口/停车场，不误伤地库充电站）→距离排序，对具体地点前置地铁↔公交模式错配降权并做标点无关匹配与附属设施降权（含尾括号出入口）。
- **预览遮罩与加速出图**：
  - 打开预览或重选子 POI 时，`AmapNavSource.plan()` 清空旧路线并递增 `previewSessionKey`；`CruiseScreen` 同时将底层主 `MapLayer` 置 `paused = true` 避免双 `GLMapEngine` 竞争；
  - `NavSearchScreen` 由 `resolvePreviewRevealState`（`LOADING / READY / ERROR`）与 `shouldShowPreviewCover`（通过 `rememberUpdatedState` 驱动 `derivedStateOf`，避免闭包捕获旧局部变量导致透明遮罩永不卸载）控制：未就绪前整块 `colors.mapBg` 圆角遮罩盖住地图与路线卡片；淡出归零后彻底卸载遮罩，放开地图手势与路线切换；
  - 算路采用 `PathPlanningStrategy.DRIVING_MULTIPLE_ROUTES_AVOID_CONGESTION` 并提取 `AMapNaviPath.tollCost`（`RouteTab.tollCostYuan`）；`RouteTabCard` 仅在 `tollCostYuan > 0` 时于首行右侧展示 `¥XX`，`≤ 2` 条均分、`≥ 3` 条单屏 2 卡横滑（`resolveScrollableRouteCardWidthDp`）；
  - 算路返回后 `MapScreen` 等 `40ms` 布局稳定，开 `previewSettling = true` 连续渲染并直接 `moveCamera(bounds)` 瞬移到位（零 320ms 中间缩放废瓦片）；`awaitPreviewTilesReady` 探测 `onMapScreenShot(..., status == 1)` 要求**连续 2 次确认**（间隔 `220ms`，总超时兜底 `3.2s`，超时后补 3 次温和 `runOnDrawFrame()` 脉冲）；就绪后遮罩 `FadeOutSpec` 淡出并卸载。

### 3.5 巡航电子狗、导航数据流与语音
- **互斥与巡航**：`AppGraph` 监听 `SettingsRepository.settings.mapAk`，非空时挂载 `AmapCruiseProvider`；`AmapNaviCoordinator` 串行管理 `startAimlessMode(3)` ↔ `startNavi`，并在进导航前停巡航、退导航后自动恢复巡航。
- **限速、车道与警示**：`AmapCruiseProvider` 按回调来源（`AimlessFacilitySource.TRAFFIC_FACILITY` vs `ELEC_CAMERA`）调用 `AmapMappers.buildAimlessRoadData` 区分 `NaviLimitType`（`4=测速`）与 `SubCameraExtType`（`7=单点限速`、`25/26=区间起终点`），只写电子眼/区间接近限速（`RoadData.speedLimit` 恒 `null`），18 秒无新回调自动过期，并落盘脱敏原始 `[AMAP_CRUISE]` `type:dist:spd` 节流日志；导航态 `AmapNavSource` 实现 `AMapNaviDriveListener` 并挂载只读 `ParallelRoadListener`，仅消费单通道 `AMapCalcRouteResult` 算路成功/失败回调（忽略背靠背旧版 `int[]`/`int` 重载并在导航重算时对齐引擎当前 `naviPath`，记录 `calcType`），消费 `onNaviInfoUpdate`、`onUpdateNaviSpeedLimitSection(int)`（仅写 `NavUiState.speedLimit`，`<=0` 置 `null`，落盘 `[AMAP_SPD_LIMIT]`）、`showLaneInfo(AMapLaneInfo)`（忽略废弃三参；`AmapMappers.mapAmapLanes` 将 `frontLane` 交集映射至 `NavLane.recommendedDirections`，由 `LaneGuide` 做复合车道两层叠绘——推荐分支纯白、非推荐分支淡灰，且 `FORK_BOTH` 三向箭头采用 `1.28:1` 宽画布与高锚定描边；`hideLaneInfo` 落盘 `AMAP_LANE hide`）、`updateCameraInfo`（落盘脱敏 `[AMAP_CAM]`）、`updateIntervalCameraInfo`（落盘脱敏 `[AMAP_ICAM]`），以及状态跃迁限流的绑路/脱敏偏航观测日志（`[AMAP_MATCH]`、`[AMAP_PARALLEL]`、`[AMAP_NOTIFY]`、`yawRerouteTriggered`/`tmcRerouteTriggered`/`gpsWeak`），算路成功与首次引导同步采集脱敏 `[AMAP_STRUCT]`（`getStructuredInfoInRoute/Navi`）与有效主路线电子眼计数（`[AMAP_ROUTE]`），巡航态下非引导回调仅做只读 `[AMAP_CRUISE_PROBE]` 证伪落盘不改 UI；启动导航与巡航时通过 `setCameraInfoUpdateEnabled(true)`（原生 `setTTSCameraIsOpen(true)`）及非静音 `BroadcastMode.DETAIL`（配合 `setUseInnerVoice(false, true)` 关闭内置发声）避免底层静默抑制事件，最终汇总至 `NavAlertResolver` 统一输出超速状态与 `SevereEdgeGlow`。
- **语音与到达自动退出链路**：`AmapNavSource` 全程禁用高德内置发声（`setUseInnerVoice(false, true)`），所有文本经 `MimoTtsPrompt`（幂等补齐 `米，` 停顿以打断 `米+左+转` 三连三声粘连，并在 `role="user"` 指令中对转向词追加 `zhuǎn` 第三声提示）路由到 MiMo `TtsPlayer`（独立于 Activity 生命周期，支持锁屏/后台播报）：
  - **精简播报**：`NavVoiceText` 输出带 `米，` 停顿的短句（`NavManeuver.ARRIVE` 固定「前方X米，到达目的地」），`compactVoiceCueFlow` 先按 `cue?.key` 去重再 `collectLatest`，避免 1 Hz 距离刷新取消在途 HTTPS 合成；到达 `arrive` 走 `speakAndWait` 播完后回调收口；
  - **高德原生**：仅消费双参 `onGetNavigationText(int, String)`（忽略废弃单参），经 `NativeTtsDispatcher` 排队与打断；
  - **到达自动退出**：`onArriveDestination()` / `onEndEmulatorNavi()` 在主线程收口并用代数令牌（`arrivalAutoExitToken`）调度 `mainHandler` 延迟退出（脱离 Compose 生命周期，锁屏/后台到达同样触发）：等待到达 TTS 播完再留 `1.5s` 缓冲（最短保留 `4s` 横幅、上限 `10s` 硬兜底防弱网/离线卡死），期间手动点「退出」可立即 `stop()` 并取消挂起任务。
