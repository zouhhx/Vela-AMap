# NEW_AGENT_AUDIT.md — 新接手 Agent 的独立审查报告

- 审计日期：2026-11-14
- 审计对象：旧 Agent 的 6 份交接文件 + `PROJECT_STATUS.md`、`HANDOVER.md`、`docs/` 历史文档 + 当前 main 代码 + git 记录 + 真机日志
- 审计原则：不把旧 Agent 的结论当事实；区分「代码存在」「代码已改」「真机已验证」；区分「用户明确要求」「旧 Agent 技术判断」「未确认建议」
- 约束：本文件只做审查与记录，**未修改任何业务代码**

> **2026-11-14 20:39 二次核查更新**：红绿灯根因已通过「百度控制台 + 电脑直连 API」复现确认——`probe_lamp` 报 `not found service_id` 是因为账号下**没有创建鹰眼轨迹服务**；同一 AK 的 `static_lamp_search` 与 `dynamic_lamp_search` 可正常返回多方向灯态。车道仍阻塞（HTTP `lane_info=0`、WS 无 `lane_arrow`）。详见文末 §13。

---

## 0. 结论摘要（先看这里）

1. **代码基线是真实的、可构建的**：`main` = `6c9b02b`，APK 2.3.7 / versionCode 20，`dist/Velora-preview-debug.apk` 与 `app/build/outputs/apk/debug/app-debug.apk` 哈希一致；Android 单测 83 项（2 项联网 live skipped，0 失败），backend 166 项 0 失败。
2. **交接文件不是完整事实**：至少 5 处关键结论与代码/日志不符或过度乐观，最严重的是「lamp entity 对齐已修红绿灯」——`6c9b02b` 实际只改了 debug 诊断工具，主 App 的 lamp 路径没有变化；最新 18:59 路测日志仍然 `status=5`。
3. **红绿灯不是「待复测」，而是仍未打通**：百度官方文档定义 status=5 为「上传轨迹点失败」，message 为 `add point fail, not found service_id`；这不是 entity 对齐能解决的问题，根因在百度侧的服务绑定/AK 权限，需要控制台核实 + 工单。
4. **区间测速只有 UI，没有运行时状态机**：`IntervalEngine.advance()` 在生产代码中没有任何调用者，两个 Provider 都不写 `RoadData.interval`；区间电子眼会显示「进入区间测速 0米」并且永远不会进入/结束。旧 BUG_TRACKER 没有记录这个缺陷。
5. **「无电子眼时超速不标红」与用户原话冲突**：代码与单测选择「无电子眼 → NORMAL，永不标红」；但 `PRODUCT_REQUIREMENTS.md` 记录的是「只标红、不闪」，用户 msg43 也明确说「只要标红就好了」。这是需求冲突，必须由用户裁决，不能默认代码正确。
6. **导航闪退仍无定性证据**：项目里没有导航 crash 栈/tombstone；`build/crash.log` 是 11-10 的小米 QQ logcat，与本 App 无关。`crash.log` 处理器存在，但没有回传过导航崩溃日志。
7. **11-13 的交叉复核报告已找到并读取**（`<home>\.qoder\tmp\D--1\attachments\...\a9e76348-...txt`）：其中基于 Navi SDK 9.0.2 字节码明确**撤回了「必须等 TO_NAVI」的风险**，并确认 SUCCESS 足以作为启动条件；同时确认 fit 的最小修复方向。该报告不在项目仓库内，属于易丢失证据。

---

## 1. 工作区与仓库定位审查（用户特别要求）

### 1.1 实际检查了什么

| 检查项 | 命令/方式 | 结果 |
|---|---|---|
| git 仓库根 | `git rev-parse --show-toplevel` | `<workspace>` |
| 当前分支 | `git branch -vv` | `* main`，HEAD `6c9b02b` |
| 工作区状态 | `git status --porcelain=v1` | 仅文档变更：`M HANDOFF.md`；`?? BUG_TRACKER.md`、`DECISIONS_AND_BOUNDARIES.md`、`DEVELOPMENT_HISTORY.md`、`OPEN_QUESTIONS.md`、`PRODUCT_REQUIREMENTS.md`、`docs/NAV_ISSUES_ANALYSIS_2026-11-13.md`。**没有任何业务源码改动** |
| worktree 列表 | `git worktree list --porcelain` | 2 个：`<workspace>`（main）与 `<workspace>-navi`（feature/navi-phase0, `01a1bb6`） |
| navi 成果是否并入 main | `git merge-base --is-ancestor 01a1bb6 main` | 是；`git log main..01a1bb6` = 0 条，`01a1bb6..main` = 16 条 |
| navi 工作区 | `git status`（在 navi 内） | 干净，0 改动 |
| remote / stash / tags | `git remote -v`、`git stash list`、`git tag -l` | **无 remote**、无 stash；标签 `frontend-baseline-2.3.4`、`frontend-baseline-nav-ui` |
| 提交历史 | `git log --oneline -30` | 19 个 commit，最早 `0a98b29`（2026-11-12 13:37 baseline），**11-12 之前的细粒度历史不在 git 中** |
| 版本 | `app/build.gradle` | versionName 2.3.7 / versionCode 20 / compileSdk 34 / minSdk 26 / targetSdk 34 |
| APK | `apksigner verify --print-certs` | 签名 SHA1 `BB:27:23:23:0A:06:55:5D:F9:51:2F:D4:F2:FE:07:26:CC:9F:D1:5E`，与交接一致 |
| APK 与构建产物 | `md5sum` | `dist/Velora-preview-debug.apk` 与 `app/build/outputs/apk/debug/app-debug.apk` 完全一致 |
| 旧项目 | `<workspace>/SpeedMeter` 的 git/源码 | 独立仓库，HEAD `5ddd4d2`；**22 项未提交改动 + 4 个未跟踪文件**（11-08 的 UI 改造）；含 `SpeedEngine`/`SpeedEngineHub`/`ZeroHundredSession`/`PerformanceCalculator` 等加速/零百算法 |
| 备份 | `<workspace>` 根目录 | `SpeedLimitMeter-before-backend-20261110-122319.zip`（含 manifest/sha256）；`dist/` 下有 2.0.2–2.3.7 多个 APK/ZIP |

### 1.2 确认的事实

- **唯一在研主目录**：`<workspace>`（main）。这一点与交接一致。
- `<workspace>-navi` 是同一仓库的 linked worktree，HEAD 是 main 的祖先，**没有未合并成果**；当前工作区干净。它确实是冗余沙箱，但**不要删除/移动**（保留历史，且删除前需用户确认）。
- `<workspace>\SpeedMeter` 是独立旧项目；Velora 源码中没有任何 `com.zouhu.speed` 引用（grep 验证），**没有复用代码**。它的零百/加速算法可作为未来参考，但不是 Velora 的运行时依赖。
- 仓库**没有 remote**，所有提交只在本机；`dist/` 与 `local.properties`、`backend/.env` 均被 gitignore；git 历史中检索不到三个 AK/Key 明文（`git log -S` 为空）。
- 备份 zip 是 11-10 的旧基线，**不包含 11-11 之后的前端重建和导航代码**；`dist/` 里的 APK/ZIP 是唯一的后期产物备份。

### 1.3 无法确认/需要注意的点

