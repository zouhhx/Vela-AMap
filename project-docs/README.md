# Vela AMap 项目文档

> 本目录是 **Vela AMap（全高德正式版 Android 项目）** 的唯一长期知识库，面向后续开发者与新会话。
> 当前版本：`1.3.5`（`versionCode 52`，`applicationId = com.zouhu.speedlimit.amap`，应用名 `Vela AMap`）。
> 最后核对时间：**2026-12-28**（`v1.3.5` 正式版：阶段 A 导航 3D 视角与跟车丝滑度升级——正式默认倾角升至 `58°` + 车标落点下移至距底约 `21%–22%` 释放前方视野、导航车标与指南针环改屏幕朝向 `.setFlat(false)` 保持 100% 正圆、单循环 VSync 帧锁插值替代 `320ms animateCamera` 消除 1 Hz 顿挫与车标抖动、修复长生命周期循环捕获过期倾角/视角高度参数问题，并新增脱敏 `[AMAP_CROSS]` 路口图探针实锤个人 Key 接收 `500×320` 实景图与 `3KB` 3D 路口数据；经用户真机模拟导航验收满意，按 `D-13`/`D-14` 发布独立 Tag `v1.3.5` 与独立 GitHub Release `v1.3.5`，历史版本永久保留）。
> 依据：当前工作区源码 + `git log` + 高德 SDK `11.3.100` 字节码/`.so` 反汇编核查 + 真机实测日志。
> 原则：**源码是实现的最终依据；文档必须与代码同步；编译通过、单测全绿、室内冒烟 ≠ 实车/真实道路可用。**

---

## 1. 项目是什么

**Vela AMap**（原 `Velora AMap`）是 Velora 的独立高德正式版 Android GPS 限速巡航/测速 App（基于百度正式版 `v3.1.1 / 91d5912` 独立物理切出，独立公开 Git 仓库 `https://github.com/zouhhx/Vela-AMap.git`，与百度正式版 `com.zouhu.speedlimit` 共存安装、数据沙盒完全独立）：

- **全高德链路**：彻底移除百度地图/导航/搜索 SDK、RxJava 1.3.8 与 Glide 4.16.0，统一接入高德一体化合包 `navi-3dmap-location-search` `11.3.100`（9/9 个 `arm64-v8a/*.so` 原生 16 KB 对齐）；
- **核心产品聚焦**：延续 Velora Apple 式极简克制设计系统（`DESIGN_SYSTEM.md`），坚持**限速对象三分**、**提示与警示彻底划清**（标红与全屏四边红光闪烁唯一依据活跃测速电子眼或区间测速自身限速）、**无超速提示音**、全局外观模式与夜间防眩目联动；
- **高德版特色能力**：120 FPS 单 `TextureMapView` 小地图展开/收起与拖动滑行、3 档底图快捷切换（极简自定义离线样式 / 高德标准 / 高德导航）、不挂 `AMapNaviView` 的全自绘无头导航视觉（宽幅路况色带 + 已走置灰 + 路口 3D 转向箭头 + 3D 车标指南针环 + 3D 建筑 + 前瞻中心偏移 + 指数缩放耦合总览滑行）、结构化 `AMapLaneInfo` 车道、`AimlessMode` 自由巡航电子狗，以及 MiMo TTS 导航播报。

---

## 2. 当前版本与状态

