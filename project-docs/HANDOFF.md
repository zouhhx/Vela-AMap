# HANDOFF.md — Vela AMap 开发交接基线

> 版本：`1.3.7`（`versionCode 54`，`applicationId = com.zouhu.speedlimit.amap`，应用名 `Vela AMap`）
> 最后更新：**2027-01-01**
> 代码基线：`main`（Tag `v1.3.7`，代码提交 `a1aeb7e`，在 `v1.3.6` `fc184ee` 基础上完成 M31 `CE-025` 巡航/浏览态背景地图纯显示层同帧平滑跟随：新增 `BrowseMapCameraFollower` 与 `CE-019` `BrowseCarMarkerSmoother` 共用 `withFrameNanos` 循环，行驶或室外 `accuracyM <= 25 m` 零死区锁中、仅静止低精度保留室内防抖、`420 ms` 三次缓出残余偏移收敛、展开态单指拖图脱离/双指缩放旋转保留与回中/收起/退导航自动恢复、首页小地图锁 `60 fps` 节电与 `MapEdgeBlur` 跟车期抑制回读并在停稳/收起/切页/切后台恢复；GitHub Release `v1.3.7` 托管 `Vela-AMap-v1.3.7-public.apk`，历史 `v1.0.0` ～ `v1.3.6` 永久保留）
> 依赖基线：`com.amap.api:navi-3dmap-location-search:11.3.100_3dmap11.3.100_loc11.3.101_sea9.8.1`

---

## 1. 一句话现状

Vela AMap（原 `Velora AMap`）已完成从百度到**全高德 `11.3.100`** 的底层迁移，并在 `68dbdc1` → `7fe4efd`（M10）、`e0804d6` → `519e5fd`（M11 公开仓整理与 `v1.0.0-beta` 首发）及 `c1ab9c4`（M12 Release 化收口与红队核实修复）中落地了 **120 FPS 小地图展开/拖动、3 档底图快捷切换、自绘无头导航视觉（宽幅路况色带/已走置灰/3D 转向箭头/车标指南针/3D 建筑）、前瞻中心偏移 + 指数缩放耦合总览滑行、精简语音与车道双回调修复、迁入 `main` 的限容脱敏 `AmapDiagActivity`、路线预览双确认中性遮罩、退出夜间导航冻帧两阶段零闪现切换，以及 `debuggable=false` 正式 Release 打包与配额/竞态修复**。
其中室内真机可验的核心交互（含冷缓存跨省预览与夜间退导航 4/4 零闪现）已通过实机验收；自 `v1.0.0 (42)` 起高德版正式定调为 **1.0.0 正式版**（`D-14`，后续按 SemVer 迭代）；**所有涉及真实道路行驶/实车定位与高德 `AimlessMode` 巡航电子眼的表现仍为【未验证】**。

---

## 2. 当前事实快照