- **没有连接真机**：`adb devices` 为空，无法在本轮复核任何真机行为、无法拉取设备上的 `crash.log` / `nav-trace.log` / `horizon-diag.log`。
- **无法确认用户每次路测安装的是哪个构建**：诊断日志没有版本号/构建号戳；17:30 的日志甚至是旧格式（无 status 字段），18:59 的日志才是新格式。因此「某次路测对应某个 commit」只能推断，不能证明。
- **`wss://api.map.baidu.com/websocket` 的来源不明**：`docs/BAIDU_PROTOCOL.md` 明确写「公开文档未给出，不得编造」，但代码使用了该地址且真机 auth 成功。该地址从何而来（百度示例/控制台/抓包）没有文档记录。
- **未提交的文档有丢失风险**：6 份交接文件 + NAV_ISSUES 都是 untracked（HANDOFF.md 是 modified），没有 commit、没有 remote。若磁盘损坏，历史记录会丢。

### 1.4 工作区结论

```
在研：<workspace> (main, 6c9b02b)   ← 唯一开发位置
冗余：<workspace>-navi (feature/navi-phase0, 01a1bb6, 已并入 main, 干净)
历史：<workspace>\SpeedMeter (独立仓库, 5ddd4d2, 有未提交 UI 改动, 仅参考)
备份：<workspace>-before-backend-20261110-122319.zip（旧基线）
产物：<workspace>\dist\Velora-preview-debug.apk（2.3.7/20, 与 HEAD 构建一致）
```

---

## 2. 项目理解摘要（我实际读到的项目）

- **产品**：Velora，独立 Android GPS 限速巡航测速仪，包名 `com.zouhu.speedlimit`；核心是「当前/面前」的车道、电子眼、当前道路限速，不做「下一段路/远处拓扑」。
- **技术栈**：Kotlin 2.2.20 + Jetpack Compose（BOM 2024.06.00）+ 百度 Map-Navi 9.0.2 / Search 9.0.0；compileSdk 34 / minSdk 26 / targetSdk 34；arm64-v8a 单 ABI；debug sideload，不用 AAB。
- **数据源**：单源百度。HTTP 小客车巡航（电子眼 + 点状限速） + 超视距 WebSocket（道路级限速/车道/红绿灯） + lamp WebAPI（红绿灯倒计时）；手机直连，不走网关（`AppGraph` 已是 direct-only）。
- **三种界面**：巡航主页（冻结保护）、展开地图（搜索/路线预览/导航 HUD）、设置页。
- **当前方向**：先把巡航的红绿灯/车道闭环，再修导航闪退；之后才是导航真实路测、Phase3/4。
- **保护项**：主页沉浸地图（¼ 快照模糊 + 双蒙版 + 层内 DstOut）、共享元素缩放、120fps、三胶囊动画、zoom 连续（竖 16.604/横 18）、安全红线显示逻辑。

---

## 3. 交接文档清单与权威性分级

| 文档 | 日期 | 权威性 | 主要问题 |
|---|---|---|---|
| `HANDOFF.md`（新，工作区 modified） | 11-14 | 中 | 大部分准确；但 B17/E4、D1、crash.log、B3 等有错误/过度乐观 |
| `BUG_TRACKER.md` | 11-14 | 中低 | D1 与代码不符；B17/E4 结论错误；缺区间测速等新问题 |
| `PRODUCT_REQUIREMENTS.md` | 11-14 | 中高 | 需求归纳大体准确；但「无电子眼只标红」与代码/单测冲突，未标注 |
| `DECISIONS_AND_BOUNDARIES.md` | 11-14 | 中高 | 决策记录大体可信；部分「已修」判断需降级为未验证 |
| `DEVELOPMENT_HISTORY.md` | 11-14 | 中 | 时间线可信；但 11-12 之前的 git 细节不在仓库，属于「摘要」而非「记录」 |
| `OPEN_QUESTIONS.md` | 11-14 | 中 | 技术待确认项基本覆盖；**丢掉了 11-08 的合规/授权问题（个人非商用、数据转发、商用展示许可）** |
| `PROJECT_STATUS.md`（旧，11-10） | 11-10 | **过期** | 仍写「无地图」「未知限速必须显式呈现」；与当前产品相反 |
| `HANDOVER.md`（11-12） | 11-12 | **过期** | 写「本目录不是 git 仓库」；当前已是 git；测试数 49→83、APK 9.92MB→126MB |
| `docs/ANDROID_ARCHITECTURE.md`（11-09） | 11-09 | **过期** | 仍写 SimulationProvider 默认、无地图 SDK、显式「限速未知」 |
| `docs/OPEN_QUESTIONS.md`（11-08） | 11-08 | **仍有价值** | 百度/高德合规、计费、数据转发、商用展示许可等问题，新 OPEN_QUESTIONS 没有继承 |
| `docs/NAV_ISSUES_ANALYSIS_2026-11-13.md` | 11-13 | 中 | 分析框架有价值；但若干代码事实已被后续 commit 改掉（alpha、cityLimit、animateMapStatus） |

**结论**：当前没有一份「唯一权威」的项目状态文档；旧文档混放会误导新 Agent。本轮新建的 `PROJECT_STATUS.md` 应以「当前真实状态」为准，并明确废弃文档。

---

## 4. 功能存在性核查（交接声称 vs 代码事实）

| # | 交接声称 | 代码证据 | 判定 |
|---|---|---|---|
| 1 | 主页沉浸地图：¼ 快照模糊 + 双蒙版 + DstOut | `MapScreen.kt:167-285`（snapshot、blur、双蒙版）；`CruiseScreen.kt:276-285`（DstOut） | **存在**；用户曾确认「确实好了」（msg91） |
| 2 | zoom 连续方案 A（竖 16.604/横 18） | `MapScreen.kt:110-116, 456-505` | **存在**；用户确认比例合适（msg99/100） |
| 3 | 三胶囊（车道/电子眼/红绿灯） | `CruiseScreen.kt:568-585`；`LaneGuide/CameraCapsule/TrafficLightCapsule` | **存在**；车道/红绿灯数据未打通 |
| 4 | 电子眼 HTTP 直连 | `BaiduCruiseApi.kt`（ext_info=20, ret_coordtype=gcj02）；`BaiduCruiseProvider.kt` | **存在**；真机未复验 |
| 5 | 当前道路限速（horizon link） | `BaiduHorizonProvider.kt:325-359`；日志 `[LINKS] withLimit=114` | **数据链路存在**；仪表显示未复验 |
| 6 | 巡航车道（车信 lane_arrow） | `BaiduHorizonProvider.kt:432-443`；`HorizonProtocol.laneList` | **UI/解析存在**；WS 不下发，**阻塞** |
| 7 | 巡航红绿灯（lamp + WS fallback） | `LampProbeClient.kt`；`BaiduHorizonProvider.kt:113-141, 350` | **代码存在**；lamp `status=5`，**阻塞** |
| 8 | 区间测速三段 UI + 平均圆盘 | `CruiseScreen.kt:520-560`；`IntervalAvgCircle` | **UI 存在**；**运行时状态机未接线**（见 §7.1） |
| 9 | 地图点击展开 / 静态图 / 搜索框 | `CruiseScreen.kt:329`；`MapScreen.kt`；`MapChrome` | **存在** |
| 10 | 导航搜索（全国 Sug + cityLimit(false)） | `NavSearchScreen.kt:123, 183-186` | **存在**；未真机复验 |
| 11 | 路线预览 + 多路线卡片 + fit | `NavSearchScreen.kt:240-290`；`MapScreen.kt:576-614` | **存在**；fit 仍有风险（见 §7.2） |
| 12 | 真实导航 B 方案（ADD_MAP=false + 自研 HUD） | `BaiduNavSource.kt:300-404`；`NavHud.kt` | **代码存在**；点击开始闪退未修 |
| 13 | 导航态车道/红绿灯/电子眼/Lane mapper | `BaiduNavSource.kt:434-531`；`LaneDrawableMapper` | **存在**；模拟导航不给逐灯/电子眼，真车未验 |
| 14 | MiMo TTS 直连 + 设置开关 | `TtsPlayer.kt`；`CruiseScreen.kt:464-473`；`build.gradle` BuildConfig | **存在**；未真机听感验证 |
| 15 | backend 网关（HTTP/SSE/TTS 代理） | `backend/src/*`；`npm test` 166 通过 | **存在且测试通过**；**App 已 direct-only，网关不在活动路径** |
| 16 | Phase3（HD/车道级）/ Phase4（硬化/发布） | 无对应代码 | **未开始** |