| 项 | 值 |
|---|---|
| 应用标识 | `applicationId = com.zouhu.speedlimit.amap` / `namespace = com.zouhu.speedlimit` / 应用名 `Vela AMap` |
| 版本 | `versionName "1.3.5"` / `versionCode 52`（最新 Tag / Release：`v1.3.5`；历史 `v1.0.0`、`v1.0.1`、`v1.1.0`、`v1.1.1`、`v1.2.0`、`v1.3.0`、`v1.3.1`、`v1.3.2`、`v1.3.3`、`v1.3.4` 永久保留；`v1.0.0-beta` Release 已由用户删除，Tag 保留） |
| 仓库与基线 | 独立公开仓 `https://github.com/zouhhx/Vela-AMap.git`；`origin/main` 同步至 Tag `v1.3.5`（含 M29 默认 `58°` 视角、距底约 `21%–22%` 落点、正圆车标/罗盘、VSync 帧锁插值与 `[AMAP_CROSS]` 探针）；GitHub Release `v1.3.5` 托管 `Vela-AMap-v1.3.5-public.apk` |
| 跨端工作区隔离 | 工作区三端平级（`Velora-Baidu/`、`Velora-Web/`、`Velora-AMap/` + 根目录 `README.md`）；本仓库任何改动**绝不触碰** `Velora-Baidu/`、`Velora-Web/` 与工作区根 `README.md`（跨端白名单 `CROSS_END_REGISTRY.md` 除外，且仅改 AMap 列） |
| 平台配置 | `compileSdk 36`、`minSdk 26`、`targetSdk 34`、`arm64-v8a` 单 ABI、Java/Kotlin 17 |
| 自动化基线 | `testDebugUnitTest`：**437 total / 435 passed / 2 skipped / 0 failures**；`testReleaseUnitTest`：**426 total / 424 passed / 2 skipped / 0 failures**；`assembleDebug` & `tools/release-apk.ps1`（`debuggable=false` + Release Manifest 边界）全部通过；16 KB 对齐 **9/9 OK** |
| 发行包与密钥策略 | **源码仓铁律**：`local.properties` 永不入库，Git 源码/文档/提交零真实密钥；`app/build.gradle` 仅注入 `amap.api.key` 与 `mimo.api.key`（已彻底切断旧百度凭据读取/注入）；**正式 Release 发行策略**：由 `tools/release-apk.ps1` 产出 `debuggable=false` 正式签名包并按产品决策保留内置高德 + MiMo Key（开箱即用，设置页可覆盖自有 Key）；当前正式版继续沿用既有 keystore（同一 SHA-1，版本迭代无需更换或补录）；若未来主动切换独立 `keystore.properties` 正式签名，须先在高德控制台增补一次新 SHA-1（老用户需卸载重装） |
| 近期真机验收 | 120 FPS 小地图展开/收起与大地图拖动滑行；3 档底图快捷切换与夜间导航 `MAP_TYPE_NAVI_NIGHT`；退出夜间导航冻帧两阶段切回极简自定义（4/4 `ok=true frame=true`）；路线预览双确认遮罩（4/4 冷缓存长途 `complete=true`）与 M13 预览交互/过路费/横滑（2026-12-17）；搜索排序与分类附近召回 `AMAP-SEARCH-01` & 到达播报语料 `AMAP-NAV-05`（2026-12-18）；M14 复合车道 `frontLane` 单分支高亮 `CE-002`（2026-12-20）；M28 导航顶部紧凑引导卡与三层退场防闪塌 `CE-017`（2026-12-26）；M29 默认 `58°` 3D 视角、距底约 `21%–22%` 落点、正圆车标/罗盘与 VSync 帧锁插值（2026-12-28 模拟导航确认）；统一「诊断与日志」页（`AmapDiagActivity`） |
| **待真实道路/实车路测** | 高德自由巡航 `startAimlessMode(3)` 实车电子眼坐标/距离/限速/过滤；真实道路导航 `updateCameraInfo` / `updateIntervalCameraInfo` / `AMapLaneInfo` / 偏航重算 / 3D 行车跟车平滑度 / MiMo TTS 实车与锁屏听感；零百加速实车精度 —— **以上全部为【未验证】**，详见 `BUG_TRACKER.md` §3 |

---

## 3. 技术栈

