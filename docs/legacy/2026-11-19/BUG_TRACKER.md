# BUG_TRACKER.md — 完整 Bug 清单（Preview 全阶段）

状态定义：
- ✅V = 已修且**真机/用户确认**
- 🔧U = 已改代码但**未真机复验**（不得视为已修复）
- ❌ = 未修复
- ⛔ = 阻塞于外部（百度权限/服务端）
- ℹ️ = 非 bug（原有行为/已解释）

证据列：msg# = transcript 人类消息序号（见 <workspace>\_audit_user_messages.txt）；commit = git hash。

> **2026-11-14 新 Agent 审计提示（重要）**：本文件原始表格由旧 Agent 生成，其中 D1、B17/E4、B3 等状态经实际代码与最新日志核查后**不准确**。
> 原始表格保留不改（历史记录），但**以文末「§F. 新 Agent 审计修订」至「§J. 2026-11-16 全项目对账」为准**；§J 是当前状态，旧表/旧节只作历史。
> 原文未提交、无 git 历史，故不做删除式改写。**注意：2.4.0/2.4.1/2.5.0 代码目前只在工作区，没有 git commit；不能写成“main 已修/已合并”。**

## A. 早期 SpeedMeter（加速/零百，Velora 之前，独立项目）
| # | 问题 | 状态 | 证据/说明 |
|---|---|---|---|
| A1 | 卫星详情叠加层用非透明方框遮挡速度计 | ✅V | msg6；改透明叠加 |
| A2 | 加速测试/项目选择/GPS不稳定 UI 丑 | ✅V | msg7,15；重做 |
| A3 | 原生 AlertDialog ClassCastException / removeAllViews 吞标题 | ✅V | msg16；ConfirmDialog 重写 |
| A4 | 低速/静止速度 0/1/2 跳动 | ℹ️ | msg16；SpeedEngine 原有 1Hz+加速度外推行为，非视觉改动引入 |
| A5 | 曲线 GPS 标注与 X 轴刻度重叠、km/h 重复 | ✅V | msg16 |

## B. Velora 巡航主页 / 地图（Preview 核心）
| # | 问题 | 状态 | 证据/说明 |
|---|---|---|---|
| B1 | 区间平均圆盘出现导致速度计缩小/上移 | ✅V | msg75；保持原大小不缩 |
| B2 | 实装与 HTML 演示不一致（表盘弧方向等） | ✅V | msg75,79；对齐 HTML（弧缺口朝右 45°/270°） |
| B3 | 给 GPS+通知权限即闪退，需卸载重装 | 🔧U | msg76,78；早期权限/前台服务问题，改过但未见明确复验记录 |
| B4 | 右上角地图点不开 / 做成单独"地图"按钮 | ✅V | msg76,80；改为点击地图区域进入 |
| B5 | 速度计显示"限速未知"四字 | ✅V | msg79；移除（未知=隐藏标志） |
| B6 | 地图沉浸模糊硬边/左缘无过渡/整片糊 | ✅V | msg85,87,88,91；双蒙版+DstOut；用户"确实好了" |
| B7 | 地图/胶囊外有框框+阴影 | ✅V | msg33,46；移除 |
| B8 | 横屏/挖孔屏/状态栏不沉浸/比例奇怪 | ✅V | msg33；横屏右半沉浸、适配 |
| B9 | 手动主题切换/音量图标/10hz 低级感 | ✅V | msg33；跟随系统、移除 |
| B10 | 车道/限速胶囊出现生硬 | ✅V | msg47,97；统一丝滑滑入（LaneGuide 补 slide） |
| B11 | 转场只有 60fps | ✅V | msg85,91；高刷请求+¼快照模糊；用户接受稳态120（首帧预热掉帧） |
| B12 | 展开后地图内容缩小/zoom 割裂 | ✅V | msg99,100；方案A zoom 连续；用户确认合适 |
| B13 | 路线预览比例尺异常/不变（route3） | 🔧U | msg95 + 后续；fit 门控改读 firstFrame state（8b18c32）；未复验 |
| B14 | 主页小地图不随车移动 | 🔧U | 用户路测反馈；position-keyed recenter（8b18c32）；未复验 |
| B15 | 巡航限速消失（引入地图后回归） | 🔧U | 用户路测；根因 directAk 空/误用导航AK→分流 horizon.ak（cd12efe/8b18c32）；未复验 |
| B16 | 巡航车道不显示 | ⛔ | 路测多次；超视距 WS 不下发 lane_arrow（车信未开通）；需工单 |
| B17 | 巡航红绿灯不显示 | ⛔/🔧U → **见 §J** | 旧状态：lamp status=5；2.3.8 已改 B 方案并出灯，2.3.9 稳定性未真机 |
| B18 | 胶囊/地图侵占速度计空间 | ✅V | msg33,34；布局调整 |

