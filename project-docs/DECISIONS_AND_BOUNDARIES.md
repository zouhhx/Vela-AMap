# DECISIONS_AND_BOUNDARIES.md — Vela AMap 决策、红线与 SDK 坑点库

> 基线：`1.3.7`（`versionCode 54`，2027-01-01 更新）。
> 本文是 Vela AMap **唯一生效的架构决策、工程纪律与高德 SDK `11.3.100` 实证坑点真源**。
> 前期选型调研已冷归档至 `archive/AMAP_SDK_RESEARCH.md`；待验证与限制见 `BUG_TRACKER.md`；未决问题见 `OPEN_QUESTIONS.md`。

---

## 1. 仓库隔离、安全与诚实验证铁律

1. **唯一可修改仓库**：工作区三端平级（`Velora-Baidu/`、`Velora-Web/`、`Velora-AMap/` + 根目录 `README.md`），所有高德版代码与文档改动仅限 `Velora-AMap/`；**严禁触碰** `Velora-Baidu/`、`Velora-Web/` 或工作区根目录 `README.md`。
2. **双开共存独立沙盒**：固定 `applicationId = "com.zouhu.speedlimit.amap"` 与应用名 `Vela AMap`（`namespace` 保持 `com.zouhu.speedlimit`），与正式版 `com.zouhu.speedlimit` 同机共存安装、数据互不覆盖；**不要改包名或签名**，否则高德 Android Key 鉴权失效。
3. **保护工作区与本地配置**：严禁随意 `git reset --hard` 或 `git clean -x`，务必保留 `.gitignore` 内的 `local.properties`。
4. **源码零密钥、零绝对路径与公开包策略**：
   - **源码仓铁律（永不妥协）**：`local.properties` 永不入库，Git 源码、文档、提交说明严禁写入真实 Key / AK / 密码或个人本机绝对路径；
   - **正式 Release 发行策略**：公开包由 `tools/release-apk.ps1` 构建为正式 `release` 变体（`debuggable=false`、16 KB `zipalign -P 16` + 9/9 ELF 校验、零 `ProbeActivity`/模拟器/演示页），仍按产品决策保留内置高德 Key 与 MiMo Key 以支持开箱即用（用户可在设置页覆盖自有 Key）；当前正式版继续沿用既有签名（同一 SHA-1，版本迭代无需更换或补录），若未来主动切换独立 `keystore.properties` 正式签名，**必须先在高德控制台增补一次新 SHA-1**（且老用户需卸载重装）。
5. **诚实证据纪律**：任何未经对应层级实测的表现一律如实标注【未验证】；编译通过、单测绿、室内模拟 ≠ 实车/真实道路可用；外部 SDK 能力与回调签名必须以实装 AAR/JAR 字节码和官方文档为准，严禁臆测。
6. **Debug 源码与单测隔离**：`AmapDiagActivity` + `AmapDiagLogger` 已随 Release 化迁入 `app/src/main/.../diag/`（单测位于 `app/src/test/.../diag/`），且保持 `exported="false"`；纯调试探针/模拟器/演示页留在 `app/src/debug/`（`exported="false"`，Release 构型完全剔除），凡依赖 Debug 专属类的单测必须放 `app/src/testDebug/`，不得破坏 `testReleaseUnitTest`。
7. **跨端问题台账白名单边界**：工作区根目录 `CROSS_END_REGISTRY.md` 是三端唯一允许读写的跨端白名单文件；高德端只更新 AMap 列与关联提交列中的 AMap 部分，不修改 Baidu / Web 列，且不得读取或修改 `Velora-Baidu/`、`Velora-Web/` 等平级目录源码；跨端可复用的根因级问题追加到表尾并将其他端初始标 `待查`，接手或发版前批量核对 `待查` 项；台账内不写密钥、密码、个人绝对路径。

---

## 2. 已拍板核心决策（D-01 ～ D-14）