- **语言与 UI**：Kotlin 2.2.20、Jetpack Compose（BOM `2025.12.00`）、AGP 8.13.2。
- **高德 SDK**：`com.amap.api:navi-3dmap-location-search:11.3.100_3dmap11.3.100_loc11.3.101_sea9.8.1`（集 3D 地图、导航、定位、搜索于一体，原生 16 KB 页对齐；已彻底移除百度 SDK、RxJava 1.3.8、Glide 4.16.0）。
- **基础组件**：OkHttp 4.12、kotlinx.serialization 1.7.3、DataStore Preferences 1.1.1、EncryptedSharedPreferences（`security-crypto:1.0.0`）、小米 MiMo TTS 直连（`MediaPlayer` / `SoundPool`）。
- **离线底图样式**：`app/src/main/assets/map_styles/{velora_light,velora_dark}/style{,_extra}.data`（GeoHUB 导出，面向 SDK 11.3.100+，零网络加载）。
- **说明**：仓库内仍残留少量来自 v3.1.1 的历史百度数据类文件（`data/map/baidu/*`、`provider/baidu/*`，其中 `CoordUtil` 与 `BaiduMappers.haversine` 仍被共用），**运行时主链路仅使用高德（`AppGraph` → `AmapCruiseProvider`、`AmapNavSource`）**。

---

## 4. 开发环境与本地密钥

- Windows + PowerShell；JDK 17；Android SDK（`compileSdk 36`）；一台 `arm64-v8a` 真机（近期测试机：Xiaomi M2012K11AC / Android 13 / 120 Hz）。
- 本地凭据存放在仓库根目录 **`local.properties`（已 `.gitignore`，严禁提交或 `git clean -x` 删除）**：

```properties
amap.api.key=...      # 高德 Android Key，绑定包名 com.zouhu.speedlimit.amap + 本机签名 SHA-1
mimo.api.key=...      # 小米 MiMo TTS Key（可选）
```

- `app/build.gradle` 将 `amap.api.key` 注入 `AndroidManifest` 占位符与 `BuildConfig.AMAP_API_KEY`，`mimo.api.key` 注入 `BuildConfig.MIMO_API_KEY`。
- 运行时凭据可在「设置 → 数据服务与密钥」查看/覆盖/恢复内置（存 `EncryptedSharedPreferences`，页面脱敏展示），同时提供当前包名与签名 SHA-1 一键复制。
- 高德个人实名开发者免费配额参考：基础搜索（`PoiSearchV2` + `Inputtips` 共享）约 **5,000 次/月**（最紧缺，须严守输入防抖）；路径规划/逆地理约 **15 万次/月**；基础地图定位约 **150 万次/月**（实际额度以高德控制台「用量管理」为准）。

---

## 5. 构建、测试与提交前必跑校验

每次修改代码并提交前，必须在高德版仓库根目录执行并汇报以下 3 项：

```powershell
# 1. Debug + Release 双端 JVM 单测 + Debug APK 编译
.\gradlew.bat testDebugUnitTest testReleaseUnitTest assembleDebug --no-daemon

# 2. 16 KB ELF 页大小对齐校验（须全部 arm64-v8a/*.so 为 OK）
python tools\check_16kb_alignment.py app\build\outputs\apk\debug\app-debug.apk

# 3. 确认未误改同工作区其他端（检查 Velora-Baidu/ 干净、未改动 Velora-Web/ 与工作区根目录 README.md）
```

- **发布脚本与不可变发版流程（`D-13` + `D-14`）**：`.\tools\release-apk.ps1`（一键 `testReleaseUnitTest` + `assembleRelease` + `zipalign -P 16` + `apksigner` + `debuggable=false` / Manifest 边界 / 16 KB ELF 校验，自动按 `app/build.gradle` 中的 `versionName` 产出 `Vela-AMap-v<versionName>-public.apk`）。自 `v1.0.0 (42)` 起正式版按语义化版本迭代：Bug 修复递增 PATCH（如 `1.0.1`）、向后兼容小功能递增 MINOR（如 `1.1.0`）、不兼容变更新增 MAJOR（如 `2.0.0`），每版 `versionCode` 固定 `+1`；每次发版先递增 `app/build.gradle` 版本号，提交代码并打对应 Tag `v<versionName>` 后新建独立 GitHub Release（仅写相对上一版的增量说明 + `Full Changelog` 链接 + SHA-256），自 `v1.0.0` 起历史 Release 与 APK 永久保留不覆盖（`v1.0.0-beta` Release 已由用户删除，Tag 保留）。
- **快捷脚本**：`.\test.ps1`、`.\build.ps1` 仍可用；安装调试包 `adb install -r app\build\outputs\apk\debug\app-debug.apk`。
- **单测源码隔离铁律**：生产共享单测（含已迁入 `main` 的 `AmapDiagLoggerTest`）放 `app/src/test/`；凡引用 Debug 专属类（`AmapEmulatorConfig`、`CruiseDemoScenario`、`NavAlertDemoScenario`、`AccelDebugSimulator`）的单测必须放 **`app/src/testDebug/`**，确保 `testReleaseUnitTest` 始终能独立编译通过。

