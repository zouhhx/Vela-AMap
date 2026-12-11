# PROJECT_STATUS — Android 智能 GPS 限速测速仪

- 当前阶段：**第二阶段 · Android 开发**（三数据源+网关+地图页+崩溃修复已完成；待真机路试与百度审批）
- 状态版本：v0.6
- 更新日期：2026-11-10
- 目标平台：Android（首选 Kotlin + Jetpack Compose，研究确认后再定）
- 产品：独立 GPS 智能限速测速仪（自由巡航 + 导航巡航 + 前方道路级限速 + 超速监测，无地图）

> 本项目与 `<workspace>\SpeedMeter`（加速计时 App）是**两个独立产品**，互不复用代码。

---

## 1. 本轮已完成

- [x] 百度超视距巡航协议完整阅读（浏览器渲染抓取正文）→ `docs/BAIDU_PROTOCOL.md`
- [x] 百度账号/权限/计费调查 + 工单咨询清单 → `docs/API_ACCESS_AND_COST.md`
- [x] 百度导航模式路线字段研究（公版缺字段需商务）→ 见 BAIDU_PROTOCOL §6 / API_ACCESS
- [x] 高德导航 SDK 深度研究（含 javadoc 路段限速回调核实）→ `docs/AMAP_RESEARCH.md`
- [x] 腾讯有限调查 → 见 PROVIDER_COMPARISON / API_ACCESS
- [x] 可行性对比报告 → `docs/PROVIDER_COMPARISON.md`
- [x] 执行摘要 → `docs/RESEARCH_REPORT.md`
- [x] 待解决问题清单 → `docs/OPEN_QUESTIONS.md`
- [x] 百度控制台登录后实测（个人开发者账号，未创建 AK）→ `docs/API_ACCESS_AND_COST.md` §0
- [x] 降级方案分析（百度超视距不获批时的基础服务能力 + 高德个人开发者能力对比）→ `docs/FALLBACK_ANALYSIS.md`
- [x] 高德控制台登录实测（个人开发者账号，未创建应用/Key）→ `docs/AMAP_RESEARCH.md` §8
- [x] 简化需求复核（车道+限速+电子眼、只看面前）：官方手册核实百度基础巡航API / 高德导航SDK 能力边界 → `docs/FALLBACK_ANALYSIS.md` §9
- [x] 选型结论核实：高德智能巡航自由巡航不下发车道，百度基础巡航API 最优 → `docs/FALLBACK_ANALYSIS.md` §9.5
- [x] 交付接手手册 v2.0（开发入口）+ UI 原型落地为项目资产 `prototype/cruise-ui.html` → `HANDOFF.md`
- [x] 后端 Node 网关（AK 服务端化、Bearer/限流/缓存/SSE、地图底座 POI/算路/地理编码），163 测试 → `backend/`、`docs/BACKEND_DELIVERY.md`
- [x] 客户端三数据源（仿真/直连百度/网关）+ RemoteProvider + 直连 AK(noBackup) → `AppGraph`/`SettingsRepository`
- [x] 地图入口=点地图区域 + 静态地图页（staticimage/v2，bd09）→ `MapScreen`
- [x] 崩溃修复（真机验证）：requestLocationUpdates 传主 Looper；FGS 仅 RESUMED 启动；startForeground try/catch
- [x] UI 对齐：去"限速未知"文字、仪表弧 45°/270°、区间不缩仪表、地图 38% slice、地图区域可点
- [x] 交付全量交接手册 v3.0（交互/架构/API 预选/权限/崩溃坑/后端/红线）→ `HANDOFF.md`
- [x] Android 工程脚手架（Kotlin 2.2.20 + Compose BOM 2024.06.00 + compileSdk 34），首次构建成功 → `build.ps1`/`test.ps1`
- [x] 领域引擎（OverspeedDetector/IntervalEngine 等）+ 仿真 Provider，单测 14/14 通过
- [x] Compose UI 复刻原型（速度计/限速牌/车道/电子眼胶囊/区间平均圆/未知徽标/装饰地图，竖横屏+深浅色）
- [x] GNSS 定位 + 合规前台服务（location 类型）+ 运行时权限 + DataStore 设置
- [x] 百度巡航 Provider（OkHttp detection/refresh + DTO + 映射 + JSONL 日志）+ AK 设置 + Provider 切换
- [x] 产出 `dist/SpeedLimitMeter-v1.apk`；写 `docs/ANDROID_ARCHITECTURE.md` + `docs/TEST_PLAN.md`

