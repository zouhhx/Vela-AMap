# PROJECT_STATUS.md — Velora 当前真实开发状态

- 更新日期：2026-11-14
- 更新者：新接手 Agent（独立审计后）
- 基线：`<workspace>`，分支 `main`，HEAD `6c9b02b` + 2026-11-14/15 改动（红绿灯 B 方案 / 800m / 区间 / 稳定性 / 导航取证），versionName 2.3.9 / versionCode 22
- 说明：本文件**取代** 2026-11-10 的旧 `PROJECT_STATUS.md`（旧文已归档到 `docs/handoff-original-2026-11-14/PROJECT_STATUS.md`）。旧文仍写「无地图」「未知限速必须显式呈现」，与当前产品相反，**不要再作为依据**。

---

## 1. 一句话状态

Velora 的**巡航主页视觉与交互**已经用户真机认可并冻结；**当前道路限速持续显示、小地图跟随**已获用户确认；**电子眼/限速的数据链路**代码完成，电子眼需在已知测速路段复验；**巡航车道**卡在百度车信权限；**巡航红绿灯**根因已定位为「账号未创建鹰眼轨迹服务，probe_lamp 缺 service_id」，同一 AK 的 `static_lamp_search + dynamic_lamp_search` 已验证可返回多方向灯态；**区间测速只有 UI/算法、没有运行时状态机**；**导航搜索/预览/HUD 代码完成，但点击开始导航仍闪退且无 crash 栈**；后端网关 166 测试通过但**已决定废弃、全部直连**。

---

## 2. 权威文档索引（按可信度）

| 优先级 | 文档 | 用途 |
|---|---|---|
| 1 | `NEW_AGENT_AUDIT.md` | 本轮独立审计：哪些交接结论不成立、哪些是新问题 |
| 1 | `PROJECT_STATUS.md`（本文件） | 当前真实状态 |
| 2 | `BUG_TRACKER.md` §F | Bug 清单 + 审计修订（以 §F 为准） |
| 2 | `PRODUCT_REQUIREMENTS.md` | 已确认需求 + 待裁决口径 |
| 2 | `OPEN_QUESTIONS.md` §F | 待用户/百度确认事项 |
| 3 | `DECISIONS_AND_BOUNDARIES.md` | 历史决策/保护边界（部分「已修」需降级为未验证） |
| 3 | `DEVELOPMENT_HISTORY.md` | 时间线摘要（11-12 前无逐条 git） |
| 4 | `docs/PHASE0_G0.md` | G0 真机探针结论（导航 B 方案可行性） |
| 4 | `prototype/velora-ui-handoff.html` | 巡航视觉权威参考 |
| 4 | `prototype/velora-nav-ui-design.html` | 导航视觉参考（B 方案） |
| 5 | `docs/NAV_ISSUES_ANALYSIS_2026-11-13.md` | 导航问题分析框架；代码事实已部分过期 |
| — | `PROJECT_STATUS.md` 旧版 / `HANDOVER.md` / `docs/ANDROID_ARCHITECTURE.md` / 根 `HANDOFF.md` v3 | **过期，不要作为当前依据** |

---

## 3. 工程基线（已实测）

| 项 | 值 |
|---|---|
| 语言/UI | Kotlin 2.2.20 + Jetpack Compose（BOM 2024.06.00） |
| SDK | compileSdk 34 / minSdk 26 / targetSdk 34 |
| 地图/导航 | 百度 Map-Navi 9.0.2 + Search 9.0.0；arm64-v8a 单 ABI |
| 构建 | `build.ps1` → `dist/Velora-preview-debug.apk`（2.3.9/22，本轮新构建） |
| Android 单测 | 83 tests / 0 failures / 0 errors / 2 skipped（联网 live） |
| 后端测试 | 166 pass / 0 fail |
| APK 一致性 | `dist/` 与 `app/build/outputs/apk/debug/app-debug.apk` MD5 相同 |
| 签名 SHA1 | `BB:27:23:23:0A:06:55:5D:F9:51:2F:D4:F2:FE:07:26:CC:9F:D1:5E` |
| 真机 | 本轮无设备连接；最近一次路测为 2026-11-14 18:59（诊断工具日志） |
| Git | 19 commits，最早 `0a98b29`（11-12 13:37 baseline）；无 remote；两个 worktree |