---

## 5. Bug 状态核查（逐条，按交接编号）

> 状态口径：`已确认` = 代码+证据支持；`未验证` = 代码改过但无真机复验；`阻塞` = 外部数据/权限；`错误` = 交接结论与代码/日志不符。

### 5.1 早期 SpeedMeter（A 组）

| # | 交接状态 | 审计判定 | 说明 |
|---|---|---|---|
| A1-A3 | 已修/已验证 | 无法复核 | 属于旧项目 `<workspace>\SpeedMeter`，其工作区有 22 项未提交改动；本轮不修改、不验证 |
| A4 | 非 bug | 合理 | SpeedEngine 的 1Hz 外推行为，旧开发者已解释 |
| A5 | 已修 | 无法复核 | 同上 |

### 5.2 巡航/地图（B 组）

| # | 交接状态 | 审计判定 | 证据/说明 |
|---|---|---|---|
| B1 区间圆盘不缩表盘 | 已验证 | 代码存在，未复验 | `CruiseScreen.kt` 的 `avgGap` 动画；无设备 |
| B2 表盘弧 45/270 | 已验证 | **代码确认** | `SpeedGauge.kt:67-78` |
| B3 权限闪退 | 未验证 | **文档自相矛盾** | `BUG_TRACKER` 标 🔧U；`PROJECT_STATUS.md`（旧）却写「崩溃修复（真机验证）」；代码有 Looper/FGS try-catch 等处理，但无复验记录 |
| B4 点地图进入 | 已验证 | **代码确认** | `CruiseScreen.kt:329` clickable；无单独按钮 |
| B5 去掉「限速未知」 | 已验证 | **代码确认** | `LimitSign` 仅在 `limit != null` 时绘制 |
| B6 沉浸模糊 | 已验证 | 代码+用户确认 | msg91「确实好了」；不要动 |
| B7 无框无阴影 | 已验证 | 代码层无框/阴影；视觉需真机 | 保护项 |
| B8/B9 横屏/主题/低级元素 | 已验证 | 代码层基本符合；需真机 | 保护项 |
| B10 胶囊生硬 | 已验证 | 代码有统一 slide/fade | 需真机观感 |
| B11 120fps | 已验证 | 有高刷请求 + ¼ 模糊；用户接受首帧掉帧 | 需真机帧率 |
| B12 zoom 割裂 | 已验证 | 方案 A 代码在；用户确认 | 保护项 |
| B13 预览比例尺异常 | 未验证 | **未验证，且修复不彻底** | 见 §7.2：fit 仍在 `AndroidView.update` 副作用里；`setMapStatus` 返回值被忽略；无离群点过滤 |
| B14 小地图跟随 | 未验证 | 代码存在（position-keyed recenter） | `MapScreen.kt:497-505`；无真机复验 |
| B15 巡航限速回归 | 未验证 | 代码/日志支持已恢复 | `SettingsRepository.directAk` 默认 `HORIZON_AK`；日志 `[LINKS] withLimit=114`；但仪表显示无复验 |
| B16 巡航车道不显示 | 阻塞 | **确认阻塞** | 17:30/18:59 日志均无 `[LANES]`；WS 不下发 lane_arrow |
| B17 巡航红绿灯不显示 | 阻塞/未验证 | **错误：仍未打通** | 最新 18:59 日志仍 `status=5 add point fail, not found service_id`；`6c9b02b` 只改诊断工具，主 App 无变化（见 §6.1） |
| B18 胶囊侵占速度计 | 已验证 | 布局调整在；需真机 | 保护项 |

### 5.3 导航（C 组）

| # | 交接状态 | 审计判定 | 证据/说明 |
|---|---|---|---|
| C1 点击开始导航闪退 | 未修 | **未修，且无定性证据** | 11-13 交叉复核报告依据 Navi SDK 9.0.2 字节码确认：`MSG_NAVI_ROUTE_PLAN_SUCCESS` 后 SDK 紧接着发 TO_NAVI，**SUCCESS 足以作为启动条件，不应把 TO_NAVI 做成硬门控**（旧 Agent 已撤回该风险）。当前真正的高风险是：搜索页第二个 TextureMapView 销毁与 guide 启动并发、guide 可见性、真实导航 + `ADD_MAP=false` 未验证；项目内无 crash 栈/tombstone |
| C2 进导航自动跑仿真 | 未验证 | 代码已改 | `demo` 默认 false；`NavHud` 仅在 navActive/demo 显示；无真机复验 |
| C3 只能搜本城市/无 GPS 不可搜 | 未验证 | **代码已改** | `cityLimit(false)` + 全国 Sug（`city="全国"`）+ 无 GPS 提示；但算路仍要求 GPS fix |
| C4 双地图并发 | 未验证 | 部分缓解 | 关搜索页后 `delay(320)` 再 startGuide；搜索页仍会创建第二个 TextureMapView；未真机复验 |
| C5 导航态车道仅 drawable | 未验证 | 代码存在 | `LaneDrawableMapper` 启发式；G0 确认无结构化方向；真车未验 |
| C6 navi 内存未全释放 | 未验证 | 代码有 `onDestroy(false)` | 长期会话/发热未监控 |
| C7 导航页层级复杂 | 未验证 | 代码已整合进地图页 | `NavScreen.kt` 已删除；搜索/HUD 在 `CruiseScreen` 内 |

### 5.4 红绿灯逻辑（D 组）