## 2. 核心结论

- 前方道路级限速 + 自由巡航：**百度超视距巡航（WebSocket）** 公开能力唯一完整匹配。
- 【实测】个人开发者可建服务端 AK 并自助勾选基础"巡航API"（HTTP，仅电子眼限速）；**超视距巡航列在高级服务，需工单/联系我们开通**，不在自助勾选里。
- 真正阻塞 = **权限/商务**（超视距巡航个人非商用能否获批、计费、商用展示许可、wss 地址/心跳未公开），**不是技术**。
- 高德导航 SDK 有路段限速回调（导航模式），是集成度更高的备选；前方拓扑/巡航道路限速待验证。
- 百度 HTTP 小客车巡航、高德巡航偏电子眼限速，不满足核心需求。
- 【2026-11-09 复核】用户简化需求（车道+限速+电子眼、只看面前、不要远处拓扑）下：百度基础巡航API（个人自助、无工单、HTTP）即可满足**车道+电子眼+点状限速**；唯有"自由巡航连续当前道路限速"仍需超视距。若接受限速未知态（现有 UI 已支持），可绕开超视距工单阻塞。详见 `FALLBACK_ANALYSIS.md` §9。

## 3. 未完成 / 阻塞

- [ ] 🔴 百度官方确认：个人开通、计费、数据转发、独立测速仪展示/商用许可、wss/心跳/错误码（OPEN_QUESTIONS A1–A5）。**工单已提交（2026-11-08 确认），等待回复；未确认前不写 Demo。**
- [ ] 🔴 导航巡航公版路线缺失字段与商务获取方式（A6）。
- [ ] 🟡 高德授权/价格、巡航连续道路限速、前方能力、隐藏地图合规（B1–B5）。
- [x] Android 工程（Kotlin+Compose）：仿真/真实GPS/百度Provider/前台服务/设置/JSONL，APK 产出 → `docs/ANDROID_ARCHITECTURE.md`。
- [x] `docs/ANDROID_ARCHITECTURE.md`、`docs/TEST_PLAN.md`；引擎单测 14/14 通过。
- [ ] 🟡 真机验收：安装 APK 跑通仿真/真实GPS/前台服务（当前无设备连接，待接手机）。
- [ ] 🟡 百度真实数据验收：需账号所有者建服务端 AK 勾选巡航API；核实坐标系/区间电子眼/direction 码表/距离精度。

## 4. 风险

| 风险 | 等级 | 说明 |
|---|---|---|
| 地图数据权限 | 🔴 | 无开通权限则协议无法工作；个人非商用边界未明 |
| 路线数据权限 | 🔴 | 导航巡航公版缺字段需商务 |
| 限速准确性 | 🟡 | 区分标牌/理论/区间/电子眼/未调查；缺失≠不限速 |
| 定位绑路误差 | 🟡 | 高架/隧道/主辅路/立交 |
| 数据授权 | 🔴 | 获取/缓存/展示/转发/商用须遵循许可；不爬取/不逆向 |
| Android 后台限制 | 🟡 | 合规前台服务+定位权限，不非法保活 |

## 5. 下一步任务（按优先级）

> 现行路线已改为**百度基础巡航API**（个人自助、无工单），不再以超视距工单为开工前置。权威开工步骤见 `HANDOFF.md` v2.0 §11。

1. **真机验收**：`adb install -r dist/SpeedLimitMeter-v1.apk`，跑通仿真演示台全部状态 + 真实 GPS + 前台服务（当前无设备连接，待用户接手机）。
2. **百度真实数据**：账号所有者建服务端 AK、勾选巡航API，在演示台填 AK 启用百度；真实道路核实电子眼/车道/距离/坐标系（TEST_PLAN §3/5）。
3. 确认个人非商用合规边界与配额（发布前）。
4. 装饰地图已按用户选择保留（Canvas 风格化矢量，非真实瓦片）。
5. 超视距工单答复归档即可（非阻塞）；未来若要连续道路限速再启用。

## 6. 关键决策记录