---

## 4. 功能状态矩阵

状态定义：
- **已确认**：代码存在且用户真机确认过。
- **代码完成/未验证**：代码存在，但修复后没有真机复验（不得称为已修复）。
- **部分**：主链路存在，但有关键缺口。
- **阻塞**：缺外部数据/权限，代码无法独立解决。
- **未开始**：没有实现。

### 4.1 巡航（核心）

| 功能 | 状态 | 证据/缺口 |
|---|---|---|
| 主页沉浸地图（¼ 快照模糊 + 双蒙版 + DstOut） | 已确认 | 用户 msg91「确实好了」；保护项 |
| 共享元素缩放 / 120fps | 已确认（首帧预热掉帧用户接受） | msg85/91；保护项 |
| zoom 连续（竖 16.604 / 横 18） | 已确认 | msg99/100；保护项 |
| 三胶囊动画（车道/电子眼/红绿灯） | 已确认（动画观感） | msg47/97；保护项 |
| 当前道路限速（horizon link） | 代码完成/未验证 | `BaiduHorizonProvider.rebuild`；日志 `withLimit=114`；仪表显示未复验 |
| 电子眼（瞬时/移动/区间类型识别） | 部分 | HTTP camera_list 已接；**区间状态机未接**（见 4.2） |
| 电子眼胶囊「接近时浮起」 | 部分 | 代码无距离阈值，任意前方电子眼都会常显（见 §6.3） |
| 无电子眼超速显示 | **已确认（用户口径）** | 用户明确“仅显示限速，无需标红”；`OverspeedDetector` 无电子眼→NORMAL，已符合，不改代码 |
| 区间测速三段 UI + 平均圆盘 | **仅 UI/算法** | `IntervalEngine.advance()` 无调用者；Provider 不写 interval；会显示「进入区间测速 0米」 |
| 巡航车道（结构化） | 阻塞 | HTTP `lane_info=0`、WS 无 `lane_arrow`；AK 无车信权限，需工单 |
| 巡航红绿灯（lamp + WS fallback） | **外部配置缺失** | `probe_lamp` 依赖鹰眼 service_id，账号未创建鹰眼服务；`static_lamp_search` + `dynamic_lamp_search` 已验证可用（多方向/倒计时） |
| 红绿灯多方向（左转/直行） | **需求确认，待实现** | 用户要求直行/左转分别显示 UI + 剩余时间；当前代码只选一个灯、UI 只有一组三色点 |
| TTS（MIMO） | 代码存在/未验证 | 导航态播报；巡航不播；未真机听感 |

### 4.2 区间测速（单独列出，因为它是核心需求）

| 项 | 状态 |
|---|---|
| 进入前「多久后进入 + 限速」 | 仅 UI 文案；数据 `distanceToStartM` 永远 0 |
| 进入后限速常驻 + 平均速圆盘 | UI 存在；`phase` 永远 NONE，不会出现 |
| 区间内「多少米后结束」 | 仅 UI 文案；`remainingM` 永远 0 |
| 区间内瞬时只红不闪 | 逻辑存在（`OverspeedDetector`），但前提是进入 INSIDE，当前不会 |
| 平均超 10% 红/闪 | `IntervalEngine.averageState` 存在；无数据驱动 |
| 自动配对起点/终点、均速 | **未实现**（交接也承认） |

### 4.3 地图 / 搜索