## C. 导航（Phase1/2）
| # | 问题 | 状态 | 证据/说明 |
|---|---|---|---|
| C1 | 点击开始导航闪退 | ❌ → **见 §J** | 旧状态：未修；2.4.1 已定位 RxJava 缺类并修复，真机已进入；未提交 |
| C2 | 进导航自动跑仿真/自己有速度 | 🔧U | 用户反馈；改待机+演示开关（532565c）；未复验 |
| C3 | 搜索只本城市/无 GPS 不可搜 | 🔧U | 用户反馈；全国 Sug+cityLimit(false)+无GPS（532565c）；未复验 |
| C4 | 搜索页第二 TextureMapView 与 guide 启动并发 | 🔧U | 分析确认风险；先关搜索页+delay320（237b4f3）；未复验 |
| C5 | 导航态车道仅 drawable 无结构化 | 🔧U | G0 确认；LaneDrawableMapper(_gray=非推荐) 已接；精度有限 |
| C6 | navi 内存 stop 未全释放 | 🔧U | G0 +250-300MB；stop() 释放已加；长期会话待监控 |
| C7 | 导航 UI 层级复杂（独立导航页） | 🔧U | 用户要求整合进展开地图（08fceb0）；未复验 |

## D. 红绿灯显示逻辑缺陷（代码层，部分缓解）
| # | 问题 | 状态 | 说明 |
|---|---|---|---|
| D1 | 黄闪全暗（LightDot 严格相等，FLASHING_YELLOW 不匹配任何灯） | ❌ | 已知未修 |
| D2 | countdown 与 period 不同步→提前归零隐藏 | 🔧U | 单相 fallback 缓解；未根治 |
| D3 | 相位耗尽提前隐藏 | 🔧U | 缓解；未根治 |
| D4 | 首相位 UNKNOWN 整体 null | 🔧U | 单相 fallback 缓解 |
| D5 | server/local 时钟 skew | 🔧U | lightClockSkew 校准已加；待真车 |
| D6 | 巡航多方向灯默认直行（左转显示直行灯） | ❌ → **见 §J** | 2.3.8 已做多方向两行第一版；最终方向/视觉未确认 |

## E. 工程/配置
| # | 问题 | 状态 | 说明 |
|---|---|---|---|
| E1 | 探针劫持 launcher | ✅V | 69d35e3 改回 MainActivity |
| E2 | 超视距误用导航 AK | ✅V(代码) | 8b18c32 分流；服务端权限仍⛔ |
| E3 | bd09/gcj02 距离错配 | 🔧U | 8b18c32 改 bd09；未复验 |
| E4 | lamp entity 与 WS 不一致→status5 | 🔧U | 6c9b02b 对齐；未复验 |
| E5 | fit 读 AtomicBoolean 首帧后不重跑 | 🔧U | 8b18c32 改 state；未复验 |

## 备注
- "改过代码"一律标 🔧U 直到真机复验；用户多次强调"别把修改过当成已修复"。
- 外部阻塞（B16/B17）需百度工单：车信 lane_arrow + lamp 红绿灯 provisioning。
---

## F. 新 Agent 审计修订（2026-11-14）

> 本节由新接手 Agent 依据**当时**代码（HEAD `6c9b02b`）、git diff、官方文档和用户提供的两份 11-14 真机日志独立核查；当前状态见 §J。
> 原则：改过代码 ≠ 已修复；真机未复验一律标「未验证」；外部数据缺失标「阻塞」；需求本身矛盾标「待用户裁决」。

### F.1 对原表的状态修正

