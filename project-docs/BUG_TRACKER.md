# BUG_TRACKER.md — 现行已知限制、高德 SDK 硬边界与待验证项

> 基线：`1.0.0-beta`（`versionCode 41`，`main` 基线 `519e5fd`，最新 Tag `v1.0.0-beta / c47d7be`，2026-12-15 更新）。
> 状态口径：✅ 已验证（必注明验证方式：单测 / 室内真机 / 模拟导航 / 实车）；🟡 代码与单测完成、待室内复测或**真实道路实车验证**；⛔ SDK / 配额硬边界（不可按 Bug 处理）；❌ 未修/已知缺口；⏸ 暂缓。

---

## 1. 高德 SDK / 配额硬边界（⛔，不可按 Bug 处理）

| 编号 | 项 | 状态 | 事实与边界 |
|---|---|---|---|
| **AMAP-BND-01** | 自由巡航无车道提示 | ⛔ SDK 硬边界 | `showLaneInfo(AMapLaneInfo)` 依赖已算路逐向导航，`startAimlessMode(3)` 巡航态不会触发；主页巡航无车道属 SDK 边界，非解析漏读。 |
| **AMAP-BND-02** | 巡航与无头导航均无公开红绿灯倒计时回调 | ⛔ SDK 硬边界 | 公开 `AimlessModeListener` 与 `AMapNaviListener` 均不提供多方向红绿灯倒计时回调（高德红绿灯倒计时封装在内置 `AMapNaviDriveView` 或定制协议中）；UI 按“无数据即隐藏”处理，Demo 亦已去除红绿灯伪造。 |
| **AMAP-BND-03** | 自由巡航无稳定常态道路限速与完整区间均速 | ⛔ SDK 硬边界 | `AimlessMode` 仅下发电子眼/交通设施限速，故 `AmapCruiseProvider` 严格令 `RoadData.speedLimit = null`，不以电子眼限速冒充道路限速；区间测速仅在导航态由 `updateIntervalCameraInfo` 原生提供。 |
| **AMAP-BND-04** | 个人搜索配额仅 5,000 次/月 | ⛔ 平台配额边界 | `PoiSearchV2` 与 `Inputtips` 共享个人月配额；已通过 `450ms` 防抖 + `≥2` 字触发保护配额，联调期间切勿高频刷搜。 |
| **AMAP-BND-05** | 跨模式切回自定义样式须两阶段等待 | ⛔ C++ 引擎边界 | 高德 SDK `11.3.100` 跨 `(mode, time)` 切回自定义样式必须先切 `mapType` 稳定 `180ms` 再写自定义字节；现通过同步冻帧遮罩 + 淡出完全隐藏中间态（总过渡约 `250ms` + `140ms` 淡出）。 |
| **AMAP-BND-06** | 仓库残留未使用的历史百度源码 | ℹ️ 已知工程事实 | `data/map/baidu/*`（仅 `CoordUtil`、`BaiduMappers.haversine` 仍被共用）与 `provider/baidu/*` 暂未物理删除，但运行时 `AppGraph` 仅走 `AmapCruiseProvider`，且 `app/build.gradle` 零百度 SDK 依赖（由 `AmapSdkDependencyTest` 守护）。 |

---

## 2. 已知缺口 / 未定位问题

| 编号 | 项 | 状态 | 说明 |
|---|---|---|---|
| **AMAP-GAP-01** | 导航态常态道路限速字段来源待实车确认 | 🟡 待实车 | `AmapNavSource` 当前从 `NaviInfo` 提取导航态限速/电子眼与 `updateIntervalCameraInfo` 区间状态；真实道路下常态道路限速的下发覆盖率与稳定性【未验证】。 |
| **AMAP-GAP-02** | 正式版（Release）未开放 7 连点诊断入口 | ℹ️ 暂保持 Debug 专属 | 当前 `v1.0.0-beta` 发布包为 debug-keystore 签名的 Debug 构型（7 连点版本号可唤出 4 项开发者工具），`AmapDiagActivity` 与 `AmapEmulatorNavActivity` 位于 `app/src/debug/`；转正 `v1.0.0` 切 Release 构建前，需按 `OPEN_QUESTIONS.md`（`AQ-04`）决定将 `AmapDiagActivity` 迁入 `main` 并隔离 `ProbeActivity`。 |

---

## 3. 待验证清单（严格区分室内真机 vs 真实道路实车）

> **原则**：室内冒烟 / 模拟导航 ≠ 真实道路可用。以下各项未获对应层级实测证据前，一律不得标为已验收。

### 3.1 待室内真机 / 模拟导航复测（P0，【未验证】）