| 功能 | 状态 | 说明 |
|---|---|---|
| 点击地图区域展开（非按钮） | 已确认 | `CruiseScreen.kt:329` |
| 静态地图 / 缓存 / 装饰底图降级 | 代码完成 | `MapImageCache`；需真机 |
| 小地图持续跟随 | 代码完成/未验证 | position-keyed recenter；msg133 提出，尚未复验 |
| 展开继承主页 zoom | 已确认 | 方案 A |
| 全国搜索 / 无 GPS 可搜 | 代码完成/未验证 | 全国 Sug + `cityLimit(false)`；无 GPS 可搜但不可算路 |
| 搜索错误状态 | 代码完成 | 有「无结果/搜索错误/等待定位」文案 |

### 4.4 导航

| 功能 | 状态 | 说明 |
|---|---|---|
| 导航整合进展开地图（无独立页） | 代码完成/未验证 | `NavScreen.kt` 已删除；搜索/HUD 在 `CruiseScreen` |
| 搜索 → 选点 → 多路线预览 | 代码完成/未验证 | 路线卡片/切换/fit 已有 |
| 路线预览 fit（路线 1/2/3） | 未验证 + 修复不彻底 | fit 仍在 `AndroidView.update`；忽略 `setMapStatus` 返回值；无离群点过滤 |
| 点击开始导航 | **未修（闪退）** | 无 crash 栈；按 Navi SDK 9.0.2 字节码复核，SUCCESS 足以启动、不必强等 TO_NAVI（旧 Agent 已撤回该风险）；真正高风险是搜索页双地图销毁时序、guide 可见性、真实导航 + `ADD_MAP=false` 未验证 |
| 导航 HUD（转向/车道/电子眼/红绿灯/ETA） | 代码完成/未验证 | 模拟导航不给逐灯/电子眼；真车未验 |
| 导航态车道（drawable mapper） | 代码完成/未验证 | `_gray`=非推荐；精度有限 |
| 偏航/重算/到达/退出 | 代码完成/未验证 | 回调已接 |
| 导航 TTS | 代码完成/未验证 | MiMo 直连 |
| navi 内存释放 | 代码完成/未验证 | `onDestroy(false)`；长期会话未监控 |
| 真实导航 `ADD_MAP=false` | **未验证** | G0 只验证了模拟导航 |

### 4.5 后端 / 发布

| 项 | 状态 |
|---|---|
| Node 网关（cruise/route/poi/geocode/tts/SSE） | 代码完成，166 测试通过 |
| App 使用网关 | **未使用**：`AppGraph` 已 direct-only，设置页无网关入口；`useRemote` 是死代码 |
| 公网部署 | 未做 |
| Release 签名 / AAB | 未做（debug sideload） |
| Phase3（HD/车道级） | 未开始 |
| Phase4（硬化/发布/隐私） | 未开始 |

---

## 5. 真实开发进度（按可验证口径）

- **代码量/结构**：80 个 Kotlin 文件（main + debug），16 个测试类（14 个文件），83 个 Android 测试；147 个 tracked 文件。
- **可构建**：是；APK 2.3.9（versionCode 22）包含红绿灯稳定性/800m/区间/导航取证改动，待真机验证。
- **可测试**：是；Android 83 / backend 166 全绿（2 个 live skipped）。
- **可真机验证**：**否**（本轮无设备；最近路测只覆盖诊断工具，不覆盖主 App 全链路）。
- **可发布**：否（debug、含密钥、未签名 release、无隐私/合规结论）。

保守判断：
- 巡航「看起来能用」的部分，主要是 UI + 电子眼/限速数据链路；**红绿灯、车道、区间三个核心数据能力都未闭环**。
- 导航是「骨架完整、关键一步不可用」：搜索/预览/HUD 有了，但开始导航闪退，真实导航从未跑通。
- 后端是「已完成但被绕过」的资产，不应继续投入除非明确要回到网关架构。

---

## 6. 当前阻塞与风险

### 6.1 外部阻塞（百度）