| 原编号 | 原状态 | 修正后 | 依据 |
|---|---|---|---|
| B3 权限闪退 | 🔧U | **未验证（且文档矛盾）** | `BUG_TRACKER` 写未复验，旧 `PROJECT_STATUS.md` 写「真机验证」；无设备可复核。代码有 Looper/FGS try-catch，但不能证明已修 |
| B13 预览比例尺 | 🔧U | **未验证 + 修复不彻底** | `MapScreen.kt:582-608` fit 仍在 `AndroidView.update` 副作用中；`setMapStatus` 返回值被忽略；仅过滤 finite/范围，无离群点过滤 |
| B15 巡航限速回归 | 🔧U | **未验证（数据链路有证据）** | `SettingsRepository.kt:80` 默认 HORIZON_AK；日志 `[LINKS] withLimit=114`；但仪表显示无真机复验 |
| B16 巡航车道 | ⛔ | **确认阻塞** | 17:30 与 18:59 日志均无 `[LANES]`；WS 不下发 lane_arrow |
| B17 巡航红绿灯 | ⛔/🔧U | **仍未打通（原根因错误）** | 18:59 日志仍 `status=5 add point fail, not found service_id`；`6c9b02b` 只改 debug 诊断工具，主 App lamp 路径未变（详见 §F.2） |
| D1 黄闪全暗 | ❌ | **当前代码不存在该 bug** | `TrafficLightCapsule.kt:72,97-103` 对 FLASHING_YELLOW 点亮黄灯并闪烁；该文件自 baseline `0a98b29` 起如此 |
| D2 countdown/period | 🔧U | **代码已按 period 推进（未真车）** | `TrafficLightResolver.kt:21-40`；单测覆盖 |
| D3 相位耗尽 | 🔧U | **代码已按 period 推进（未真车）** | 同上 |
| D4 首相位 UNKNOWN | 🔧U | **代码保留 UNKNOWN 锚点 + 单相 fallback（未真车）** | `BaiduHorizonProvider.kt:472-499`；单测 |
| D5 时钟 skew | 🔧U | **代码有校准（未真车）** | `lightClockSkewMs` + `localTrafficLightTimestampMs`；单测 |
| D6 多方向默认直行 | ❌ | **确认存在，且升级为产品级问题** | lamp 优先 `flow=="11"`；WS 优先直行；UI 不显示方向；用户 msg135 左转场景会被误导 |
| E4 lamp entity | 🔧U | **错误：主 App 从未改过** | `git show 6c9b02b` 只改 `HorizonDiagActivity.kt` + 加日志；主 App 一直用同一 `entityId` |

### F.2 B17 / E4 专项说明（为什么「entity 对齐」不成立）

- `BaiduHorizonProvider` 的构造：
  - `entityId = UUID.randomUUID().toString()`（`:48`）
  - `BaiduHorizonClient(ak, entityId, ...)`
  - `LampProbeClient(ak, entityId)`
  也就是说，主 App 的 WS entity 与 lamp entity **在 `6c9b02b` 之前就已经是同一个**。
- `6c9b02b` 的 diff 只做两件事：
  1. `HorizonDiagActivity` 的 diag WS entity 与 diag lamp entity 统一为 `"diag-"+UUID`；
  2. `BaiduHorizonProvider.pollLamp()` 增加一行 `Log.i`。
  它**没有改变主 App 的请求参数/行为**。
- 最新 18:59 日志（文件 `D:/下载/最版路测仍无红绿灯信息.log`）：
  - 每 2 秒 `[LAMP] status=5 msg=add point fail, not found service_id count=0`；
  - 全篇 92 次，0 次 `status=0`，0 次 `[LIGHTS]`；
  - 同一时段 WS 只有 `POS/LINKS/EVT(Unknown: slope/curvature/warning_info)`，没有 `traffic_light`。
- 百度官方文档：`status=5` = 「上传轨迹点失败」；lamp 服务内部依赖 service_id。message 直接指出 `not found service_id`。
- 结论：B17 的根因**不是 entity 名字**，而是百度侧的服务绑定/AK 权限/service_id provisioning。继续改 entity 或加日志都不会出灯。

### F.3 新发现的问题（原表未记录）