---

## 6. 核心目录与代码入口

- **应用与主界面**：`ui/MainActivity.kt`、`ui/screen/CruiseScreen.kt`、`ui/screen/MapScreen.kt`、`ui/CruiseViewModel.kt`。
- **高德地图与样式**：`data/map/amap/AmapSdk.kt`（隐私合规 + Key 初始化 + `AmapNaviCoordinator` 巡航/导航互斥）、`data/map/amap/AmapMapStyle.kt`（3 档底图解析、离线样式加载与两阶段保护）。
- **高德巡航与映射**：`provider/amap/AmapCruiseProvider.kt`（`AimlessModeListener`）、`provider/amap/AmapMappers.kt`（电子眼/车道/转向纯函数映射）。
- **高德无头导航与视觉**：`data/nav/AmapNavSource.kt`（算路/引导/车道/电子眼/区间/TTS）、`data/nav/AmapNavRouteVisuals.kt`（路况色带/已走置灰/3D 转向箭头/前瞻中心偏移/指数耦合总览插值）、`ui/nav/NavSearchScreen.kt`（搜索 V2 + 路线预览遮罩）、`ui/nav/NavHud.kt`、`domain/engine/NavAlertResolver.kt`。
- **设置、主题与设计系统**：`ui/screen/SettingsActivity.kt`、`SettingsScreen.kt`、`ui/theme/*`、`ui/component/Slm*.kt`（规范见 `DESIGN_SYSTEM.md`）。
- **零百加速**：`feature/accel/*`、`res/raw/accel_*.wav`（继承自 v3.1.1）。
- **Release & Debug 共用诊断工具**（`app/src/main/.../diag/`，设置 → 关于 → 7 连点版本号唤出，`exported="false"`）：
  - `diag/AmapDiagActivity.kt` + `DiagFileProvider` + `diag/AmapDiagLogger.kt`（统一 Compose 诊断与日志页：「日志 / 实时」切换、限容轮转、无原始经纬度脱敏、清空与一键分享报告）。
- **Debug 专属开发者工具**（`app/src/debug/`，Release 完全剔除，全部 `exported="false"`）：
  1. `diag/AmapEmulatorNavActivity.kt` + `AmapEmulatorConfig.kt`（高德真实模拟导航 `NaviType.EMULATOR = 2`）；
  2. `diag/NavAlertDemoActivity.kt` + `NavAlertDemoScenario.kt`（仅反映高德真实导航能力的提醒演示）；
  3. `diag/CruiseDemoActivity.kt` + `CruiseDemoScenario.kt`（仅反映高德真实自由巡航能力的电子眼演示）。
  （以及零百桌面模拟器 `feature/accel/AccelDebugSimulator.kt` 与早期 `probe/ProbeActivity.kt`。）

---

## 7. 本目录文档职责（冷热分离）

### 主目录（现行热文档，新会话按序通读即可掌握全貌）