1. **车信 `lane_arrow`**：超视距 WS 实测不下发；HTTP `ext_info=20` 实测 `lane_info=0`。确认 AK 无车信权限/服务未开通；需工单。巡航车道唯一来源。
2. **lamp 红绿灯 `status=5`**：已定位——`probe_lamp` 依赖鹰眼 `service_id`，账号下**没有创建鹰眼轨迹服务**。不是 AK/坐标/参数错，也不是 entity 名字问题。
   - 方案 A：在鹰眼轨迹管理台创建一个 service（免费），让 `probe_lamp` 恢复；不改代码。
   - 方案 B（推荐）：改用 `static_lamp_search` + `dynamic_lamp_search`，不依赖鹰眼，且天然多方向；需改代码。
3. **超视距 `traffic_light` / `camera_list`**：WS 实测不下发；当前用 lamp/HTTP 兜底。电子眼可由 HTTP `camera_list` 提供，但只报测速类。

### 6.2 代码/产品风险

1. **区间测速未接线**：核心需求之一，当前会显示错误文案（0 米），且永远不会进入区间。
2. **红绿灯多方向未实现**：用户已确认直行/左转分别显示；当前只选一个灯、UI 只有一组三色点。
3. **电子眼胶囊无距离阈值**：可能常显；用户认为 500–1000m 合适，建议 800m 起步，待确认。
4. **lamp 旧灯态不清除**：驶过路口后可能残留显示。
5. **已保存的旧 directAk 覆盖新 HORIZON_AK 默认**：可能导致个别设备仍无限速。
6. **导航闪退无栈**：无法定性 Java/native/时序/双地图。
7. **路线 fit 不彻底**：路线 3 可能仍异常。
8. **双地图 + guideView 可见**：内存/GPU/生命周期风险，真车未验。
9. **导航 TTS 可能每秒请求一次**：`LaunchedEffect` 以 `turn.distanceM` 为 key，文本含距离，`TtsPlayer` 只按完整文本去重 → 每秒调用 MiMo；需节流。

### 6.3 工程风险

1. 交接/审计文档已于 2026-11-14 提交（commit `a8cef2c`），但仓库仍无 remote；只有本机副本。
2. 多个过期文档（`PROJECT_STATUS` 旧版、`HANDOVER`、`docs/ANDROID_ARCHITECTURE`、根 `HANDOFF` v3）会误导后来者。
3. APK 内含 HORIZON_AK / MiMo key（BuildConfig），**不能外发**。
4. backend 与 App 脱节，继续维护会产生无效成本。
5. 11-12 之前的 git 历史不存在，早期修复不可追溯。

---

## 7. 未验证清单（不得称为已修复）

已获用户 2026-11-14 真机确认：**当前道路限速持续显示**、**小地图跟随**、**无电子眼不标红（口径确认）**。
以下仍未验证：

- 路线预览比例尺（路线 3）
- 全国搜索 / 无 GPS 搜索
- 导航待机（不自动跑仿真）
- 导航整合页
- 导航态车道 mapper
- navi 退出内存释放
- bd09/gcj02 距离修正
- lamp 红绿灯（仍 status=5）
- 红绿灯逻辑 D2-D6（代码缓解，未真车）
- 权限闪退 B3（文档自相矛盾）
- 真实导航 B 方案（ADD_MAP=false + 真实导航）
- TTS 听感
- 120fps 稳态（用户曾接受，但后续大改后未复测）

---

## 8. 下一步顺序（2026-11-14 二次核查后）

用户 msg138 的顺序仍然是：
1. 闭环红绿灯；
2. 工单问/申请车信 `lane_arrow`；
3. 两者就绪后修导航闪退（crash.log 可插队定性）。