| 项 | 值 |
|---|---|
| 仓库与分支 | 独立公开 Git 仓库（`origin = https://github.com/zouhhx/Vela-AMap.git`）；`main` 同步至 Tag `v1.3.7`（正式版 `1.3.7 / 54`，代码提交 `a1aeb7e`，含 M31 `CE-025` 巡航/浏览态背景地图纯显示层同帧平滑跟随与展开态手势仲裁）；GitHub Release `v1.3.7` 托管 `Vela-AMap-v1.3.7-public.apk`（`142,753,053` 字节 / `136.14 MiB`，SHA-256 `4ECC8A0F37479FDFA351C24FEE7569D3CE55736EDF78BB5880066267741F1BB6`），历史 `v1.0.0` ～ `v1.3.6` Release 与 Tag 永久保留；`v1.0.0-beta` Release 已由用户删除（Tag `c47d7be` 保留） |
| 跨端工作区隔离 | 工作区三端平级（`Velora-Baidu/`、`Velora-Web/`、`Velora-AMap/` + 根目录 `README.md`）；**严禁触碰** `Velora-Baidu/`、`Velora-Web/` 与工作区根 `README.md`（跨端白名单 `CROSS_END_REGISTRY.md` 除外，且仅改 AMap 列） |
| JVM 单测 | `testDebugUnitTest`：**456 / 454 passed / 2 skipped / 0 failures**；`testReleaseUnitTest`：**445 / 443 passed / 2 skipped / 0 failures** |
| 发行包与密钥策略 | 源码仓严守零密钥（`local.properties` 永不入库，`build.gradle` 已彻底切断旧百度凭据读取）；由 `.\tools\release-apk.ps1` 构建正式 `release` 包（`debuggable=false` + 16 KB 校验，保留内置高德/MiMo Key 开箱即用，设置页可覆盖）；**`D-13` 不可变版本发布制已执行**（自 `v1.0.0` 起历史 Release 永久保留，每版递增 `versionCode`（`+1`）+ 独立 Tag `v<versionName>` + 独立 GitHub Release，严禁再覆盖旧 Release；`v1.0.0-beta` Release 已由用户删除，Tag 保留）；**`D-14` 正式版定调 + 语义化版本**（Bug 修复 PATCH / 向后兼容小功能 MINOR / 不兼容 MAJOR）；签名继续沿用既有 keystore（同一 SHA-1），版本迭代无需更换或补录 SHA-1 |
| 16 KB 页对齐 | `python tools\check_16kb_alignment.py` 实测 **9/9 个 `arm64-v8a/*.so` 全部 16 KB 对齐（exit 0）** |
| 最近真机验收 | 2026-12-28（用户确认）：M29 导航默认 `58°` 倾角、车标距底约 `21%–22%` 落点、正圆车标/罗盘抗畸变、VSync 帧锁行进插值与模拟导航连续进出/`45°↔58°` 切换稳定保持均经真机模拟导航验收满意，且实测确认个人 Key 可稳定收到 `showCross`（`500×320` 实景路口图）与 `showModeCross`（`3KB` 3D 路口数据）回调；2026-12-26（用户确认）：M28 导航顶部一体化紧凑引导卡扁平化与三层退场防闪塌（`CE-017`）装包真机确认满意；2026-12-20（用户确认）：M14 复合车道 `frontLane` 单分支高亮（`CE-002`）真机实测通过；2026-12-18（用户反馈）：搜索排序/分类附近召回（`AMAP-SEARCH-01`）与到达播报语料修正（`AMAP-NAV-05`）真机确认通过；2026-12-17（`b051ad1`）：M13 路线预览页手势/切线/过路费/横滑真机通过；2026-12-13（Xiaomi M2012K11AC / Android 13 / 120 Hz）：路线预览 4/4 冷缓存长途 `complete=true`；夜间退导航 4/4 `twoPhase` 无闪现；此前 `68dbdc1` / `30b6e5e` 已真机验证 120 FPS 展开/拖动与夜间导航 `MAP_TYPE_NAVI_NIGHT` 视觉 |

---

## 3. 下一会话待办与待验证清单

> **铁律**：编译通过、单测全绿、室内模拟 ≠ 实车可用。完整逐项追踪与编号见 `BUG_TRACKER.md` §3；未决/待决策见 `OPEN_QUESTIONS.md`。

### P0 — 室内真机即可复测（尚未完整复测项，【未验证】）

1. **进导航初始朝向与路线箭头**（`51256d0`）：原地静止（`0 km/h`）进导航时相机与 3D 车标是否立刻朝向规划路线切线方向，不被 GPS `0°`/漂移带偏，且路况色带白箭头朝行驶前方；
2. **导航「总览 ↔ 跟随 / 回正」与 3D 前瞻偏移**（`51256d0` + M29）：`58°` 倾角、距底约 `21%–22%` 落点、正圆车标/罗盘与 VSync 丝滑跟车已在模拟导航验收通过；总览切入/退出滑行与单指拖图后「回正」/ 6s 自动回正及真实道路跟车平滑度待补测；
3. **模拟/实路导航端到端复测**（`e52e549` / `a2b438f` / M14）：确认精简播报中途连播不被 1 Hz 距离刷新取消、「左转」多音字停顿与第三声读音改善听感、原生语音无双播、三向车道 `FORK_BOTH` 宽画布比例协调（复合车道 `frontLane` 单分支高亮已于 2026-12-20 经用户真机确认通过）；
4. **冷启动小地图显现、短途预览与深色/浅色底图切换**：冷启动首屏小地图速度与 5 km 内短途预览（`AMAP-MAP-02` 剩余项；M13 预览交互/过路费/横滑已于 2026-12-17 真机通过）；深色模式退出导航（`velora:6 → velora_dark`）与 `MapChrome` 快捷菜单跨模式切回极简自定义均无标准底图闪现；
5. **基础继承项回归**：零百加速及 Debug 演示页（`NavAlertDemoActivity` / `CruiseDemoActivity`）无回归；
6. **到达后自动返回主大底图与 TTS 播完协同**（`a66329d` / `697eda8` / M22）：到达后等待 MiMo 到达播报播完再留 1.5 秒缓冲（最短 4 秒、最长 10 秒上限兜底）自动结束导航回主大底图，且期间手动退出正常、锁屏/切后台到达仍稳定触发且恢复后状态一致（`AMAP-NAV-06`；到达播报语料 `AMAP-NAV-05` 与搜索排序 `AMAP-SEARCH-01` 已于 2026-12-18 经用户反馈验证通过）。