| # | 交接状态 | 审计判定 | 说明 |
|---|---|---|---|
| D1 黄闪全暗 | 未修 | **错误：代码已处理** | `TrafficLightCapsule.kt:72,97-103` 对 `FLASHING_YELLOW` 点亮黄灯并做 alpha 闪烁；该文件自 baseline `0a98b29` 起就是这样，没有「修复 commit」 |
| D2 countdown/period 不同步 | 部分缓解 | **代码已按 period 推进** | `TrafficLightResolver.kt:21-40`；单测 `TrafficLightResolverTest` 覆盖 |
| D3 相位耗尽提前隐藏 | 部分缓解 | 代码按 period 推进；stale 后 null | 需真车验证 |
| D4 首相位 UNKNOWN 整体 null | 部分缓解 | `horizonTrafficLightPhases` 保留 UNKNOWN 作为锚点；有单相 fallback | 需真车验证 |
| D5 时钟 skew | 部分缓解 | `lightClockSkewMs` + `localTrafficLightTimestampMs`；有单测 | 需真车验证 |
| D6 多方向灯默认直行 | 未修 | **确认存在，且是产品级问题** | lamp 明确优先 `flow=="11"`（直行），WS 优先 `onRoute`/直行；`TrafficLightCapsule` 不显示方向。用户在 msg135 的场景就是左转等灯，此时会显示直行灯 |

### 5.5 工程/配置（E 组）

| # | 交接状态 | 审计判定 | 说明 |
|---|---|---|---|
| E1 探针劫持 launcher | 已验证 | **代码确认** | `AndroidManifest.xml` launcher 是 MainActivity；ProbeActivity 仅 debug + adb |
| E2 超视距误用导航 AK | 已验证 | **代码确认** | `build.gradle` 分开 `baidu.map.ak` / `horizon.ak`；`AppGraph` 用 HORIZON_AK |
| E3 bd09/gcj02 距离 | 未验证 | 代码分层正确 | horizon 用 bd09（`CoordUtil.wgs84ToBd09`）；HTTP 请求 `ret_coordtype=gcj02` 并用 gcj02；需真车 |
| E4 lamp entity 与 WS 不一致 | 未验证 | **错误：`6c9b02b` 没有改主 App** | `git show 6c9b02b` 只改 `HorizonDiagActivity.kt` + 加一行日志；`BaiduHorizonProvider` 的 lamp 一直用同一个 `entityId` |
| E5 fit 读 AtomicBoolean | 未验证 | 部分修复 | 现在有 `firstFrame` Compose state + `setMapStatus`，但仍在 `update` 副作用里，且忽略返回值（见 §7.2） |

---

## 6. 交接资料的主要错误与矛盾（重点）

### 6.1 最严重：B17/E4「entity 对齐已修红绿灯」不成立

- `git show 6c9b02b` 的实际 diff：
  - `HorizonDiagActivity.kt`：把 diag 的 WS entity 与 lamp entity 统一为 `"diag-" + UUID`。
  - `BaiduHorizonProvider.kt`：只新增一行 `Log.i("lamp status=...")`。
- 主 App 的 `BaiduHorizonProvider` 在 `6c9b02b` 之前就已经把 `entityId` 同时传给 `BaiduHorizonClient` 和 `LampProbeClient`（当前代码 `LampProbeClient(ak, entityId)`），**所以主 App 的 entity 本来就是一致的**；该 commit 不可能改变主 App 的红绿灯行为。
- 最新 18:59 日志（格式含 `status`，属于 `a027152` 之后的构建；**日志无版本戳，不能百分百证明它包含 18:05 的 `6c9b02b`**，但即使包含也仍是 `status=5`）仍然每 2 秒 `status=5 msg=add point fail, not found service_id`，没有任何 `status=0` 或 `[LIGHTS]`。更关键的是：主 App 的 lamp 路径在 `6c9b02b` 前后没有变化（见上一条），所以这个 commit 不可能改变主 App 的行为。
- 百度官方文档：`status=5` = 「上传轨迹点失败」；lamp 服务内部依赖 service_id。`message` 直接说 `not found service_id`。这更像 **AK/服务未绑定到 lamp 的 service 空间**，而不是 entity 名字。
- 结论：**B17 仍是未打通；旧交接的根因判断没有证据支持，且被最新日志反证。** 继续改 entity/代码是浪费时间，应先核实百度控制台/工单。

### 6.2 D1「黄闪全暗」与代码不符

`TrafficLightCapsule.kt` 从 baseline 起就：
- `FLASHING_YELLOW` 时点亮黄灯（`lit = state == YELLOW || FLASHING_YELLOW`）；
- 整颗胶囊做 alpha 闪烁；
- 黄闪时不显示倒计时。

所以 D1 不是「未修」，而是「当前代码没有这个 bug」。BUG_TRACKER 该行应作废或改为「历史版本问题，当前代码已不存在」。

### 6.3 「crash.log 已可定性」没有证据

- `MainActivity.installCrashLog()` 与 `NavTrace.init()` 都会写设备文件，但项目仓库里**没有**导航崩溃日志。
- `build/crash.log` 是 11-10 的 logcat，内容是 QQ/微信进程异常，与本 App 无关。
- 没有 Java stack、没有 tombstone、没有 `adb logcat -b crash` 记录。
- 结论：C1 根因**未定性**；交接的「已可定性」应改为「已有采集手段，但尚无数据」。

### 6.4 B3 的两种说法矛盾

- `BUG_TRACKER.md`：B3 🔧U，「改过但未见明确复验」。
- `PROJECT_STATUS.md`（11-10）：已完成「崩溃修复（真机验证）」。
- 两者必有一错；结合用户 msg78 当时仍闪退，B3 至少不是「已确认修复」。本轮无法验证（无设备）。

### 6.5 「后端 remote 可选」不成立

- `AppGraph.kt:44-48` 明确 direct-only，`settings` 只 collect `directAk`，从不调用 `useRemote`。
- 设置页只暴露「巡航 AK」，没有网关地址/token 输入。
- `useRemote()` 是死代码（没有 UI 能到达）。
- 所以 `HANDOFF_TO_BACKEND.md` 说「网关为可选 remote 模式」与当前代码不符；backend 目前只是**保留的测试资产/未来方案**，不在活动数据路径。

### 6.6 过期文档与当前产品相反

- `PROJECT_STATUS.md`（11-10）：「无地图」「未知限速必须显式呈现」——当前已有真实地图，且明确删除「限速未知」文案。
- `docs/ANDROID_ARCHITECTURE.md`（11-09）：「SimulationProvider 默认」「无地图 SDK」「显式限速未知」——全部过期。
- `HANDOVER.md`（11-12）：「本目录不是 git 仓库」——11-12 13:37 已 git init；测试数/APK 大小也已过时。
- `docs/NAV_ISSUES_ANALYSIS_2026-11-13.md`：
  - 说 guideView `alpha=0` → 当前 `BaiduNavSource.kt:348-352` 是 `alpha=1f, VISIBLE`；
  - 说没有 `cityLimit(false)` → 当前 `NavSearchScreen.kt:123,186` 已有；
  - 说 fit 用 `animateMapStatus` → 当前 `MapScreen.kt:600` 用 `setMapStatus` + `firstFrame` 门控。
  该报告的**分析框架仍有用，但代码事实需按当前 HEAD 重读**。

### 6.7 11-12 之前的 git 历史不存在

- 仓库最早 commit 是 `0a98b29`（11-12 13:37 baseline）。11-08～11-12 早的 UI 迭代、崩溃修复、原型变更没有逐条 commit。
- 因此无法用 `git log -p` 验证早期 B1/B3/B6/B11 等修复；只能依赖 `HANDOVER.md`、用户 msg、当前代码状态。
- 交接说「git 历史（19 commits）」但没有提醒这个**历史深度限制**。