| 编号 | 决策项 | 现行结论 | 状态 |
|---|---|---|---|
| **D-01** | 代码隔离方式 | 彻底物理切出为独立公开 Git 仓库 `Vela-AMap`（本地目录 `Velora-AMap/`，远端 `https://github.com/zouhhx/Vela-AMap.git`），与 `Velora-Baidu/`、`Velora-Web/` 平级隔离；手机端 `com.zouhu.speedlimit.amap` 共存安装 | ✅ 已落地 |
| **D-02** | SDK 与数据路线 | **全高德**：移除全部百度 SDK、RxJava 1.3.8、Glide 4.16.0，统一使用高德合包 `navi-3dmap-location-search:11.3.100_3dmap11.3.100_loc11.3.101_sea9.8.1`（原生 16 KB 对齐） | ✅ 已落地 |
| **D-03** | 高德 Key 配置 | 个人实名账号绑定 `com.zouhu.speedlimit.amap` + 本机签名 SHA-1，凭据仅存 gitignored `local.properties`（并支持设置页加密覆盖） | ✅ 已配置 |
| **D-04** | 无头导航架构（无 `AMapNaviView`） | 坚持不挂高德内置 `AMapNaviView`；保留自有单 `TextureMapView` + 自绘导航图层（`AmapNavRouteVisuals`）+ 现有 `NavHud` + MiMo `TtsPlayer`；**严禁重建/条件移除 `TextureMapView`** | ✅ 已落地 |
| **D-05** | 巡航 ↔ 导航互斥序列化 | 高德 `startAimlessMode` 与 `startNavi` 共享进程级 `AMapNavi` 单例且官方硬互斥；统一由 `AmapNaviCoordinator` 在主线程序列化切换，并全程关闭高德内置 TTS 音轨（`setUseInnerVoice(false, true)`） | ✅ 已落地 |
| **D-06** | 120 FPS 地图交互基线 | 首页小地图与展开大地图统一 `MAP_DEFAULT_ZOOM = 16.8f`（0 LOD 跳变）；纯 GPU 平移 + 零 Offscreen `MapFeatherCurtains`；`CruiseLayer`/`MapChrome` 离布局常驻；事件驱动 `RENDERMODE_CONTINUOUSLY ↔ RENDERMODE_WHEN_DIRTY`（静止零后台 GPU 空转） | ✅ 已真机验收（室内） |
| **D-07** | 底图风格与夜间导航策略 | `MapChrome` 与设置页共享 `SettingsRepository.mapStyle`（极简自定义 `velora` / 高德标准 `standard` / 高德导航 `navi`）；极简自定义在日间浏览↔日间导航统一用 `MAP_TYPE_NORMAL` + 离线 `velora_light`；**夜间导航（`navActive && darkMap`）直切高德内置低眩光 `MAP_TYPE_NAVI_NIGHT`**（规避自定义 `mode=0` 下纯黑底色刺眼白路与日间光照白楼）；跨模式切回自定义走「冻帧遮罩 + 两阶段」保护 | ✅ 已真机验收（室内） |
| **D-08** | 无头导航相机与跟车模型 | 移除 `setPointToCenter`（消除总览↔跟随 22% 锚点硬跳），默认采用 **`58°` 3D 倾角** + 倾角自适应前瞻中心偏移（`computeDrivingCameraTarget` + `drivingLookaheadOffsetDp`，竖屏车标稳定落于距底约 **`21%–22%`** 释放前方视野、小屏/横屏自动防压底）；车标与罗盘改屏幕朝向正圆（`.setFlat(false)`）消除大倾角压扁；以 VSync 帧锁插值（`withFrameNanos` + 80ms 1 Hz 缓冲）同帧推进相机/车标/已走置灰替代 `320ms animateCamera`；`520ms` 指数缩放耦合（`2^(-z)`）总览滑行与动态跟踪 `endPoseProvider`；进导航静止（`< 3 km/h`）锁定规划路线切线方向 | ✅ 已真机确认（模拟导航，2026-12-28；实车【未验证】） |
| **D-09** | 路线预览加载门控 | 遵循百度版纯净体验：算路与首次目标视野瓦片未就绪前，顶部提示「规划路线中…」、中间显示 `colors.mapBg` 圆角中性遮罩、底部按钮禁用；底层直跳 `moveCamera(bounds)`（零中间层级废瓦片）+ 短暂连续渲染 + 连续 2 次 `onMapScreenShot(..., status == 1)` 确认（3.2s 超时兜底 + 尾批脉冲），就绪后一次性淡入并**彻底卸载遮罩**（`rememberUpdatedState` + `shouldShowPreviewCover`，禁止在无 key `remember { derivedStateOf }` 中捕获普通局部变量），释放预览地图手势与选路卡片点击 | ✅ 已真机验收（室内） |
| **D-10** | 限速对象三分与无超速提示音 | 继承正式版 v3.1.1：道路限速、前方电子眼限速、区间限速严格独立、未知即隐藏；自由巡航无常态道路限速（`AimlessMode` 不下发）；导航态通过 `AMapNaviDriveListener.onUpdateNaviSpeedLimitSection(int)` 独立接收当前道路/路段限速（`>0` 仅展示左下角静态提示牌、`<=0` 隐藏，绝不填充电子眼/区间限速，实车【未验证】）；标红与 `SevereEdgeGlow` 唯一依据活跃测速电子眼（800m）或区间测速自身限速；**显式 SDK 例外**：高德导航 `AMapNaviCameraInfo.getAverageSpeed()` 不提供速度覆盖率字段，区间均速可见门槛为 `avg > 0`（不适用百度/Web 本地自算的 70% 覆盖率规则）；全端无超速提示音 | ✅ 已落地（实车【未验证】） |
| **D-11** | 搜索配额保护 | 针对高德个人搜索 5,000 次/月紧缺配额：打字联想采用 `450ms` 防抖 + `≥2` 字才触发单次请求；有定位时的通用分类词（如「地铁站」「充电」「加油站」「服务区」等）改用单次附近 `PoiSearchV2`（`SearchBound` 50 km + `setDistanceSort(true)`，替换 Inputtips 而非叠加，不增加每轮请求数且兼顾高速/郊区召回），其余具体地点/地标词仍用 `Inputtips`；**Inputtips 弱网超时或 SDK 报错绝不触发 `PoiSearchV2` 回退**（仅 `rCode == 1000` 且确实 0 结果时回退一次，且迟到有效结果仍回写不浪费），配额耗尽时提示在设置页填入自有 Key；`SearchRanking` 同步百度端 `Q-30` 门词排序与 `CE-021` Bucket 2 短子串占比门控（`isSubstantialQuerySubmatch`），并做标点无关匹配、公交站/出入口（含尾括号）/停车场等附属设施降权、地铁分类出入口降权（不误伤地库充电站）与地铁↔公交模式错配前置降权；`NavSearchScreen` 发布新结果与清空查询同步回顶（`CE-020`） | ✅ 已落地 |
| **D-12** | Release 诊断与 Debug 工具分层 | 开发者选项（7 连点版本号）在 Release 与 Debug 均开放：Release 仅暴露 `exported="false"` 的统一 Compose `诊断与日志`（`AmapDiagActivity` + `DiagFileProvider`，限容轮转且不落盘/不导出原始经纬度）；Debug 额外提供 `高德真实模拟导航` 与双演示页，且 `app/src/debug/AndroidManifest.xml` 全量 `exported="false"` | ✅ 已落地 |
| **D-13** | 不可变版本发布制（一版一 Tag 一 Release） | 废止 `--clobber` 覆盖旧 Release 附件的做法：历史 `v1.0.0-beta` Release 已由用户删除（Tag `c47d7be` 仍保留，不再恢复）；自 `v1.0.0`（`versionCode 42`）起每次公开发版必须递增 `app/build.gradle` 的 `versionCode`（`+1`）与 `versionName`，对发版提交打独立 Tag `v<versionName>` 并新建独立 GitHub Release（最新正式版设为 `Latest`），只写相对上一版的增量 Release Notes + `Full Changelog` 对比链接 + SHA-256；自 `v1.0.0` 起的历史 Release 与 APK 永久保留不覆盖 | ✅ 已落地（`v1.0.0 / 42` 起执行） |
| **D-14** | 正式版定调与语义化版本 | 自 `v1.0.0`（`versionCode 42`）起高德版统一定调为**正式版**（不再使用 Beta / 实验版称谓）；后续迭代遵循语义化版本（SemVer）：Bug 修复递增 PATCH（`1.0.1`）、向后兼容的小功能迭代递增 MINOR（`1.1.0`）、不兼容变更新增 MAJOR（`2.0.0`），每次发版 `versionCode` 仍固定 `+1`；签名继续沿用既有 keystore（同一 SHA-1），无需因版本迭代更换签名或补录 SHA-1 | ✅ 已拍板 |