### P1 — 真实道路 / 实车验证（【未验证】）

7. **高德自由巡航电子狗（`startAimlessMode(3)`）实车表现**：真实道路行驶下 `AimlessFacilitySource` 分离后的测速电子眼（`SubCameraExtType = 7`）与区间起终点接近胶囊（`25 / 26`）坐标打点、距离递减、`limitSpeed` 数值、非测速子类型过滤、过点空数组清除与 `STALE_CAMERA_MS = 18s` 过期淘汰，以及巡航态单点超速标红 + 全屏红光闪烁（`v1.3.3` 单测通过，实车【未验证】）；
8. **高德真实导航态引导与警示**：实车 `onNaviInfoUpdate` 转向与距离、城市快速路/高速云端限速路段 `onUpdateNaviSpeedLimitSection` 道路限速提示、`AMapLaneInfo` 实时车道高亮、`updateCameraInfo` / `updateIntervalCameraInfo` 测速电子眼与区间均速、3D 车头跟随平滑度、偏航重算（含 `v1.3.3` 单通道 `AMapCalcRouteResult` `calcType` + 主路线对齐及 `[AMAP_MATCH]/[AMAP_PARALLEL]/[AMAP_NOTIFY]` 脱敏日志样本）、MiMo TTS 实车/锁屏/后台连续播报（均待实车验证）；
9. **零百加速实车验证**：1 Hz GNSS 0–100 成绩、松油门/动能回收 `12 km/h` 终点容差、振动下加速度计误触率与车载蓝牙播报。

---

## 4. 不可踩坑红线速查（完整论证见 `DECISIONS_AND_BOUNDARIES.md`）

1. **只改 `Velora-AMap/` 仓库**：工作区三端平级，严禁触碰 `Velora-Baidu/`、`Velora-Web/` 或工作区根目录 `README.md`；严禁 `git reset --hard` 或 `git clean -x` 破坏 gitignored 的 `local.properties`；严禁把真实 Key/AK 或本机绝对路径写入代码/文档/提交。
2. **严守极简设计系统**：见 `DESIGN_SYSTEM.md`——统一 `SlmMotion`、`slmFloatingCard`、`slmPressable`、同心圆角、0 组合期读动画值；禁止堆砌解释性小字和多余弹窗；无超速提示音、提示与警示彻底分离。
3. **不要破坏 120 FPS 地图交互**：保留 `MAP_DEFAULT_ZOOM = 16.8f`、纯 GPU 平移 + 零 Offscreen `MapFeatherCurtains`、离布局常驻 `CruiseLayer`/`MapChrome`、事件驱动 `shouldUseContinuousMapRender` / `syncRenderMode`，禁止重建 `TextureMapView`。
4. **高德 SDK `11.3.100` 六大实证坑点（切勿踩回）**：
   - **双回调清空车道/双播语音/双触发算路**：忽略废弃三参 `showLaneInfo(AMapLaneInfo[], byte[], byte[])`、单参 `onGetNavigationText(String)` 与旧版 `onCalculateRouteSuccess(int[])` / `onCalculateRouteFailure(int)`（仅消费 `AMapCalcRouteResult` 重载，且导航重算对齐引擎 `naviPath`）；
   - **C++ 跨模式重载冲掉自定义样式**：`effectiveEngineMapType != next.customMapType` 切回自定义样式必须走「冻帧遮罩 + 两阶段（`prepareModeSwitch` → `180ms` → `applyCustomStyleOnly` → `70ms`）」；
   - **`Polyline` 纹理朝向**：纵轴 `y = 0`（顶部）朝行驶前方，白箭头必须朝上绘；
   - **`Marker.setRotateAngle` 方向**：逆时针角度；贴地 Marker 经 `toAmapMarkerRotateAngle(bearing)` 转换，导航屏幕朝向正圆 Marker（`.setFlat(false)`）须经 `toAmapScreenMarkerAngle(worldBearing, cameraBearing)` 转换；
   - **`RENDERMODE_WHEN_DIRTY` 瓦片/样式不重绘**：切回 `WHEN_DIRTY` 或写入样式后必须补 `aMap.runOnDrawFrame()`；
   - **路线预览单次 `status == 1` 假就绪**：须经 `moveCamera` 直跳 + 短暂连续渲染 + 连续 2 次 `status == 1` 确认（3.2s 超时兜底 + 尾批脉冲）。