### 6.8 合规/授权问题被新 OPEN_QUESTIONS 丢掉

- `docs/OPEN_QUESTIONS.md`（11-08）列了 A1-A5：个人非商用能否用超视距、计费、数据转发、独立测速仪商用展示许可、wss/心跳/错误码。
- 新 `OPEN_QUESTIONS.md` 只保留技术项，没有继承合规项。
- 如果未来要发布/分发，这些是硬阻塞；不能因为「现在能跑」就认为可以商用。

### 6.9 11-13「P0–P3 完成」摘要与代码/产物的出入

这份摘要（`a9e76348-...txt`，11-13 14:37）声称：
- 「只有 fit 调用成功后才记录 fittedRoute；失败会保留重试机会」——当前 `MapScreen.kt:600-603` 仍是 `setMapStatus(...)` 后无条件 `fittedRoute = route`，**没有检查返回值**；`setMapStatus` 返回 Boolean，失败不抛异常，所以「失败保留重试」并未实现。
- 「巡航 AK：未包含」——对 14:44 的 `Velora-2.3.7-navi-fix.apk` 成立（只含 MiMo key）；但 **18:05 的 `dist/Velora-preview-debug.apk` 已含 `YOUR_SERVER_AK...`（HORIZON_AK）**，因为 `horizon.ak` 在 11-13 18:45 才写入 local.properties，8b18c32/6c9b02b 之后重新构建把它编译进去了。结论要按「当前 APK」说，不能按 14:44 的包说。
- 「P2A 导航闪退」——摘要只列了缓解措施（先关搜索页 + 320ms + guide 可见 + 日志），**没有声称已修**；但后续 HANDOFF 的措辞容易被误读为「已处理」。实际 C1 仍是未修。

### 6.10 「SUCCESS 启动」不是风险，别再用它当根因

- 11-13 交叉复核报告检查了 Navi SDK 9.0.2 的 `impl.e$b` 消息处理：收到 `MSG_NAVI_ROUTE_PLAN_SUCCESS` 后会紧接着调用 `a(false, handler)` 发送 `8000`（`MSG_NAVI_ROUTE_PLAN_TO_NAVI`），`RoutePlanModel`/路线节点在 SUCCESS 时已就绪。
- 因此「必须等 TO_NAVI 才能启动」是**错误假设**，旧 Agent 已撤回；当前代码只在日志里观测 TO_NAVI 是对的。
- 真正需要排查的是：双地图销毁时序、guideView 可见/布局、真实导航 + `ADD_MAP=false`、内置 TTS、主题/Activity。
- 本审计不再把「SUCCESS 启动」列为 C1 的确认风险；`BUG_TRACKER` 的 C1 描述应据此修正。

---

## 7. 旧 Agent 遗漏的问题（本轮新发现）

### 7.1 区间测速：只有 UI，没有运行时（高）

- `IntervalEngine.advance()` 在 `app/src/main` 中**没有任何调用者**（grep 验证）。
- `BaiduCruiseProvider` 与 `BaiduHorizonProvider` 都从不写 `RoadData.interval`；
- `backend/src/cruise.js` 的 `capabilities.intervalTracking = false`，`emptyRoad()` 永远返回 `phase: 'NONE'`。
- 结果：当最近电子眼是区间类型（type 5/9）时：
  - `CruiseViewModel` 的 `isInterval=true`；
  - `inside=false`；
  - 胶囊文案固定为「进入区间测速」+ `DistanceFormat.format(0)` → **「进入区间测速 0米」**；
  - 永远不会进入 INSIDE、不会出现平均圆盘、不会显示「区间结束」。
- 这是用户 msg44 明确定义的核心 UI 之一，但 BUG_TRACKER 完全没有记录。

### 7.2 路线预览 fit 仍未根治（中高）

- `MapScreen.kt:582-608` 的 fit 仍在 `AndroidView.update` 的副作用中执行；`firstFrame && width>0 && height>0` 只是降低了「首帧前 fit」的概率，不是可重试的 effect。
- `view.map.setMapStatus(...)` 的**布尔返回值被忽略**；无论成功失败都执行 `fittedRoute = route`，失败后同一条路线不会重试。
- 只过滤了 `isFinite` 和经纬度范围，**没有过滤离群点**；路线 3 的「全省视野」仍可能是异常点/bounds 造成。
- `route != fittedRoute` 以整个点列表做 key；路线 1/2/3 切换会重 fit，但「同一条路线重新选一次」不会。
- 结论：B13 仍是「未验证 + 修复不彻底」，不能写成已修。

### 7.3 红绿灯方向：即使数据通了，左转场景也会显示直行灯（高）

- lamp 路径：`BaiduHorizonProvider.kt:125` 明确 `firstOrNull { it.flow == "11" }`（直行）优先，找不到才取第一个。
- WS 路径：`trafficLightInfo()` 在同一路口内按 `onRoute` → `isStraightLight` → 距离排序，也是直行优先。
- UI：`TrafficLightCapsule` 只有红/黄/绿三个点，**不显示方向**。
- 用户 msg135 的真实场景：在左转车道等左转灯，直行绿灯亮时，App 会显示绿色（直行灯），可能误导用户起步。
- D6 只写了一句「已知局限」，没有把它提升为产品决策问题；用户 msg144 也正好在问「多个灯怎么办、是否按轨迹判断」。

### 7.4 电子眼胶囊没有「接近距离」阈值（中）

- `CruiseViewModel.kt:106`：`cameraAhead = road.cameraAhead && !navActive`；
- `CruiseScreen.kt:574`：`CameraCapsule(visible = state.cameraAhead, ...)`；
- 没有距离阈值。只要上游返回任意测速电子眼（HTTP 巡航可能覆盖前方较远范围），胶囊就会常显，不符合用户「快接近时才从底部浮起」的要求。
- 用户没有给出具体阈值（500m/800m/1km），需要确认。

### 7.5 lamp 结果为空时旧灯态不清除（中）

- `pollLamp()` 在 `lamps` 为空时直接 `return`，**不重置 `lampLight`**；
- `rebuildLocked()` 仍会 `trafficLight = trafficLightInfo(pos) ?: lampLight`；
- 结果：驶过路口后，如果 probe 返回空，旧灯态会按 `periodSec` 继续显示最多约 30-60 秒（取决于上一帧的 period），可能显示「身后的灯」。
- 另外 `stopCruise` 会清，但 `resetSnapshotLocked`（重连/版本变化）不会清 `lampLight`。

### 7.6 `entity_name` 每次启动随机 UUID，与官方「设备唯一标识」不符（中）

- `BaiduHorizonProvider.kt:48`：`entityId = UUID.randomUUID().toString()`；
- `LampProbeClient` 用它作为 `entity_name`；
- 百度文档定义 `entity_name` 为「设备唯一标识」。随机 UUID 每次启动都变，至少不符合语义；如果 lamp 服务依赖 entity 稳定性，这会是问题。
- 旧 Agent 的「必须与 WS entity 一致」是**未验证假设**；官方文档没有这个要求。

### 7.7 已保存的旧 directAk 会覆盖新默认 HORIZON_AK（中）