---

## 3. 高德 SDK `11.3.100` 实证坑点与禁止事项（切勿踩回）

以下均经 `javap` 字节码核查或真机实测证实，后续开发**严禁违反**：

### 3.1 隐私合规顺序红线
- 8.1.0+ 强制在触碰任何地图/导航/搜索/定位 API 之前，对 `MapsInitializer`、`ServiceSettings`、`AMapLocationClient`、`NaviSetting` 四端依次调用 `updatePrivacyShow(ctx, true, true)` + `updatePrivacyAgree(ctx, true)`，并由 `AmapSdk.initialize` 统一注入 Key。漏调任一端会导致 `TextureMapView` 白屏、回调异常或抛异常。

### 3.2 双回调陷阱：车道清空、语音双播与算路双触发（【字节码 + 实车日志确认】）
- **车道清空**：高德 `SinkGuideObserver.b(LaneInfo)` 会先回调新版 `showLaneInfo(AMapLaneInfo)`，再立刻回调已废弃的三参 `showLaneInfo(AMapLaneInfo[], byte[], byte[])`（数组内是 `laneCount = 0` 空壳）。**禁止**在废弃三参回调里更新或清空车道，必须留空忽略。
- **语音双触发**：高德 `core/s.class` 会同时连调 `onGetNavigationText(String)` 与 `onGetNavigationText(int, String)`。**禁止**在已废弃单参重载里播报，仅消费双参 `onGetNavigationText(int, String)`。
- **算路成功/失败双触发**：高德 `SinkRouteObserver.a(int, int, int, int)` / `onNewRouteError` 与 `Ae8Control` 会背靠背连发旧版 `onCalculateRouteSuccess(int[])`（`what=28`）+ 新版 `onCalculateRouteSuccess(AMapCalcRouteResult)`（`what=40`），以及旧版 `onCalculateRouteFailure(int)`（`what=29`）+ 新版 `onCalculateRouteFailure(AMapCalcRouteResult)`（`what=39`）。**禁止**同时消费新旧两个重载（否则每次规划与偏航重算都会双倍解析路线折线、双刷图层版本号），必须仅消费 `AMapCalcRouteResult` 重载；且导航激活期（`guideActive == true`）重算返回多路线时必须优先对齐引擎已选中的 `naviPath`，不得盲调算路前接口 `selectRouteId(orderedIds[0])`。

