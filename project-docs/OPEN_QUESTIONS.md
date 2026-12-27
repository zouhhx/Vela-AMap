# OPEN_QUESTIONS.md — 仍未解决 / 待实车观察 / 待决策事项

> 基线：`1.3.5`（`versionCode 52`，2026-12-28 更新）。
> 本文仅记录**真正仍未拍板、需待实车数据再决定、或未来演进方向的开放问题**；SDK 硬边界与待验证清单见 `BUG_TRACKER.md`，已拍板结论见 `DECISIONS_AND_BOUNDARIES.md`。

---

## 1. 待实车数据后再评估（🟡 暂不盲改代码）

| 编号 | 事项 | 状态 | 背景与关闭条件 |
|---|---|---|---|
| **AQ-01** | `AmapCruiseProvider` 自由巡航电子眼过期窗口（`STALE_CAMERA_MS = 18s`）与过点淘汰策略 | 🟡 待实车 | 2026-12-25 实车日志已首次捕获 `onUpdateAimlessModeElecCameraInfo` 真实回调（均为无速限违章眼 `SubCameraExtType 13/14/17`，`ahead=false`），但尚未驶经带速限测速眼（`SubCameraExtType 7/25/26`）以观察过点后空数组/负距离下发时机；当前以 `source=="camera"` 空数组即清 + 18 秒无新回调自动过期兜底。关闭条件：实车驶过真实测速眼后核查 `[AMAP_CRUISE]` 过点清除延迟，决定是否引入本地 `PassedCameraTracker` 或调整超时窗口。 |
| **AQ-02** | 自由巡航仅支持区间起终点接近胶囊、无中段均速的长期取舍 | 🟡 待实车 | `.so` 反汇编已证实 `onUpdateAimlessModeElecCameraInfo` 会推送区间起点（`25`）与终点（`26`）及限速值（端侧已映射为「进入区间测速 / 区间测速结束」胶囊），但因自由巡航无规划路线 `linkId`、区间中段回调为空且随时可驶离，C++ 自身亦不做中段均速追踪（导航态原生完整支持）。关闭条件：实车经过区间测速路段观察巡航起终点胶囊与导航完整区间表现后，评估是否满足“防被拍”需求。 |
| **AQ-03** | 高德导航态 `onUpdateNaviSpeedLimitSection`（云端限速路段）/ `updateCameraInfo` / `updateIntervalCameraInfo` 与偏航/平行路实车表现 | 🟡 待实车 | `.so` 反汇编已结案两项前置疑问：① `getStructuredInfoInRoute/Navi` 仅含起终点 POI / 路线基础信息 / 剩余里程与 ETA（2026-12-25 实车 `[AMAP_STRUCT]` 同步印证），无隐藏限速/车道字段；② `onUpdateNaviSpeedLimitSection(int)` 由云端限速路段服务 `SpeedLimitSectionProvider`（`/cloudsection`）触发，普通支路/短途未覆盖属上游常态（2026-12-25 在进入城市快速路主线前 50m 退出导航故 0 条触发）；同时端侧已补齐 `[AMAP_MATCH]` / `[AMAP_PARALLEL]` / `[AMAP_NOTIFY]` 及重算 `calcType` 脱敏日志。关闭条件：实车完整驶入城市快速路/高速并经过固定测速、区间测速及主辅路/高架平行路段，核查 `[AMAP_SPD_LIMIT]` / `[AMAP_CAM]` / `[AMAP_ICAM]` / `[AMAP_MATCH]` / `[AMAP_PARALLEL]` / `[AMAP_ROUTE]`。 |

---

## 2. 正式版发布与长期运营决策（🔴 需拍板或控制台操作）

| 编号 | 事项 | 状态 | 候选项与考量 |
|---|---|---|---|
| **AQ-04** | 可选：独立 Release keystore 切换（非必须，与版本迭代无关） | ⏸ 可选 | 当前正式版继续沿用既有 keystore 签名（同一 SHA-1，可直接覆盖升级，**版本迭代无需更换签名或补录 SHA-1**）；`tools/release-apk.ps1`、`AmapDiagActivity` 迁入 `main` 及全量 `exported="false"` 均已落地。仅当未来主动切换独立 Release keystore 时，才需先在高德控制台为 `com.zouhu.speedlimit.amap` 补录一次新 SHA-1（且老用户需卸载重装）。 |
| **AQ-07** | 公开包内置高德 Key（个人搜索 5,000 次/月）与 MiMo Key 的长期配额风控 | 🔴 持续评估 | 已拍板正式 Release 包继续内置高德 + MiMo Key 开箱即用，且已通过防抖 + 禁超时/报错双发 `PoiSearchV2` + 配额耗尽提示引导用户填自有 Key 降低损耗；后续需随用户量观察高德控制台用量，评估是否设专用可轮换公开 Key 或限流方案。 |

---

## 3. 中低优先级待决策 / 长期观察（⏸ 按需拍板）