- `SettingsRepository.kt:80`：`directAk = credentials[Keys.DIRECT_AK] ?: BuildConfig.HORIZON_AK`；
- 如果用户曾在设置页保存过地图 AK（或旧 AK），DataStore 里的值优先级更高，升级后不会自动切到 HORIZON_AK。
- 这可能是「明明修了 AK 分流，个别设备仍无限速」的隐藏原因；需要在设备上确认 DataStore 值，或加迁移/清空逻辑（不能现在改）。

### 7.8 密钥被编译进 APK（安全事实，不是代码 bug）

- `app/build.gradle` 用 `buildConfigField` 注入 `MIMO_API_KEY` 与 `HORIZON_AK`；
- 实际检查 `dist/Velora-preview-debug.apk` 的 `classes*.dex`，能找到 `YOUR_SERVER_AK` 与 `YOUR_MIMO_API_KEY` 明文；
- git 历史干净（`git log -S` 为空），`local.properties`/`.env` 未入库；
- 但「密钥不入分发包」在执行层面意味着**这个 APK 不能外发**；交接应明确「APK 本身含密钥，只能自用」。

### 7.9 双 crash handler 叠加（低）

- `MainActivity.installCrashLog()` 在 onCreate 安装一次；
- `BaiduNavSource.attach()` → `NavTrace.init()` 再安装一次，包装前一个；
- 进入地图后崩溃会写到 `nav-trace.log` 的 `[CRASH]`，而不是 `crash.log`；排查时要同时看两个文件。交接没有说明。

### 7.10 诊断日志没有版本戳（低，但影响证据链）

- `HorizonDiagActivity` 日志不打印 versionName/versionCode/commit；
- 17:30 与 18:59 两份日志格式不同（前者是旧构建），无法从日志本身判断对应构建；
- 建议后续诊断包加版本戳（本轮不改代码）。

### 7.11 导航 TTS 可能每秒请求一次（中）

- `CruiseScreen.kt:464-472`：
  `LaunchedEffect(nav.arrived, nav.reroute, nav.turn?.roadName, nav.turn?.distanceM)`；
- 播报文本：`"前方${turn.distanceM}米${maneuverText(...)}进入${turn.roadName}"`；
- `TtsPlayer.speak()` 只用完整 `text == lastText` 去重；距离每秒变化 → 文本每秒不同 → **每秒发起一次 MiMo TTS 网络请求**，并 `release` 上一个 MediaPlayer。
- 影响：流量/配额、播报重叠/卡顿、导航时延；应在距离档位（如 800/500/300/100m）或去重键上做节流。需真机听感确认。

---

## 8. 构建、测试、产物核查

| 项 | 结果 | 证据 |
|---|---|---|
| Android 单测 | 83 tests / 0 failures / 0 errors / 2 skipped | `app/build/test-results/testDebugUnitTest/*.xml` 汇总 |
| skipped 项 | `BaiduHorizonLiveTest.real horizon connection...`、`BaiduHorizonProviderLiveTest.provider emits...` | 同上；需网络/AK，非回归 |
| 后端测试 | 166 pass / 0 fail | `npm test` 实跑 |
| 最近构建 | BUILD SUCCESSFUL（22s，4 executed/35 up-to-date） | `build/build.log` |
| 最近测试 | BUILD SUCCESSFUL（13s，全部 up-to-date） | 本轮 `test.ps1` 实跑 |
| APK 版本 | 2.3.7 / versionCode 20 | `app/build/outputs/apk/debug/output-metadata.json` |
| APK 一致性 | dist 与 build 输出 MD5 相同 `8322adae...` | `md5sum` |
| 签名 | SHA1 与交接一致 | `apksigner verify --print-certs` |
| 真机 | **无设备连接** | `adb devices` 为空 |

---

## 9. 安全与密钥核查

| 项 | 结果 |
|---|---|
| `local.properties` 是否入库 | 否（gitignore） |
| `backend/.env` 是否入库 | 否（gitignore；仅 `.env.example` 入库） |
| git 历史是否含 AK/Key | 否（`git log -S` 对三个前缀均为空） |
| `dist/` 是否入库 | 否 |
| APK 是否含密钥 | **是**：DEX 中有 `YOUR_SERVER_AK...` 与 `YOUR_MIMO_API_KEY...`；地图 AK 在 manifest placeholder |
| 结论 | 代码仓库安全；**APK 本身是含密钥的个人调试包，严禁外发** |

---

## 10. 无法确认 / 可能永久丢失的信息

1. **11-12 之前的逐条 git 历史**：只有 baseline 和 `HANDOVER.md` 摘要，无法恢复每次 UI 迭代的 diff。
2. **导航闪退的 Java/native 栈**：项目内没有；可能还在用户手机的 `Android/data/com.zouhu.speedlimit/files/diag/crash.log` 或 `nav-trace.log`，也可能已被卸载/清数据删除。
3. **旧 Agent 对 Agent A 报告的交叉审查结论**（msg130-132）：已找到并读取 `<home>\.qoder\tmp\D--1\attachments\db65aabf-...\a9e76348-...txt`（11-13 14:26/14:37，含 P0–P3 修复摘要），本轮已复制到 `docs/evidence/2026-11-13_cross_review_and_p0_p3.txt`；原文件只在 Qoder 临时目录，未来可能被清理。
4. **用户路测截图**：路线 1/3 的比例尺截图、红绿灯服务控制台 668 次调用截图，均未存入仓库。
5. **msg135 的 horizon-diag.log**：用户从微信临时目录引用，当前工作区未找到该文件（只找到 `D:\下载\新版本路测.log` 和 `最版路测仍无红绿灯信息.log`）。
6. **百度超视距工单的真实审批范围/计费/合规结论**：只有用户口头「已开通红绿灯服务」，没有官方书面结论入库。
7. **`wss://api.map.baidu.com/websocket` 的来源**：代码可用，但项目文档说公开文档未给出；无法确认是从何处得到的。
8. **用户每次路测实际安装的构建**：日志无版本戳，无法 100% 绑定到 commit。
9. **手机上是否保存过旧 directAk**：无法远程确认；这会影响 AK 分流修复是否生效。
10. **SpeedMeter 旧项目的 22 项未提交改动的归属**：只有 msg16 的交接说明，无法逐行归因。

---

## 11. 证据可信度分级

- **直接证据（高）**：git commit/diff、当前源码、`npm test`/Gradle 测试结果、APK 哈希/签名、用户提供的两份 11-14 日志、`_audit_user_messages.txt` 的 145 条原话、11-13 交叉复核/P0–P3 附件（`a9e76348-...txt`，已读取）。
- **中等证据**：旧 Agent 的 6 份交接文档（有校对，但有上述错误）、`HANDOVER.md`（当时准确，现已过期）、`docs/PHASE0_G0.md`（真机探针日志摘要，未看到原始日志全文）。
- **低证据/推断**：`docs/NAV_ISSUES_ANALYSIS` 的代码行号与部分结论（已被后续 commit 改掉）、旧 Agent 对 lamp 根因的判断、对导航闪退根因的排序。
- **未知**：百度服务端权限/会话、真实导航 B 方案可用性、区间测速数据形态、用户对若干 UI 口径的最终选择。

---

## 12. 接手建议（本轮不改代码）