| 新编号 | 问题 | 状态 | 证据/影响 |
|---|---|---|---|
| N1 | 区间测速只有 UI，没有运行时状态机 | **未实现** | `IntervalEngine.advance()` 在 `app/src/main` 无调用者；两个 Provider 都不写 `RoadData.interval`；`backend/src/cruise.js:12` `intervalTracking:false`。区间电子眼会显示「进入区间测速 0米」，永不进入/结束，平均圆盘不出现 |
| N2 | 无电子眼时超速是否标红，需求冲突 | **待用户裁决** | `OverspeedDetector.kt:19-26` + `OverspeedDetectorTest.kt:22-25` 选择「NORMAL，永不标红」；`PRODUCT_REQUIREMENTS.md:17` 与用户 msg43 说「只标红、不闪」；msg48 的「不要闪红变红」语义有歧义 |
| N3 | 红绿灯多方向默认直行，左转场景误导 | **未解决（产品级）** | `BaiduHorizonProvider.kt:125` `flow=="11"` 优先；`TrafficLightCapsule` 不显示方向；用户 msg135 是左转等灯场景，msg144 正在问多灯逻辑 |
| N4 | 电子眼胶囊无「接近距离」阈值 | **未解决** | `CruiseViewModel.kt:106` + `CruiseScreen.kt:574`：只要有任意测速相机就常显；用户要求「快接近时才浮起」 |
| N5 | lamp 结果为空时旧灯态不清除 | **未修** | `BaiduHorizonProvider.pollLamp()` 空结果直接 return，不重置 `lampLight`；驶过路口后旧灯态按 period 继续显示最多约 30-60s；重连 reset 也不清 `lampLight` |
| N6 | lamp `entity_name` 每次启动随机 UUID | **疑似缺陷** | `BaiduHorizonProvider.kt:48`；官方文档称 `entity_name` 为「设备唯一标识」；随机值不符合语义，也可能影响 lamp 会话 |
| N7 | 已保存的旧 directAk 覆盖新 HORIZON_AK 默认 | **未验证风险** | `SettingsRepository.kt:80`：DataStore 值优先；若用户曾保存过地图 AK，升级后不会自动切换，可能出现「个别设备仍无限速」 |
| N8 | 后端网关已不在 App 活动路径 | **技术债** | `AppGraph.kt:44-48` direct-only；设置页无网关入口；`useRemote()` 不可达；`HANDOFF_TO_BACKEND` 的「remote 可选」与代码不符 |
| N9 | APK 内含 HORIZON_AK / MiMo key | **安全事实** | `build.gradle` BuildConfig 注入；在 `classes*.dex` 中可检出 `YOUR_SERVER_AK` 与 `YOUR_MIMO_API_KEY` 明文；git 历史干净，但 APK 不能外发 |
| N10 | 诊断日志没有版本/构建戳 | **低** | `HorizonDiagActivity` 不打印 versionName/versionCode/commit；17:30 与 18:59 日志格式不同，无法从日志绑定构建 |
| N11 | 双 crash handler 叠加 | **低** | `MainActivity.installCrashLog()` + `NavTrace.init()` 都设 default handler；进地图后崩溃写到 `nav-trace.log` 的 `[CRASH]`，不是 `crash.log` |
| N12 | 路线预览 fit 忽略 `setMapStatus` 返回值 | **未验证** | `MapScreen.kt:600-603`：`setMapStatus` 返回 Boolean 但未使用；失败也写 `fittedRoute=route`，同路线不再重试 |
| N13 | 导航 TTS 可能每秒请求一次 | **未验证（代码风险）** | `CruiseScreen.kt:464-472` 的 `LaunchedEffect` 以 `nav.turn?.distanceM` 为 key；`TtsPlayer` 只按完整文本去重，而文本含「前方X米」，距离每秒变化 → 每秒调用 MiMo TTS、反复 release/play。需按距离档位节流或把距离移出 key |

### F.4 复核后的「已确认修复」清单（可以称为已修）

只保留有用户真机确认或代码+明确证据的项：

- B1 区间圆盘不缩表盘（用户 msg75 反馈后确认，但区间本身未跑通）
- B2 表盘弧 45°/270°（代码确认 + 用户 msg79）
- B4 点地图进入（代码 + 用户 msg80）
- B5 去掉「限速未知」（代码 + 用户 msg79）
- B6 沉浸模糊（用户 msg91「确实好了」）
- B7 无框无阴影（用户 msg33/46）
- B8/B9 横屏/跟随系统/去低级元素（用户 msg33）
- B10 胶囊丝滑（用户 msg47/97）
- B11 120fps 稳态（用户 msg91 接受首帧掉帧）
- B12 zoom 连续（用户 msg99/100）
- B18 胶囊不侵占速度计（用户 msg33/34）
- E1 launcher 改回 MainActivity（代码 + commit 69d35e3）
- E2 AK 分流（代码 + commit 8b18c32；服务端权限仍阻塞）
- A1-A3/A5（旧 SpeedMeter，旧项目内已验证；本轮未复核）

### F.5 复核后的「未验证/阻塞/未修」清单