### 3.3 跨模式切换自定义样式被 C++ 异步重载冲掉（【字节码 + 真机确认】）
- **根因**：高德 `AMapDelegateImp` + `AMapCustomStyleManager.i()` + native C++ `nativeSetMapModeAndStyle` 在切换 `(mode, time)`（如夜间导航 `MAP_TYPE_NAVI_NIGHT [2,1]` → 极简自定义 `MAP_TYPE_NORMAL [0,0]`）时，C++ 内部内置样式重载为异步执行；若在同帧直接调用 `setCustomStyleData`，会被紧随其后的内置样式重载**彻底冲掉并卡死在高德标准底图**（2026-12-13 真机证实）。
- **唯一正确做法**：
  1. 凡 `previous != null && next.customAssetDir != null && previous.effectiveEngineMapType != next.customMapType`，必须走 `needsTwoPhaseStyleSwitch` 两阶段：Phase 1 禁用自定义 + 切 `mapType` 等 `180ms`，Phase 2 仅调用 `applyCustomStyleOnly`（**不重写 `aMap.mapType`**）并等 `70ms`；
  2. 为彻底消除 Phase 1 那 `180ms` 的高德标准底图闪现，**必须在 Phase 1 前先同步抓 `TextureView` 半分辨率冻帧覆盖（`snap()` 上屏 + `withFrameNanos` 双帧确认）**，待 Phase 2 画齐后再 `FadeOutSpec` 淡出（2026-12-13 真机 4/4 `ok=true frame=true` 证实）。
  3. 非跨模式写入自定义样式（`apply()` `cached != null` 分支与 `applyCustomStyleOnly()`）**不要再额外写 `aMap.mapType = ...`**，避免多投递异步 GL Runnable `m0$j` 引发单帧标准图竞态。

### 3.4 `Polyline` 纹理朝向（【资源 + 真机确认】）
- 对照 SDK 内置 `assets/tracelinetexture.png` 与真机截图证实：高德 `Polyline` 自定义纹理纵轴 **`y = 0`（顶部）朝向行驶前方**。绘制路况色带白箭头（`navRouteStripBitmap`）时箭头尖端必须朝上，切勿倒绘。