1. **先把 lamp 当成外部问题处理**：停止「entity 对齐」类代码尝试；让用户提供百度控制台里红绿灯服务绑定的 AK/service_id 截图，或直接开工单，附上 `probe_lamp` 的完整请求与响应（status=5 / not found service_id）。
2. **并行收集导航崩溃证据**：让用户用 adb 拉 `crash.log` / `nav-trace.log`，或在下次闪退后立即回传；没有栈之前不动 `BaiduNavSource`。
3. **用 2.3.7 做一次最小真机回归**：限速、电子眼、小地图跟随、无电子眼超速显示、区间电子眼文案；只记录，不改。
4. **让用户裁决三个产品口径**：无电子眼是否标红；红绿灯多方向如何显示；电子眼胶囊的接近阈值。
5. **把文档基线化**：经用户同意后，把 6 份交接文件 + 本审计 + 新状态文档 commit（不含密钥/APK），并建立「权威文档索引」，废弃过期文档。
6. **区间测速单独立项**：它是核心需求之一，但目前只有 UI；不要在红绿灯/车道未闭环时顺手改，避免扩大回归面。

---

## 13. 2026-11-14 二次核查：红绿灯根因已定位，车道仍阻塞

> 触发：用户提供最新 18:59 路测日志（`D:/下载/最版路测仍无红绿灯信息.log`），并授权查看已登录的百度开发者控制台。
> 方法：日志统计 + 控制台核对 + 电脑直接调用百度 API（不经 App）+ 当前代码对照。

### 13.1 最新日志统计（18:59:54–19:03:09，3 分 15 秒）

| 项 | 数值 |
|---|---|
| GPS 点 | 195 个，速度 2.35–6.15 km/h，经纬度跨度约 0.0045° / 0.006°（约 500–600 m） |
| WS 事件 | 只有 `POS`（195）、`LINKS`（7）、`EVT`（207，全是 slope/curvature/warning_info/Ack） |
| `LANES` / `LIGHTS` / `CAMERAS` | **0 次** |
| `lane_arrow` / `traffic_light` 字符串 | **0 次** |
| lamp 请求 | 92 次，**全部 `status=5 msg=add point fail, not found service_id`，0 次 `status=0`，0 个灯** |
| 认证 | `[AUTH] OK (horizon AK accepted)` |

结论：WS 会话是健康的（auth OK、position/link 持续下发），但**没有下发车道、红绿灯、电子眼**；lamp 的失败不是偶发，是 100% 失败。

### 13.2 控制台核对（只读）

- 账号下有两个应用：
  - 124671787 `Velora`，AK `YOUR_ANDROID_APP_AK...`，类型 **Android 应用**（地图/导航/检索）。
  - 124655383 `Velora`，AK `YOUR_SERVER_AK...`，类型 **服务端**（超视距/红绿灯/鹰眼等）。
- 服务端 AK 的「用量查询 → 红绿灯服务」有明确调用曲线（11-13/11-14 尖峰约 1300 次），说明**红绿灯服务确实已开通、调用也确实打到了百度**。
- 但打开 **鹰眼轨迹管理台**（`https://lbsyun.baidu.com/trace/admin/service`）显示：
  **「您还没有创建鹰眼轨迹服务系统」**，服务列表为空，没有任何 `service_id`。
- 这正好对应 `probe_lamp` 的 `not found service_id`：`probe_lamp` 内部要把轨迹点写入鹰眼服务，账号没有鹰眼 service，所以 `status=5`。

### 13.3 电脑直连 API 复现（不经 App，排除代码/参数问题）

用同一个 `HORIZON_AK`、同一组坐标（32.1260,118.9271，wgs84）直接请求：

| 接口 | 结果 |
|---|---|
| `POST /api_lamp_service/v1/probe_lamp` | `status=5`，`message=add point fail, not found service_id`，`result=[]` |
| `POST /api_lamp_service/v1/static_lamp_search`（point_list 1 点） | `status=0 success`，`result.lamps` 返回 1 个静态灯（linkid `16123240410`，位置约 118.931828,32.124243） |
| `GET /api_lamp_service/v1/dynamic_lamp_search?links=16123240410` | `status=0 success`，返回 **3 条不同流向**的灯态 |

`dynamic_lamp_search` 实际返回（同一时刻）：

| 流向 | 第 1 灯态 | 倒计时/周期 | 第 2 灯态 | 倒计时/周期 |
|---|---|---|---|---|
| `12` 左转 | 红灯 21 | 39s / 39s | 绿灯 23 | 15s / 15s |
| `11` 直行 | 红灯 21 | 8s / 8s | 绿灯 23 | 27s / 27s |
| `99` 其他 | 绿灯 23 | 10000（未挖掘）/ 9s | 灭灯 11 | 10000 / 20s |

这组数据直接证明：
1. **AK、坐标、红绿灯服务本身都正常**；不是 App 参数错、不是 AK 错、不是坐标系错。
2. `probe_lamp` 单独依赖鹰眼 `service_id`，账号没建鹰眼服务 → 100% status=5。
3. `static_lamp_search` + `dynamic_lamp_search` **不依赖鹰眼服务**，且能返回多方向、多相位、倒计时——正好满足用户「直行和左转分别显示」的要求。

### 13.4 两条可选修复路线

| 方案 | 做法 | 优点 | 缺点 |
|---|---|---|---|
| A. 补鹰眼服务 | 在鹰眼轨迹管理台创建一个 service（免费，账号最多 10 个），拿到 service_id；不改代码 | 最快；现有 `probe_lamp` 路径可能立即恢复；只需重新出包/甚至旧包也可能恢复 | 依赖隐藏的鹰眼服务；service 被删/变更会再次失效；`probe_lamp` 仍只给一个「前方路口」聚合结果 |
| B. 改用 static + dynamic（推荐） | 用 `static_lamp_search` 找前方静态灯（linkid/location），再用 `dynamic_lamp_search` 按 linkid 取多方向灯态；不依赖鹰眼 | 不依赖鹰眼；天然多方向、多相位；可控距离/方向；已验证可用 | 需要改 `LampProbeClient`/Provider/模型，至少 2 个请求/轮询；要做缓存与「前方」筛选 |
| C. A+B | 先建鹰眼让 probe_lamp 恢复，同时把 B 作为主路径/兜底 | 最稳 | 工作量最大 |

新 Agent 建议：**B 为主，A 作为可选兜底**。理由：用户明确要多方向显示，B 的 `dynamic_lamp_search` 直接给多方向；A 只能解决「有没有」，不能解决「多方向 UI」；而且 B 不引入隐藏的鹰眼依赖。

### 13.5 车道：确认阻塞，不是代码漏读

- 用同一个服务端 AK 直接请求 HTTP 小客车巡航（`ext_info=20`，含 0x10 车信位）：
  - `status=0 成功`；
  - `camera_list` 返回 3 个电子眼；
  - **`lane_info` 返回 0 条**。
- WS 日志同样没有 `lane_arrow`。
- 结论：**AK 没有车信权限/该服务未开通**，不是 App 解析漏了。需要百度工单开通「车信/lane_arrow」；在此之前，巡航车道无解。
- 导航态的车道 drawable mapper 仍可用（不依赖车信），但那是导航态，不是巡航态。