- 未验证：B3、B13、B14、B15、C2-C7、D2-D5、E3、E5、真实导航 B 方案、TTS 听感、120fps 现状
- 阻塞：B16（车信）、B17（lamp service_id）、WS traffic_light/camera_list
- 未修：C1 导航闪退、N1 区间状态机、N5 lamp 残留、N12 fit 返回值
- 待用户裁决：N2 无电子眼标红、N3 红绿灯方向、N4 电子眼阈值

**C1 补充（2026-11-14 复核）**：11-13 的交叉复核报告依据 Navi SDK 9.0.2 字节码确认，`MSG_NAVI_ROUTE_PLAN_SUCCESS` 后 SDK 紧接着发送 `MSG_NAVI_ROUTE_PLAN_TO_NAVI`，**SUCCESS 足以作为启动条件，不应把 TO_NAVI 当硬门控**；旧 Agent 已撤回该风险。当前 C1 的重点应放在：搜索页第二个 TextureMapView 的销毁时序、guideView 可见/布局、真实导航 + `ADD_MAP=false`、内置 TTS、主题/Activity，而不是继续争论 SUCCESS/TO_NAVI。

---

## G. 2026-11-14 二次核查与用户决策

> 依据：用户最新 18:59 路测日志、百度控制台只读核对、电脑直连 API 复现（详见 `NEW_AGENT_AUDIT.md` §13）。

### G.1 红绿灯：根因确认（B17 结案为「外部配置」）

- **不是 App 参数/坐标/AK 错误**：电脑直连 `probe_lamp` 用同一 AK、同一坐标也返回 `status=5 / not found service_id`。
- **不是红绿灯服务没开通**：控制台「红绿灯服务」有调用曲线（尖峰约 1300 次）。
- **真正原因**：账号下**没有创建鹰眼轨迹服务**（`https://lbsyun.baidu.com/trace/admin/service` 显示“您还没有创建鹰眼轨迹服务系统”）。`probe_lamp` 内部依赖鹰眼 service_id。
- **已验证可用的替代**：
  - `static_lamp_search`（point_list）→ 静态灯 linkid/location，status=0；
  - `dynamic_lamp_search?links=<linkid>` → 多方向灯态（直行/左转/其他）+ 多相位 + 倒计时，status=0。
- 因此 B17 的状态应从「entity 对齐待复测」改为：**外部配置缺失；推荐改用 static + dynamic，或先创建鹰眼服务验证 probe_lamp**。

### G.2 用户已确认的口径（覆盖之前的待裁决）

| 编号 | 之前 | 现在 | 处理 |
|---|---|---|---|
| N2 无电子眼超速 | 待用户裁决 | **用户确认：仅显示限速，无需标红** | 当前 `OverspeedDetector` 无电子眼→NORMAL 已符合，**不改代码**；撤销「需求冲突」 |
| N3 红绿灯多方向 | 产品级问题 | **用户确认：百度能返回多方向就分别显示；直行和左转都做 UI + 剩余时间；UI 细节后续讨论** | 先做多方向数据模型，再做 UI；不要擅自定视觉 |
| N4 电子眼胶囊距离 | 未解决 | 用户认为 500–1000m 差不多；新 Agent 建议 **800m 固定值起步**（后续可做 500/800/1000 或按速度自适应） | 待用户确认 800m 后实现；当前无阈值，常显 |
| N8 后端网关 | 技术债 | **用户决定：直接废弃，全部直连** | 标记 deprecated，不删代码；不再投入 |
| — 设置页 AK 输入 | 存在 | **用户要求移除** | 本轮已移除该行（`SettingsScreen.kt`），AK 仍由 `BuildConfig.HORIZON_AK` 默认提供 |

### G.3 最新真机反馈（2026-11-14）

| 项 | 用户反馈 | 判断 |
|---|---|---|
| 当前道路限速持续显示 | 有 | 与日志 `[LINKS] withLimit=114` 一致；**B15 可视为用户确认**（不再只是 🔧U） |
| 电子眼胶囊 | 前几个大版本弹出过，最新版没弹出 | 本次路线 HTTP 只返回 `type=4`（非测速）电子眼；**很可能是路线没有测速相机，不是回归**。仍需在已知有测速的路段复验 |
| 小地图跟随 | 可以 | **B14 可视为用户确认** |
| 区间限速 | 没遇到过（没开到区间路段） | 正常；但当前即使开到也不会正确工作（N1） |
| 无电子眼超速 | 没试过（都在限速内） | 用户已给口径：无需标红；代码已符合 |