### 3.5 `Marker.setRotateAngle` 旋转方向与非贴地正圆公式（【字节码 + 真机确认】）
- 高德 `Marker.rotateAngle` 定义为**逆时针角度**（与罗盘顺时针航向相反）。贴地 Marker（`.setFlat(true)`）经 `AmapNavRouteVisuals.toAmapMarkerRotateAngle(bearing)`（`(360 - bearing) % 360`）转换。
- 在 `58°` 等大倾角下，贴地圆会纵向压扁至 $\cos(58^\circ) \approx 0.53\times$；导航车标与指南针环须使用屏幕朝向 `.setFlat(false)` 保持 100% 正圆，且经高德 `MovingPointOverlay` 字节码实证其屏幕旋转角度为 `(360 - worldBearing + cameraBearing) % 360`，必须经 `AmapNavRouteVisuals.toAmapScreenMarkerAngle(worldBearing, cameraBearing)` 并在行进 VSync 帧、过场滑行与 `onCameraChange` 中同步更新。
- 长生命周期 `LaunchedEffect`（如 VSync 行进循环）内通过局部函数读取 `navDrivingTiltDeg` / `navCameraHeight` 等 Composable 形参时，**必须先经 `rememberUpdatedState` 包装**，否则切换倾角或视角高度后会在过场结束瞬间被旧闭包弹回。

### 3.6 `RENDERMODE_WHEN_DIRTY` 脏帧唤醒（【字节码 + 真机确认】）
- `GLMapRender` 在 `RENDERMODE_WHEN_DIRTY` 下 `mDrawFrameTickCount` 归零后不再自绘；刚下载完的远端瓦片或刚提交的样式更新会停在内存里不刷新，直到用户触摸地图。
- **规则**：每次从 `RENDERMODE_CONTINUOUSLY` 切回 `RENDERMODE_WHEN_DIRTY`，或写入 `setCustomMapStyle` / `mapType` / 静态 `moveCamera` 后，必须补调 `aMap.runOnDrawFrame()`。

### 3.7 路线预览 `onMapScreenShot(..., status == 1)` 假就绪（【字节码 + 真机确认】）
- `GLMapEngine.isEngineRenderComplete` 通过 `onMapScreenShot(bitmap, status)` 的 `status == 1` 暴露；但在冷缓存跨省长途（如 340–630 km）刚 `moveCamera` 后，引擎可能在基础瓦片与路网/城市标注批次之间短暂闪出一次 `status == 1`。
- **规则**：预览掀开前必须要求**连续 2 次 `status == 1` 确认**（间隔 `220ms`）并配 `3.2s` 硬超时兜底；若超时退出则补 3 次温和 `runOnDrawFrame()` 脉冲。

### 3.8 精简语音防 1 Hz 距离 tick 取消、在线超时过期丢弃与离线系统 TTS 兜底（【代码 + 单测确认】）
- `AmapNavSource.attachVoice` 必须经 `compactVoiceCueFlow` 先按 `cue?.key` 去重（`distinctUntilChangedBy`），再交给 `CompactTtsDispatcher` 走 `speakAndWait` 播完当前句 + 单待播槽 + 同转向冷却 + 过期丢弃（仅到达/偏航或 `≤100 m` 不同转向允许抢占），且无论到达播报成功、失败还是取消都必须可靠触发 `onArrivalSpeechSettled()`；同时 `AmapNavSource` 在导航激活态持续持有有限时长 `PARTIAL_WAKE_LOCK` 直至 `stop()` 退出（到达态绝不提前释放，巡航态绝不持锁）。
- `TtsPlayer` 强制配置 OkHttp `callTimeout = 4.5s`（`TtsPlaybackPolicy`），仅对 `≤ 1.5s` 非超时瞬断做单次快重试，合成/失败总耗时 `> 6s` 静默丢弃避免过路口补播；超时/失败/空 Key 在有效期内自动切 `LocalTtsFallback` 离线系统 `TextToSpeech`（并行预热、与 `MediaPlayer` 共享导航 `AudioAttributes` + `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK` 令牌归还、`AndroidManifest.xml` 声明 Android 11+ `<queries>` `TTS_SERVICE`、`CruiseScreen` `onDispose` 调 `tts.release()`），被 `stop()` 抢占或取消时绝不触发离线兜底；`TtsHttpTimingListener` 记录脱敏分阶段耗时。