### 13.6 电子眼：这次没弹出不一定是回归

- 同一段路 HTTP 巡航返回 3 个 `camera_list`，但类型是 `type=4`（压线/违章类），不是测速类；App 只对测速类（1/40/41/53/58/26/5/9/54/55）报「测速拍照」。
- 因此这次路试没看到电子眼胶囊，**很可能是路线没有测速电子眼**，与用户猜测一致；不能据此判定回归。
- 但电子眼胶囊目前没有距离阈值，任意前方测速相机都会常显；需要按用户新口径加 500–1000m 门控（建议 800m，见 §13.7）。

### 13.7 用户已确认的产品口径（本轮）

| 项 | 用户口径 | 代码现状 | 处理 |
|---|---|---|---|
| 无电子眼超速 | **仅显示限速，无需标红** | `OverspeedDetector` 无电子眼→NORMAL（不标红），与口径一致 | **无需改代码**；更新文档，撤销之前的「需求冲突」 |
| 红绿灯多方向 | 百度能返回多方向就分别显示，直行和左转都做 UI + 剩余时间；细节后续讨论 | 当前只选一个灯（直行优先），UI 只有一组三色点 | 需求确认；先做数据多方向，再做 UI；不要现在擅自定 UI |
| 电子眼胶囊距离 | 500–1000m 亮起「差不多」 | 无阈值，常显 | 建议 800m 固定值起步；后续可做 500/800/1000 三档或按速度自适应 |
| 设置页 AK 输入 | 新 App 可以去掉，没有必要 | 设置页有「巡航 AK」输入 | 本轮已移除该行（仅 UI，不改 AK 默认值） |
| 后端网关 | 直接废弃，全部直连 | `AppGraph` 已 direct-only；backend 仍在仓库/测试 | 标记废弃，不删代码；后续可归档 |

### 13.8 区间测速：做了什么、没做什么

- **用户问**：区间测速是什么意思？还没做吗？上一个开发者说做了。
- **解释**：区间测速 = 一段路的起点/终点各有一个摄像头，用「区间距离 ÷ 区间行驶时间」算平均速度；超速按平均速度判，而不是瞬时速度。
- **已做**：
  - `IntervalEngine`（APPROACH/INSIDE 状态推进、平均速度、超速分级）+ 单测；
  - `IntervalAvgCircle` UI + `CruiseScreen` 的进入/退出动画；
  - `PRODUCT_REQUIREMENTS` 里的三段文案规则。
- **没做**：
  - 两个 Provider 都从不写 `RoadData.interval`；
  - `IntervalEngine.advance()` 在生产代码**没有任何调用者**；
  - 后端 `capabilities.intervalTracking=false`。
- **实际表现**：遇到区间电子眼（type 5/9）时，`isInterval=true` 但 `phase=NONE`，胶囊固定显示「进入区间测速 0米」，永远不会进入 INSIDE、不会出现平均圆盘、不会显示「区间结束」。
- **结论**：不是「完全没做」，是「UI/算法做了，数据链路没接」。用户没开到区间路段，所以没看到是正常的；但即使开到，当前也不会正确工作。

### 13.9 本轮新增证据与文档

- 控制台截图/操作：只读查看，没有创建/修改任何百度资源。
- 直连 API 测试：只读 GET/POST，未写入任何用户数据；`entity_name` 用临时测试名。
- 用户最新日志：`D:/下载/最版路测仍无红绿灯信息.log`（195 GPS / 92 lamp / 0 lane / 0 light）。
- 本报告已更新 `BUG_TRACKER.md` §G、`PRODUCT_REQUIREMENTS.md` §8、`OPEN_QUESTIONS.md` §G、`PROJECT_STATUS.md`。

---

## 14. 2026-11-14 21:10 实施记录（用户选 B / 800m / 区间）

> 本节记录实际代码改动；不是审计结论，供后续接手者核对。

### 14.1 红绿灯 B 方案

- 新增 `LampDynamicClient`：`static_lamp_search`（当前 GPS 找灯）→ `dynamic_lamp_search`（linkid 取多方向/多相位）。
- 不再使用 `probe_lamp`，因此不再依赖鹰眼 `service_id`；`entity_name` 问题一并规避。
- `TrafficLightInfo` 增加 `directions`；`TrafficLightCapsule` 两行显示直行/左转，方向箭头 + 三色点 + 倒计时。
- `BaiduHorizonProvider.pollLamp()` 改用新客户端；空结果清灯态（修 N5）。
- 诊断工具 `HorizonDiagActivity` 同步改用新客户端。

### 14.2 电子眼 800m

- `CruiseViewModel` 加 `CAMERA_ALERT_RANGE_M = 800.0`；只有 800m 内才显示胶囊/参与超速判定；区间 INSIDE 强制显示。
- 未做“身后相机”过滤；HTTP camera_list 通常前方增量，需真机确认掉头场景。

### 14.3 区间测速

- 新增 `IntervalTracker`：起点 rawType=5 / 终点 rawType=9；APPROACH → INSIDE → NONE；平均速度、剩余距离、60s cooldown。
- `CameraInfo.rawType` 由 `BaiduMappers` / `BaiduHorizonProvider` 写入。
- `BaiduCruiseProvider.recomputeCameraDistances()` 每帧更新 `RoadData.interval`。
- 新增 `IntervalTrackerTest` 6 项。

### 14.4 验证状态

- 89 tests / 0 failures / 2 live skipped；`assembleDebug` 成功；APK 2.3.8/21，120.27 MB。
- **没有真机**：所有新行为均未真机验证；不能称为已修复。
- 红绿灯 UI 是“第一版”，最终视觉待用户讨论；多方向排序/折叠/宽度需真机看。

---

## 15. 2026-11-15 红绿灯稳定性与导航取证（2.3.9）

### 15.1 倒计时跳动根因（新发现）

- 2.3.8 日志显示服务端 `count_down` 长时间不变、约 12 秒更新一次；连续 API 请求显示 `timestamp` 约 6–10 秒才变。
- 旧 `LampDynamicClient` 每次请求都把 `timestampMs` 设为本地 `now`，丢掉了数据年龄，导致 UI 60/59 抖动、更新时跳到 50。
- 2.3.9 改为使用服务端 `timestamp` 作为时间基准；`TrafficLightResolver` 从生成时间扣减。代码完成，未真机。

### 15.2 胶囊时机根因（新发现）

- `static_lamp_search` 单点在 200m 返回 0 个灯；同一位置发送向前 200m 的轨迹点后返回目标灯。
- 程序只传单点是直接原因之一；百度静态查询的绑路范围是另一限制。
- 2.3.9 发送当前 + 前向点，失败回退单点；缓存 3s。实际最早距离仍不保证 300m。

### 15.3 导航取证（不是修复）

- 心跳 + 生命周期/宿主/路线/导航回调日志；`NavDiagActivity` 导出 `ApplicationExitInfo` + 日志，无需 ADB。
- 导航启动逻辑未改；所有根因假设仍待 `nav-diag-*.txt`。

### 15.4 个性化地图调研

- 见 `docs/BAIDU_PERSONALIZED_MAP_RESEARCH.md`；TextureMapView 9.0.2 支持 `.sty`/style ID，但主页静态图不跟随，且样式公开使用需审核。