### G.4 区间测速（N1）状态说明

- 已做：`IntervalEngine` 算法 + `IntervalAvgCircle` UI + 单测 + 三段文案规则。
- 未做：Provider 不写 `RoadData.interval`；`IntervalEngine.advance()` 无生产调用者；后端 `intervalTracking=false`。
- 实际表现：区间电子眼会显示「进入区间测速 0米」，不会进入/结束，平均圆盘不出现。
- 待用户决定：现在补状态机，还是等红绿灯/车道/导航闪退闭环后放 Phase3。

### G.5 车道（B16）状态

- HTTP 巡航 `ext_info=20` 实测 `lane_info=0`；WS 日志无 `lane_arrow`。
- 确认是 **AK 无车信权限/服务未开通**，不是解析漏读。
- 需要百度工单开通「车信/lane_arrow」；在此之前巡航车道无解。导航态 drawable mapper 不受影响。

### G.6 新增待办（按用户优先级）

1. **红绿灯数据通路**：用户选择 A（建鹰眼）还是 B（static+dynamic）；建议 B。
2. **红绿灯多方向 UI**：数据模型先支持 `List<DirectionalLight>`，UI 后续讨论。
3. **电子眼 800m 阈值**：待用户确认后实现（只影响胶囊可见性，不动电子眼数据链路）。
4. **设置页 AK 输入移除**：已完成代码改动，待编译/真机确认。
5. **区间测速状态机**：待用户排期。
6. **车道工单**：外部；代码侧无解。

---

## H. 2026-11-14 21:10 本轮代码改动（B 方案 / 800m / 区间）

> 版本 2.3.8 / versionCode 21；89 单测 0 失败；**未真机验证**。

### H.1 已实现

| 项 | 实现 | 状态 |
|---|---|---|
| B17 红绿灯 | 新增 `LampDynamicClient`（static + dynamic），替换 `probe_lamp`；多方向 `TrafficLightInfo.directions`；`TrafficLightCapsule` 两行显示直行/左转 + 箭头 + 剩余秒数 | 代码完成/待真机 |
| N3 红绿灯多方向 | 数据层已支持；UI 第一版（两行）已实现；最终视觉待用户讨论 | 代码完成/待真机 |
| N4 电子眼 800m | `CruiseViewModel` 加 800m 门控；区间 INSIDE 强制显示 | 代码完成/待真机 |
| N1 区间测速 | 新增 `IntervalTracker`；Provider 每帧更新 `RoadData.interval`；起点/终点/平均速/结束状态机 | 代码完成/待真机 |
| N5 lamp 残留 | `pollLamp` 空结果清 `lampLight`；`resetSnapshotLocked` 也清 | 已修/待真机 |
| N6 entity_name | 不再使用 `probe_lamp`/entity_name；B 方案不依赖 | 已规避 |
| N12 fit 返回值 | 未改（本轮不涉及导航） | 未修 |

### H.2 新增风险/限制

- `LampDynamicClient` 每秒 1 次 dynamic + 每 5 秒 1 次 static；比原 probe 多一个请求。若配额敏感，可把 dynamic 降到 2s 或按距离触发。
- 静态灯 `location` 是 gcj02，已转当前 GPS 到 gcj02 计算距离；已用实测 API 校验。
- 仍未过滤“身后的相机”；HTTP camera_list 通常是前方增量，掉头/长时间停车需真机确认。
- 区间长度依赖起点/终点同 link 的 offset 差；不同 link 时用两段距离之和，可能有误差。
- 区间结束后的 60s cooldown 防止起点相机残留导致重复进入；这是经验值，需真机调。
- 红绿灯两行 UI 的宽度/高度/字号未真机看；可能需要按用户反馈调整。
- 所有改动只通过编译/单测；没有设备，不能称为已修复。

### H.3 版本/构建

- `app/build.gradle` versionCode 21 / versionName 2.3.8。
- `dist/Velora-preview-debug.apk` 120.27 MB，签名 SHA1 不变。
- 89 tests / 0 failures / 2 skipped（live）。

---

## I. 2026-11-15 红绿灯稳定性 + 导航取证（2.3.9）

### I.1 倒计时跳动