| 文档 | 只负责 |
|---|---|
| `README.md` | 本文：项目简介、当前状态、技术栈、本地环境/密钥、构建校验命令、目录入口、证据等级与维护规则 |
| `HANDOFF.md` | 交接热快照：一句话现状、事实快照表、室内/实车待验证清单、不可踩坑红线速查、关键入口 |
| `ARCHITECTURE.md` | 高德版真实技术架构：总览、包结构、120 FPS 与渲染模式、底图样式与冻帧遮罩、无头导航视觉与相机、预览遮罩、巡航/搜索/语音数据流 |
| `PRODUCT_REQUIREMENTS.md` | 产品定位、核心功能预期行为、高德版能力边界差异、各模块当前验收态 |
| `DECISIONS_AND_BOUNDARIES.md` | 仓库/安全/设计铁律、已拍板决策（`D-01`～`D-14`）、**高德 SDK `11.3.100` 实证坑点与禁止事项专章** |
| `BUG_TRACKER.md` | SDK/配额硬边界、未定位/已知缺口、按证据等级分层的待室内/待实车验证清单（`AMAP-*` 编号） |
| `IMPLEMENTATION_STATUS.md` | 从 `cc67f66` 起的完整里程碑实施记录（背景 / 改动 / 证据等级） |
| `OPEN_QUESTIONS.md` | 仍未决 / 待实车观察 / 待产品拍板事项 |
| `DESIGN_SYSTEM.md` | 高德仓内自包含设计规范（同步正式版 v3.1.2 规范 + 高德版新增浮层/遮罩细则） |

### `archive/`（冷归档，按需翻查）

| 文档 | 归档内容 |
|---|---|
| `archive/AMAP_SDK_RESEARCH.md` | 2026-12-11 首轮高德 SDK 调研与「方案 A 全高德 vs 方案 B 混用」选型论证（已拍板定案，仅作历史背景参考） |
| `archive/TAKEOVER_LOG.md` | 2026-12-17 ～ 2026-12-19 临时接手期间（`7580edd` 后至 `v1.1.0`）的逐条开发记录（主开发已复核收回并归档，仅作历史备查） |

### 新会话建议阅读顺序

1. `README.md` → 2. `HANDOFF.md` → 3. `DECISIONS_AND_BOUNDARIES.md`（重点看高德 SDK 11.3.100 实证坑点）→ 4. `BUG_TRACKER.md` + `OPEN_QUESTIONS.md` → 5. `ARCHITECTURE.md` / `PRODUCT_REQUIREMENTS.md` / `DESIGN_SYSTEM.md`（改动对应模块前必读）→ 6. `IMPLEMENTATION_STATUS.md`（追溯近期提交演进）。

---

## 8. 统一证据等级与文档维护纪律

### 8.1 证据等级（全文统一）

- **【代码确认】**：当前工作区源码直接可见。
- **【字节码确认】**：通过 `javap` 核查已拉取高德 AAR/JAR `11.3.100` 字节码证实。
- **【单测确认】**：`testDebugUnitTest`（含 `app/src/testDebug`）与 `testReleaseUnitTest` 双端通过。**单测绿 ≠ 真机可用。**
- **【真机确认（室内/模拟）】**：真机装包交互或 Debug 模拟导航/演示页实测通过，并注明日期与现象。
- **【真机确认（实车）】**：真实道路行驶实测通过（相关实车项在明确验收前均为【未验证】）。
- **【未验证】**：尚无对应层级的真机/实车实测证据。
- **【阻塞】**：受高德 SDK 公开 API 缺失、个人配额或实车路况条件限制。
- **【历史】**：前期调研或已被后续提交取代的方案（移入 `archive/`）。

### 8.2 可持续同步规则

1. 每次里程碑提交或真机验收后，同步更新 `HANDOFF.md`（基线/单测数/验证状态）与 `IMPLEMENTATION_STATUS.md`（追加三段式记录）；
2. 新发现的 SDK 坑点或架构红线立即写入 `DECISIONS_AND_BOUNDARIES.md`；新发现或关闭的限制/验证项同步 `BUG_TRACKER.md` / `OPEN_QUESTIONS.md`；
3. 严禁在任何文档、代码或提交信息中写入真实 Key/AK/密码或本机绝对路径；统一使用 `<工作区>/…` 或仓库相对路径。