新 Agent 的执行建议：
- **第 0 步（已完成的核查）**：红绿灯根因已定位——`probe_lamp` 缺鹰眼 service_id；同一 AK 的 `static_lamp_search + dynamic_lamp_search` 已验证可用，且返回多方向灯态。
- **第 1 步（需用户选 A/B）**：
  - A：在鹰眼轨迹管理台创建一个 service（免费），让现有 `probe_lamp` 恢复；不改代码。
  - B（推荐）：改用 `static_lamp_search + dynamic_lamp_search`，不依赖鹰眼，天然多方向；需要改 `LampProbeClient`/Provider/模型。
  - 选定前不改数据源。
- **第 2 步（红绿灯多方向）**：先做多方向数据模型（直行/左转/右转 + 每个方向的多相位/倒计时），再和用户讨论 UI；不擅自定视觉。
- **第 3 步（电子眼阈值）**：用户确认 800m（或给出具体值）后，加 `distanceToCameraM <= threshold` 门控 + 过滤身后相机。
- **第 4 步（车道）**：确认/提交车信工单；代码侧无解。
- **第 5 步（导航闪退）**：等用户开始采集 `crash.log` / `nav-trace.log`；没有栈不动 `BaiduNavSource`。
- **第 6 步（区间测速）**：待用户排期；需求明确、实现缺失，建议单独立项。
- **第 7 步（清理）**：backend 标记废弃；设置页 AK 输入已移除；文档已提交。

---

## 9. 变更记录

- 2026-11-14：新 Agent 建立本文件；旧 2026-11-10 版本归档到 `docs/handoff-original-2026-11-14/PROJECT_STATUS.md`。
- 2026-11-14 20:39：二次核查更新——红绿灯根因定位（缺鹰眼 service_id；static+dynamic 已验证）；车道确认无车信；无电子眼口径用户确认；区间测速解释；backend 废弃；设置页 AK 输入移除。


---

## 10. 2026-11-14 21:10 本轮代码改动（B 方案 / 800m / 区间）

> 版本：2.3.9 / versionCode 22；单测 89 项（2 live skipped，0 失败）；**未真机验证**。

### 10.1 红绿灯 B 方案（static + dynamic）

- 新增 `data/map/baidu/LampDynamicClient.kt`：
  - `static_lamp_search` 用当前 GPS 找前方静态灯（linkid/location）；
  - `dynamic_lamp_search` 按 linkid 取多方向、多相位、倒计时；
  - 不依赖 `probe_lamp`，不依赖鹰眼 service_id；
  - 静态灯缓存 5s，动态每秒刷新；空结果清缓存。
- `BaiduHorizonProvider.pollLamp()` 改用 `LampDynamicClient`；`lampLight` 在无数据时清空（修 N5）。
- `TrafficLightInfo` 增加 `directions: List<DirectionalTrafficLight>`；`TrafficLightFlow` 支持直行/左转/右转/掉头/其他。
- `TrafficLightCapsule` 支持多方向两行显示：直行/左转各一行，方向箭头 + 红黄绿点 + 剩余秒数；单方向来源保持原样。
- `HorizonDiagActivity` 诊断工具改用 dynamic 客户端，日志会打印 static/dynamic status + 每个方向的相位。

### 10.2 电子眼 800m

- `CruiseViewModel` 增加 `CAMERA_ALERT_RANGE_M = 800.0`；只有 `distanceToCameraM <= 800m` 才显示胶囊/参与超速判定；区间 INSIDE 时强制保持显示。
- 这同时修复了“任意前方电子眼常显”和“远处电子眼触发闪红”的问题。
- 仍未过滤“身后的相机”；HTTP camera_list 通常是前方增量，但长期停车/掉头场景需真机确认。

### 10.3 区间测速状态机

- 新增 `domain/engine/IntervalTracker.kt`：
  - 识别 Baidu 区间起点（rawType=5）/终点（rawType=9）；
  - 起点前：APPROACH，给 `distanceToStartM`；
  - 起点后：INSIDE，给 `traveledM/elapsedS/avgKmh/remainingM`；
  - 终点：结束，回到 NONE；
  - 起点/终点同 link 时用 offset 差算区间长度，否则用两段距离之和；
  - 无终点时继续累计，避免立即结束。