| 编号 | 项 | 当前状态 | 待验证内容 |
|---|---|---|---|
| **AMAP-NAV-01** | 进导航静止初始朝向与白箭头方向（`51256d0`） | 🟡 单测通过 / 室内【未验证】 | 原地 `0 km/h` 进导航，相机与 3D 车标立刻朝向规划路线切线方向（不被 GPS `0°`/漂移带偏），宽幅路况色带白箭头朝行驶前方。 |
| **AMAP-NAV-02** | 导航「总览 ↔ 跟随 / 回正」与 3D 前瞻偏移（`51256d0`） | 🟡 单测通过 / 室内【未验证】 | `520ms` 指数缩放耦合滑行是否丝滑、无乱甩、无中途整屏空白；低/自动/高视角下车标稳定在屏幕下方 ~70% 且不被底部 ETA 卡片遮挡；单指拖图后浮现「回正」与 6s 自动回正正常。 |
| **AMAP-NAV-03** | 精简语音中途连播 & 结构化车道高亮（`e52e549`） | 🟡 单测通过 / 模拟导航【未验证】 | 通过 `AmapEmulatorNavActivity` 跑完多路口路线：精简语音跨多节点连续播报不被 1 Hz 距离刷新取消；高德原生语音无双播；`AMapLaneInfo` 推荐车道高亮稳定显示、不被废弃三参回调清空；路口 3D 转向箭头（`NavigateArrow`）与已走路线置灰（`setEraseTexture`）正常。 |
| **AMAP-MAP-01** | 深色模式退出导航 & 快捷菜单跨模式切换（`7fe4efd`） | ✅ 浅色夜间退出 4/4 已室内真机确认 / 🟡 深色模式与快捷菜单【未验证】 | 全局深色模式下退出导航（`velora:6 → velora_dark`）以及 `MapChrome` 右下角从「高德导航 / 高德标准(夜间)」切回「极简自定义」均稳定生效且无高德标准底图闪现。 |
| **AMAP-MAP-02** | 冷启动小地图首显与同城短途预览（`30b6e5e` + `7fe4efd`） | ✅ 长途 4/4 已室内真机确认 / 🟡 冷启动速度与短途预览【未验证】 | 冷启动首屏小地图不再被边缘截图阻塞、快速平滑呈现；5 km 内短途路线预览在 ~0.5s 内掀开且切换「推荐 ↔ 省钱」卡片、切换子 POI 芯片无异常。 |

### 3.2 待真实道路 / 实车路测（P1，当前无车，长期【未验证】）

| 编号 | 项 | 当前状态 | 待验证内容 |
|---|---|---|---|
| **AMAP-CRUISE-01** | 自由巡航电子狗（`startAimlessMode(3)`）实车表现 | 🟡 单测通过 / 实车【未验证】 | 真实道路移动时电子眼坐标打点、距离递减、`limitSpeed` 数值、非测速设施过滤、`STALE_CAMERA_MS = 18s` 过点过期、以及仅依电子眼自身限速触发的标红与全屏四边红光闪烁。 |
| **AMAP-NAV-04** | 真实道路导航引导、电子眼与区间测速 | 🟡 单测通过 / 实车【未验证】 | 真实道路 `onNaviInfoUpdate`、`updateCameraInfo`（固定/流动测速）、`updateIntervalCameraInfo`（区间进出状态与均速圆盘）、偏航重算、实车 GPS 下 3D 车标跟车平滑度与 3D 建筑流畅度。 |
| **AMAP-TTS-01** | MiMo TTS 实车与锁屏/后台连续播报 | 🟡 代码完成 / 实车【未验证】 | 实车环境、切后台、锁屏与车载蓝牙连接下的播报延迟、抢占打断与退出导航即时停播。 |
| **AMAP-ACCEL-01** | 零百加速实车验证（继承自 v3.1.1） | 🟡 模拟验收 / 实车【未验证】 | 实车 1 Hz 0–100 精度、`12 km/h` 松油门/动能回收终点容差、实车振动误触率与蓝牙播报。 |

---

## 4. 已修复并已室内真机确认记录（摘要）

| 编号 | 问题 | 修复与验证方式 |
|---|---|---|
| **AMAP-FIX-01** | 小地图展开/收起与大地图拖动卡顿 | ✅ `68dbdc1` 统一 `16.8f` 缩放 + 零 Offscreen `MapFeatherCurtains` + 离布局常驻 + 事件驱动 `RENDERMODE_CONTINUOUSLY`，室内真机确认 120 FPS 丝滑。 |
| **AMAP-FIX-02** | 夜间自定义导航刺眼白路与日间光照白楼 | ✅ `30b6e5e` 夜间导航（`navActive && darkMap`）直切内置 `MAP_TYPE_NAVI_NIGHT`，室内真机确认清晰不刺眼。 |
| **AMAP-FIX-03** | 退出夜间导航闪现高德标准底图 / 单阶段退化 | ✅ `7fe4efd` 恢复两阶段保护 + 同步抓 `TextureView` 冻帧遮罩 + `FadeOutSpec` 淡出，2026-12-13 室内真机 4/4 `twoPhase ok=true frame=true` 确认零闪现、稳定切回 `velora_light`。 |
| **AMAP-FIX-04** | 路线预览页地图分块逐批加载 & 冷缓存长途半屏露馅 | ✅ `7fe4efd` `NavSearchScreen` 中性遮罩 + `MapScreen` `moveCamera` 直跳 + 连续渲染 + 连续 2 次 `status == 1` 确认（3.2s 兜底），2026-12-13 室内真机 4/4 冷缓存跨省（昆山南/徐州站/武汉/郑州）全部 `complete=true` 一次性呈现。 |