- 现象：60/59 反复，8–12 秒后跳到 50 左右；实际灯约 50。
- 证据：2.3.8 日志中同一路口 19 次返回，服务端 countdown 长时间不变（如 33 持续约 10 秒），约 12 秒更新一次；连续请求 API 确认 `timestamp` 约 6–10 秒才变。
- 根因：客户端每次请求都把 `TrafficLightInfo.timestampMs` 设为本地 `now`，丢掉了服务端数据年龄；`TrafficLightResolver` 每次从满倒计时重新开始，服务端更新时跳变。
- 修复：`LampDynamicClient` 解析服务端 `timestamp`，作为 `timestampMs`；由 `TrafficLightResolver` 从生成时间扣减；数据过期则隐藏。
- 状态：代码完成/待真机。

### I.2 胶囊出现时机

- 现象：有时很近才出现，有时约 200m。
- 证据：`static_lamp_search` 单点查询在 158m 返回目标灯，在 200m 返回 0；同一位置发送「当前 + 前向 200m」轨迹后返回目标灯；300m 仍只返回另一个灯。
- 根因：百度静态查询依赖轨迹绑路，单点看不到更远路口；程序只传单点是直接原因。
- 修复：发送当前 + 50/100/150/200m 前向点；前向失败回退单点；缓存 3s。
- 限制：`static_lamp_search` 不是 2km 前向探路，实际最早距离不保证 300m；300m 只是上限。
- 状态：代码完成/待真机。

### I.3 导航闪退

- 状态：**未修**，只增加取证。
- 新增：2s 心跳、GUIDE/LIFE/HOST/ROUTE/NAVI 日志、APP 版本/设备；debug-only `NavDiagActivity` 导出 `nav-trace.log`/`crash.log`/`horizon-diag.log`/`ApplicationExitInfo`，无需 ADB。
- 调查假设：真实导航 + ADD_MAP=false 的 native 崩溃、搜索第二个 TextureMapView 销毁时序、guideView 宿主 attach/detach、真实导航参数、双地图内存、Activity/主题。
- 未把任何假设写成根因；等 `nav-diag-*.txt`。

### I.4 车道

- 工单未回复；本轮没有改解析，也没有标记已修复。

---

## J. 2026-11-16 全项目对账（当前状态，覆盖 §A-I 的过期状态）

> 基线：`main` HEAD `0469507` = 2.3.9/22；工作区 = 2.5.0/25（**未提交**）。对账前 20 个文件改动；对账后 26 个（21 modified + 5 untracked，其中 6 份为本文档）。
> 标记：✅V=用户/真机确认；🔧U=代码已改未真机；❌=未修；⛔=外部阻塞；ℹ️=非 bug/已推翻；🧪=只在工作区，未进入 main。

### J.1 红绿灯（B17 / N3 / N5 / D6）

| 项 | 当前状态 | 依据 |
|---|---|---|
| 2.3.8 基本显示 | ✅V | 用户 2026-11-14 真机确认红/黄/绿三色 + 倒计时均正常 |
| 2.3.9 倒计时平滑 | 🔧U（已提交 `d7f3d5f`） | 日志证明服务端 countdown 约 10–12 秒才更新；旧代码把本地 now 当 timestamp，导致 60/59 抖动；2.3.9 改用百度 `timestamp`，未真机 |
| 2.3.9 胶囊出现时机 | 🔧U（已提交 `d7f3d5f`） | 单点 `static_lamp_search` 在 200m 返回 0，前向轨迹返回目标灯；2.3.9 发当前+前向点，未真机；300m 只是上限，不保证 |
| 多方向 UI | 🔧U | 2.3.8/2.3.9 有两行（直行/左转 + 箭头 + 倒计时）代码；用户只确认三色/倒计时，未确认两行视觉 |
| N5 空结果残留 | 🔧U | `pollLamp` 空结果清 `lampLight`，2.3.8 已改，未真机 |
| B17 外部阻塞 | **已解除** | 改用 static + dynamic，不依赖 `probe_lamp`/鹰眼 service_id |
| D6 默认直行 | **部分缓解** | 2.3.8 已做多方向模型/两行 UI；最终方向选择/优先级仍未产品定稿 |

### J.2 车道（B16）

- **⛔ 仍阻塞**：用户 2026-11-16 告知车信工单已提交、未回复；HTTP `lane_info=0`、WS 无 `lane_arrow`。
- 未改解析、未标记已修复；导航态 drawable mapper 不是结构化车道。

### J.3 导航（C1/C4/C5/C6/C7 + 2.5.0 新增）