| 编号 | 事项 | 状态 | 候选项与考量 |
|---|---|---|---|
| **AQ-05** | 仓库内历史未使用的百度数据/Provider 源码及 `app/build.gradle` 旧 `buildConfigField` 清理 | ⏸ 低优先 | `data/map/baidu/*`（除 `CoordUtil` 与 `BaiduMappers.haversine`）与 `provider/baidu/*` 当前已不进入运行时主链路，也不引入任何百度 SDK；为保休眠源码编译，`app/build.gradle` 暂保留对应 `buildConfigField`。保留暂不影响 APK 体积与性能，可在正式版路线稳定后再批量清理。 |
| **AQ-06** | 高德正式版与百度正式版未来定位关系 | ⏸ 长期观察 | 待有车实测高德 `AimlessMode` 巡航电子眼 + 无头导航实路表现后，再决定 `Vela-AMap` 是长期作为独立分支与 `Velora-Baidu` 并行，还是逐步成为主力路线。 |
| **AQ-08** | 阶段 B 可选演进：实景路口放大图（`showCross` `500×320` Bitmap）浮卡接入 | ⏸ 待拍板 | 2026-12-28 模拟导航 `[AMAP_CROSS]` 探针已实锤个人免费 Key 可稳定接收 `showCross`（`500×320` 现成实景图）与 `showModeCross`（`3KB` 3D 矢量流）回调；详细设计规格与边界见下文 **§4 阶段 B 设计规格预案**，待用户明确指示后再启动开发。 |

---

## 4. 阶段 B 设计规格预案（实景路口放大图浮卡，对应 `AQ-08`）

> **定位**：阶段 A（`v1.3.5`）已完成 `58°` 3D 视角、车标距底 `21%–22%`、正圆车标/罗盘、VSync 丝滑插值及 `[AMAP_CROSS]` 探针验证；**阶段 B 尚未写任何 UI/状态保存代码**，仅在此沉淀清晰规格，供后续用户拍板“进入阶段 B”时直接落地。

### 4.1 目标与范围边界
- **目标**：在复杂立交、高架分叉、高速匝道、隧道口前几百米，将高德 SDK 免费下发的现成实景路口放大图自动展示在导航界面上方，弥补标准公开 SD 底图无 3D 车道级绘制的局限。
- **纳入范围**：仅接入 `AMapNaviListener.showCross(AMapNaviCross)` 与 `hideCross()`（阶段 A 已于 2026-12-28 模拟导航真机实锤个人免费 Key 稳定下发 **`500×320` 像素现成 `Bitmap`**）。
- **明确不做（禁止捆绑）**：
  - **不接入** `showModeCross(AMapModelCross)` 的 `3KB` 二进制 3D 矢量流（`picBuf1` 非常规图片，需额外挂高德原生渲染组件，与单 `TextureMapView` 冲突风险高）；
  - **不重建** `TextureMapView`，**不挂回** `AMapNaviView`，不影响现有 120 FPS 渲染门控、三类限速独立展示与无超速提示音铁律。

### 4.2 数据流与生命周期（`AmapNavSource.kt`）
- 新增只读状态流（例如 `NavCrossImage(id: Long, bitmap: Bitmap)`，`StateFlow<NavCrossImage?>`）：
  - `showCross(cross)`：仅在 `guideActive == true` 且 `cross?.bitmap` 非空、未回收、宽高 `> 0` 时，拷贝安全副本（避免高德 SDK 后续复用或回收原位图，同时遵循 `AMAP-GAP-02` 不手动 `recycle()` SDK 位图）并以递增 `id` 发布；
  - **必须自动清空的时机**：`hideCross()`、偏航重算（`onReCalculateRouteForYaw`）、到达终点（`onArriveDestination` / `onEndEmulatorNavi`）、退出/重启导航（`stop()` / `startGuide()`）；
  - 保留现有零坐标 `[AMAP_CROSS]` 脱敏诊断日志与 `crossProbe` 计数（Debug 模拟器与正式导航共用同一套 `AmapNavSource` → `NavHud` 链路）。

### 4.3 界面排布、显隐门控与交互（`NavHud.kt`）
- **位置与尺寸**：紧贴顶部一体化引导卡（`UnifiedNavGuideCard`）下方，遵循 `DESIGN_SYSTEM.md`（`SlmShapes.lg` `20dp` 外圆角、`slmFloatingCard` 边框/阴影、不堆砌解释文字）；按 `500:320` 比例定高并设安全最大高度上限，确保即便顶部引导卡三层全开（`161dp`）时，浮卡底边与屏幕距底 `21%–22%` 处的车标/罗盘环之间仍留有充足前方道路视野、绝不遮挡车标。
- **自动显隐门控**：
  - 进入总览（`nav.fullView == true`）、偏航横幅（`nav.reroute`）、到达横幅（`nav.arrived`）或横屏高度不足时自动隐藏；
  - 退场动画须遵循 `SlmMotion` + `rememberReducedMotion()`，且像 `CE-017` 一样缓存最后一张非空图片（`renderedCrossImage`）避免收起瞬间闪空塌陷。
- **手动临时收起**：点击浮卡（或右上轻量关闭角标）可手动关闭**当前路口**（按 `id` 标记 `dismissedCrossId`）；过路口触发 `hideCross()` 后自动复位，下一个新路口触发 `showCross` 时正常重新弹出。

### 4.4 验证与交付路径
1. 补齐纯函数单测：显隐门控（总览/偏航/到达/横屏/手动关闭与下一路口复位）、浮卡高度与车标防重叠边界、`AmapNavSource` 生命周期清空；
2. 跑通 `testDebugUnitTest`、`testReleaseUnitTest`、`assembleDebug` 与 16 KB 对齐；
3. 先产出 Debug 预览包在 `AmapEmulatorNavActivity`（模拟导航已证实可稳定触发 `showCross`）真机验收视觉比例、点击收起与过路口自动隐藏时机，经用户满意后再更新热文档并决定是否提交/发版。