- `CameraInfo` 增加 `rawType`；`BaiduMappers` / `BaiduHorizonProvider` 写入。
- `BaiduCruiseProvider.recomputeCameraDistances()` 每帧调用 tracker；结束后的 60s 内不重启同一区间，避免起点相机残留导致重复进入。
- 新增 `IntervalTrackerTest`（6 项）：approach/inside/end/avg/no-camera 等。

### 10.4 未做/待确认

- 未在真机验证：红绿灯两行 UI、dynamic API 延迟、800m 观感、区间状态机。
- 未做红绿灯 UI 的最终视觉定稿（用户说后续讨论）。
- 未做“身后相机”过滤；未做区间起终点缺失时的保守策略。
- 未做红绿灯多方向优先级（如直行/左转同时亮时的排序/折叠）。

---

## 11. 2026-11-15 红绿灯稳定性 + 导航取证（2.3.9）

### 11.1 倒计时跳动（已改代码，待真机）

- 根因：`LampDynamicClient` 把每次请求的本地时间写进 `TrafficLightInfo.timestampMs`，而百度 `dynamic_lamp_search` 的 `timestamp` 是数据生成时间，数据约 6–10 秒才更新一次；每次轮询重置时间基准 → 60/59 抖动，服务端更新时跳到 50。
- 修复：解析服务端 `timestamp`，用生成时间做 `TrafficLightInfo.timestampMs`；`TrafficLightResolver` 从生成时间扣减，数据太旧（超过所有 period）则隐藏。
- 仍未真机复验。

### 11.2 胶囊出现时机（已改代码，待真机）

- 根因：`static_lamp_search` 只传单点，绑路只能看到当前 link，目标灯常在约 150–200m 才返回；不同路段表现不同。
- 修复：发送「当前点 + 50/100/150/200m 前向点」，前向失败回退单点；静态缓存 5s→3s。
- 限制：百度 `static_lamp_search` 不是 2km 前向探路，实际最早距离不保证固定 300m；300m 只是上限。真正稳定更远需要 `probe_lamp` + 鹰眼 service_id（当前选择 B，不做）。

### 11.3 导航闪退取证（只加日志，未修导航）

- `BaiduNavSource` 增加 2s 心跳：guide 状态、attached/size、route 点数、选中路线、navState、speed/limit。
- 补充 GUIDE start/layout/onCreate/onStart、LIFE、HOST attach/remove、ROUTE plan/capture/select、NAVI 到达/偏航/结束日志。
- `NavTrace` 增加 APP 版本/设备/Android 版本，日志时间带日期。
- 新增 debug-only `NavDiagActivity`：设置 → 诊断（debug）→「导航诊断 / 导出日志」；收集 `nav-trace.log`、`crash.log`、`horizon-diag.log`、`ApplicationExitInfo`（含 native/ANR/LOW_MEMORY 与 trace），可系统分享，不需要 ADB。
- **没有修改导航启动逻辑**，2.3.9 的导航行为与 2.3.8 相同（除日志）。

### 11.4 百度个性化地图调研

- 见 `docs/BAIDU_PERSONALIZED_MAP_RESEARCH.md`。
- 结论：Android SDK 9.0.2 / TextureMapView 支持 `.sty` + 在线 style ID；适合后续底图重绘。
- 关键限制：主页静态图 API 没有个性化样式参数，`.sty` 不会影响静态图；地图重绘前必须先解决静态图一致性。
- 合规：修改样式后不能使用标准审图号，公开使用前需审核；商用需授权。
- 本轮未改任何地图样式。

### 11.5 车道

- 百度工单已提交，未回复；HTTP `lane_info=0`、WS 无 `lane_arrow`。
- 本轮没有改车道解析，也没有标记已修复。