| 决策 | 理由 | 日期 |
|---|---|---|
| 研究先行，不写完整 App | 任务书要求；数据源/授权未确认前开发无意义 | 2026-11-08 |
| 首选验证百度超视距巡航 | 唯一完整提供前方道路级限速+自由巡航 | 2026-11-08 |
| 高德列为备选而非排除 | 导航模式有路段限速回调，集成度高 | 2026-11-08 |
| 不提前绑定厂商 | 用 SpeedLimitProvider 抽象，便于换源 | 2026-11-08 |
| 官方文档为最终依据 | 博客/知乎仅作线索；权限价格不猜测 | 2026-11-08 |
| 简化需求可用基础层级满足（车道+电子眼+点状限速） | 用户只在乎面前、不要远处拓扑；百度基础巡航API个人自助无工单，连续道路限速降级为未知态 | 2026-11-09 |
| 直接开发到 APK（仿真先行+保留装饰地图） | 用户决定自己继续开发；仿真离线可运行，百度Provider待AK；装饰地图用Canvas矢量复刻（非真实瓦片） | 2026-11-09 |

## 7. 文档索引

| 文件 | 内容 |
|---|---|
| `HANDOFF.md` | **接手手册 v2.0**，新开发者先读（开发入口） |
| `prototype/cruise-ui.html` | **UI 交互原型**（浏览器打开），行为/视觉权威规格 |
| `PROJECT_STATUS.md` | 本文件，状态总览 |
| `docs/TASK_BOOK.md` | 原始任务书（权威来源） |
| `docs/RESEARCH_REPORT.md` | 执行摘要与可行性结论 |
| `docs/BAIDU_PROTOCOL.md` | 百度超视距巡航协议 |
| `docs/API_ACCESS_AND_COST.md` | 权限/成本 + 百度咨询清单 |
| `docs/BAIDU_TICKET.md` | 百度开通工单正文（完整版+表单精简版） |
| `docs/FALLBACK_ANALYSIS.md` | 降级方案：百度基础服务 vs 高德个人能力 |
| `docs/AMAP_RESEARCH.md` | 高德导航 SDK 研究 |
| `docs/PROVIDER_COMPARISON.md` | 数据源对比 |
| `docs/OPEN_QUESTIONS.md` | 待解决问题 + 对接方 |
| `docs/ANDROID_ARCHITECTURE.md` | 已实现架构/工具链/数据流/待核实项 |
| `docs/TEST_PLAN.md` | 单测+真机+真实道路验收计划 |

## 8. 证据与方法说明

- 官方 JS 单页文档经浏览器渲染提取正文；静态 javadoc 经 WebFetch 提取。
- 每项结论标注【确认】/【待验证】/【待确认】/【参考】；权限/价格未公开者一律"需官方确认"，不推测。
- 已实现 Android 业务代码（Kotlin+Compose）并产出 APK；引擎逻辑有单测（14/14）；真机/真实数据验收待设备与 AK。

## 9. 接手记录

- 2026-11-08：新接手方已通读 `TASK_BOOK.md`、`RESEARCH_REPORT.md`、`PROVIDER_COMPARISON.md`、`BAIDU_PROTOCOL.md`、`BAIDU_TICKET.md`、`API_ACCESS_AND_COST.md`、`AMAP_RESEARCH.md`、`OPEN_QUESTIONS.md` 及本文件。
- 接手确认的目标口径不变：独立 Android GPS 限速测速仪（无地图），自由巡航 + 导航巡航，核心为当前/前方道路级限速与超速监测；超速阈值 100%/110%，未知限速必须显式呈现。
- 接手确认的路线不变：首选百度超视距巡航（WebSocket），高德导航 SDK 为备选，架构保持 `SpeedLimitProvider` 抽象。
- 接手确认的阻塞不变：百度超视距巡航需工单开通，个人非商用可行性、计费、wss/心跳/错误码、数据展示与转发许可均未确认；A1–A5 未答复前不进入接口 Demo。
- 工单状态：`BAIDU_TICKET.md` 内容已提交，等待百度回复（记录日期 2026-11-08；未获答复前不写 Demo、不做接口设计）。
- 下一步：①等待并归档工单答复；②等待期间只维护项目管理文档；③收到答复后决定进入 Demo 或转向高德备选。