| 项 | 当前状态 | 说明 |
|---|---|---|
| C1 开始导航闪退 | **根因已定位；2.4.1 真机已进入；但未提交** | `NoClassDefFoundError: rx/subjects/BehaviorSubject`；`RGBottomSheet` 依赖 RxJava 1.x；2.4.1 加 `io.reactivex:rxjava:1.3.8`，记录称真机已能进入 |
| 为什么以前无栈 | ℹ️ 已解释 | 百度 navi handler 覆盖默认 handler，吞栈后 `System.exit(10)`；`ApplicationExitInfo` 显示 `EXIT_SELF status=10`，不是 CRASH/CRASH_NATIVE |
| C4 搜索页第二地图并发 | ℹ️ 已推翻为根因 | 2.4.0 用 `add_map=false/true` 两次真机复现，崩溃完全一致；不是地图归属/双地图计时 |
| C8 路线 fit 比例尺 | 🔧U / 🧪 | 2.5.0 把错误的 `newLatLngBounds(bounds,120,120)` 改成按 view 尺寸扣 28dp 边距；代码+构建，未真机 |
| C9 退出导航样式残留 | 🔧U / 🧪 | 2.5.0 `MapSceneController.restoreCruiseScene()` 在 `onDestroy` 后复位 2D/浅色，并 bump sceneRevision；未真机 |
| C10 导航日夜 | 🔧U / 🧪 | 2.5.0 新增「白天/夜间/跟随系统」，默认白天；用 `BNMapController.setDayNightMode`；`comapi` 非公开 API；未真机 |
| C11 RxJava 依赖 | ✅（依赖+单测） | `NaviSdkDependencyTest` 防回归；当前 90 单测 0 失败 |
| C12 退出后残留路线 | **未确认** | 2.5.0 文档自述：若仍残留，说明路线图层不随 `onDestroy` 清除，需另找清理接口 |
| C5 导航车道 | 🔧U | 仍 drawable mapper，非结构化；LaneDrawableMapper 2.5.0 接受 nullable resName |
| C6 内存 | 🔧U | G0 记录 +250–300MB；2.5.0 未做新测量 |
| C7 导航整合页 | 部分可用 | 2.4.1 真机已能进入；2.5.0 地图层仍待验证 |

### J.4 区间测速（N1）

- 2.3.8 新增 `IntervalTracker`，Provider 每帧写 `RoadData.interval`，有 6 项单测；**已提交 `2c373f1`**。
- **🔧U**：未真机验证起点/终点/平均圆盘/结束；跨 link、终点缺失、60s cooldown 都需路测。

### J.5 电子眼 800m（N4）

- 2.3.8 已加 `CAMERA_ALERT_RANGE_M=800`，已提交；用户已接受 800m 口径。
- **🔧U**：未真机确认 800m 观感、身后相机过滤、区间 INSIDE 显示。

### J.6 工程/配置/安全

| 项 | 当前状态 | 说明 |
|---|---|---|
| E6 应用名称/图标 | **未定稿/未提交** | `strings.xml` 仍是 Velora；工作区 `ic_launcher_*` 已改成极简弧+点（草图 D），但无 commit；不能写成“已发布” |
| E7 2.5.0 基线 | **🧪 未提交** | 2.4.0/2.4.1/2.5.0 全部没有 commit；当前 APK 2.5.0 来自工作区，main HEAD 仍是 2.3.9 |
| N9 密钥 | 安全事实 | APK 内含 HORIZON_AK/MiMo key；git 历史干净但 APK 不能外发 |
| N13 TTS 节流 | 未验证风险 | `LaunchedEffect` 以距离为 key，文本含距离，可能每秒请求 MiMo |
| N11 双 crash handler | 已处理（2.4.0） | MainActivity 的 handler 合并进 `NavTrace`；`NavTrace.arm()` 多次抢回；仍只在工作区 |
| N12 fit 返回值 | 2.5.0 已重写 | 仍要真机看 `[FIT] applied/zoom` |

### J.7 当前不能确认的事

- 2.5.0 三项地图修复在真机上的实际效果（尤其退出后残留路线、首页角落地图快照）。
- 2.5.0 代码是否会被用户接受为正式 2.5.0 并提交；当前没有 commit。
- 工作区图标 XML 是否设计师最终稿、是否要连同应用名一起发布；当前 `app_name` 未改。
- 2.3.9 倒计时/胶囊在真机上的实际观感。