5. **Debug 单测隔离**：引用 Debug 类的单测一律放 `app/src/testDebug/`，不得放进 `app/src/test/`。
6. **跨端问题台账**：工作区根目录 `CROSS_END_REGISTRY.md` 是三端唯一允许读写的跨端白名单文件；只维护 AMap 列（及关联提交中的 AMap 部分），不读取/修改 `Velora-Baidu/`、`Velora-Web/` 等平级目录源码，不改 Baidu / Web 列；跨端可复用的根因级问题追加到表尾并将其他端初始标 `待查`，接手或发版前核对 AMap 的 `待查` 项并更新；不写密钥、密码、个人绝对路径。

---

## 5. 关键代码入口

- **SDK / 样式 / 互斥协调**：`data/map/amap/AmapSdk.kt`（`AmapSdk`、`AmapNaviCoordinator`）、`data/map/amap/AmapMapStyle.kt`。
- **主页与地图核心**：`ui/screen/CruiseScreen.kt`、`ui/screen/MapScreen.kt`（`MapLayer`、`LiveAmapView`、`MapChrome`、`shouldUseContinuousMapRender`、`resolveContinuousRenderFps`、`shouldScheduleHomeEdgeSnapshot`、`awaitPreviewTilesReady`）、`ui/screen/BrowseCarMarkerSmoother.kt`、`ui/screen/BrowseMapCameraFollower.kt`。
- **无头导航与视觉**：`data/nav/AmapNavSource.kt`（`compactVoiceCueFlow`、`resolveNaviStartPlan`）、`data/nav/NavWakeLockGuard.kt`、`data/nav/AmapNavRouteVisuals.kt`、`data/tts/CompactTtsDispatcher.kt`、`data/tts/TtsPlayer.kt`、`data/tts/TtsPlaybackPolicy.kt`、`data/tts/LocalTtsFallback.kt`、`data/tts/TtsHttpTimingListener.kt`、`ui/nav/NavSearchScreen.kt`（`resolvePreviewRevealState`）、`ui/nav/NavHud.kt`、`domain/engine/NavAlertResolver.kt`。
- **巡航电子狗与映射**：`provider/amap/AmapCruiseProvider.kt`、`provider/amap/AmapMappers.kt`、`di/AppGraph.kt`。
- **设置、凭据与主题**：`ui/screen/SettingsScreen.kt`、`SettingsActivity.kt`、`data/settings/SettingsRepository.kt`、`SecretStore.kt`、`ui/theme/ThemePolicy.kt`、`ui/theme/Motion.kt`。
- **Release & Debug 诊断与 Debug 调试工具**：`app/src/main/.../diag/`（`AmapDiagActivity`、`DiagFileProvider`、`AmapDiagLogger`）；`app/src/debug/.../diag/`（`AmapEmulatorNavActivity`、`NavAlertDemoActivity`、`CruiseDemoActivity`，全部 `exported="false"`）。
- **核心单测**：`app/src/test/.../ui/screen/MapExpandPolicyTest.kt`、`ui/screen/BrowseCarMarkerSmootherTest.kt`、`ui/screen/BrowseMapCameraFollowerTest.kt`、`data/nav/AmapNavRouteVisualsTest.kt`、`data/nav/AmapNavSourcePolicyTest.kt`、`data/tts/TtsPlaybackPolicyTest.kt`、`ui/nav/NavHudFormatTest.kt`、`provider/amap/AmapMappersTest.kt`、`ui/nav/NavSearchQuotaPolicyTest.kt`、`diag/AmapDiagLoggerTest.kt`、`app/src/testDebug/.../diag/AmapEmulatorConfigTest.kt`。