### 3.9 自由巡航 `AimlessMode` 与无头导航底层能力边界（【字节码 + `.so` ARM64 反汇编 + 实车日志确认】）
- **巡航车道硬边界证据闭环**：`libAMapSDK_NAVI_v11_3_100.so` 内虽存在 `dice::naviservice::CruiseModuleLaneExt`（读取 `GDROADCRUISEATTR` 生成内部事件 `LBSNaviCruiseLaneInfoEvent` 仅供封闭 C++ Eyrie `AMapNaviView` 组件 `CruiseEventNotifyinfoComponent` 渲染），且 Java `SinkGuideObserver.a(LaneInfo)` 残留 `NaviType.CRUISE (3)` 旧分支，但 **C++ `NaviCruiseScene::bindObserver`（`0x1ab38dc`）仅向 JNI `AMapNaviCoreObserver` 桥接 4 类 `cruise` 消息（设施、电子眼、巡航统计、巡航拥堵），根本未订阅/转发 `LBSNaviCruiseLaneInfoEvent` 至 `onShowNaviLaneInfo`**；高德公开 Search SDK `9.8.1` 与 Web Service HTTP（逆地理 `/v3/geocode/regeo`、抓路 `/v4/grasproad/driving`、驾车规划 `/v3` & `/v5`）亦均无车道拓扑字段。禁止在 UI 或 Demo 中伪造巡航车道。
- **巡航双回调枚举空间分离（修正旧“统一 `type=4`”假设）**：`AimlessModeListener` 的两个回调虽共用 `AMapNaviTrafficFacilityInfo`，但底层 `broadcastType` 来自**两套不同枚举空间**：
  1. `onUpdateTrafficFacility`（`TrafficRadarPublish`，SDK `11.3.100` 已过滤剔除 `0x30000030` 摄像头掩码，仅推道路警示标牌）使用 `NaviLimitType`（`4 = 测速摄像`）；
  2. `onUpdateAimlessModeElecCameraInfo`（`CruiseModuleCameraExt` → `NaviCruiseScene` `0x1ab3580`）直接写入首子摄像头 **`SubCameraExtType`**：**`7 = 单点限速拍照`**、**`25 = 区间测速起点`**、**`26 = 区间测速终点`**、`19 = 公交车道拍照`、`2/5/10/15/18/20/30` 等违章抓拍（该空间内 `4` **不是**测速眼，2026-12-25 实车日志亦实证下发 `13/14/17` 非测速子类型）。`AmapCruiseProvider` 与 `AmapMappers` 必须按 `AimlessFacilitySource` 严格区分两套枚举空间；巡航态虽能对 `25`/`26` 给出区间起点/终点接近胶囊，但因无规划路线 `linkId`、区间中段回调为空且随时可驶离，C++ 自身亦不做巡航区间均速配对（仍无原生完整区间均速）。
- **导航态上游提前量与道路限速本质**：`.so` 内置配置实证导航单点电子眼上游推送窗口为高速 `599m` / 快速路 `499m` / 普通道路 `399m`，导航区间起点 `400m`，导航车道 `500m`（高速 `800m`）；`onUpdateNaviSpeedLimitSection(int)` 由 C++ `SpeedLimitSectionProvider`（`/ws/transfer/navigation/cloudsection` 云端标注限速路段）驱动，**并非**全路网逐 Link 静态限速（底层 `ae.guide.NaviInfo.curLinkSpeed` 与 `ae.route.RouteLink.getSpeed()` 在 Java `SinkGuideObserver`/`SinkRouteObserver` 包装层均未拷贝丢弃）；`getStructuredInfoInRoute()` / `getStructuredInfoInNavi()` 经反汇编（`0x1a2eb3c` / `0x1a2f04c`）与 2026-12-25 实车日志双重证实仅返回起终点 POI / 路线基础信息 / 剩余里程与 ETA，不含任何限速、车道或红绿灯字段。
- **近景 3D 车道级底图与路口放大图能力边界（【字节码 + `.so` 反汇编 + 模拟导航真机确认】）**：高德 SDK `11.3.100` 标准公开矢量底图无法绘制车道级分道线与立体立交（`<scene type="lane_navi">` / `LNDS` / `sdplus` 为封闭企业/车机授权且未开放公开接入）；但个人免费 Key 在高德导航下经 2026-12-28 模拟导航真机 `[AMAP_CROSS]` 探针实锤可稳定收到 `showCross`（`500×320` 现成实景路口图 Bitmap）与 `showModeCross`（约 `3KB` 3D 路口矢量数据包）回调，可供后续阶段 B 按需接入实景路口放大图浮卡。
