# DECISIONS_AND_BOUNDARIES.md — 用户决策与修改边界

## 1. 所有权/分工演变（时间序）
- 2026-11-03~11-08：SpeedMeter 阶段，多开发者接力（UI 由他人改、核心未动），本 Agent 做 UI/交接。
- 2026-11-10：Velora 立项；后端网关由"顶级后端"开发者(LLXX)做；本 Agent 前端。
- 2026-11-11：用户令本 Agent **只接手前端、后端不要动**（msg86）。
- 2026-11-12：LLXX Phase0 中途掉线；用户先让本 Agent 补 Phase0，随后**弃用 LLXX，升本 Agent 为全栈**（前端+后端+基线全归我，msg113）。原"前端我/后端LLXX"分工作废。
- 导航前端设计归本 Agent；后端按契约（NavUiState）行动（msg102-105）。

## 2. 已否决方案（勿复活）
- 单对角模糊蒙版（焦点全糊/左上不糊）→ 弃，用双蒙版并集。
- MapFade 叠加融入层（实机硬边失效）→ 弃，用层内 DstOut。
- 百度默认导航 UI（A 方案自带 View）→ 用户大概率不接受；**选 B**（ADD_MAP=false+自有地图+自研 HUD）；A 仅"先稳定"回退（需用户确认）。
- 高德作为数据源（巡航缺车道）→ 弃，单源百度。
- 独立导航页/单独"地图"按钮/手动主题切换/音量图标/10hz/"限速未知"文案/推荐车道文字/下一段路信息 → 全部弃。
- 逐帧 setMapStatus（违反120fps）→ 弃；zoom 用方案A 单次 animateMapStatus。
- "标注字号±5%"验收口径 → **已撤回**（缩略图标签随0.38下采样变小属预期）。

## 3. 保护边界（已认可成果，冻结）
- 不得重构/覆盖/回退：主页沉浸地图(¼快照模糊+双蒙版+DstOut)、共享元素缩放转场、120fps、三胶囊丝滑动画、zoom 连续(方案A)、安全红线显示逻辑。
- 后端新功能走**新增接口/服务层/数据适配**，不碰现有 UI/交互/性能。
- 确需改前端：**先分析影响+说明原因方案**，不得擅改设计。
- 权威视觉：prototype/velora-ui-handoff.html（巡航）、prototype/velora-nav-ui-design.html（导航B）。cruise-ui.html/旧HANDOFF 过期勿用。

## 4. 密钥边界
- 明文进 local.properties / backend/.env（均 gitignored）；用户明确授权预填。
- **严禁**进 git、分发包、公开。探针 APK 与主 app 同包名同签名→装机覆盖主 app，Phase0 后装回主包。

## 5. 技术决策（我的判断，已标注）
- zoom 连续方案A：detail=HOME+log2(homeScale)（竖16.604/横18）；recenter 与 zoom 分离；手动缩放不被重置。
- 红绿灯主来源：2.3.8 起改为 **static_lamp_search + dynamic_lamp_search（B 方案）**；`probe_lamp`/entity_name 已弃用，见 §8.3。旧 probe_lamp 方案仅作历史。
- 车道：巡航依赖车信 lane_arrow（未开通⛔）；导航用 navi drawable mapper(_gray=非推荐)。
- 导航闪退：2.4.1 已定位 RxJava 缺类根因并修复；早期“先闭环红绿灯/车道再修”的顺序已被实际进展覆盖，见 §8.1。
- TTS=MiMo 直连（无网关时）/网关代理（有网关时）；设置开关。

## 6. 闭环顺序（用户确认，历史）
路试红绿灯(lamp) → 工单问/申请车信 lane_arrow → 两者就绪后修导航闪退。
> 2026-11-15 实际进展：红绿灯已显示（2.3.8）、导航根因已修（2.4.1）、车信仍在等工单；顺序已被部分覆盖，当前优先级见 HANDOFF §4 / OPEN_QUESTIONS §H。

## 7. 待用户确认（见 OPEN_QUESTIONS）
- 若 B 真实导航不可用是否回退 A；红绿灯多方向最终视觉；2.5.0 是否提交；导航日夜默认值；区间/公网/Phase3/4 投入。
---

## 8. 2026-11-15/16 新增决策与边界

### 8.1 导航崩溃（已定性，2.4.1）

- 根因：百度导航引导页 `RGBottomSheet` 使用 `rx.subjects.BehaviorSubject`，`carnavi:9.0.2` 未声明/未打包 RxJava 1.x；缺类导致 `NoClassDefFoundError`，被 SDK 全局 handler 吞栈后 `System.exit(10)`。
- 决策：**保留 `io.reactivex:rxjava:1.3.8`**，并保留 `NaviSdkDependencyTest` 防回归；不要以“依赖越少越好”为由移除。
- **推翻**：`add_map=false` 地图归属、SUCCESS/TO_NAVI 时序、双地图销毁时序都不是本次根因；2026-11-15 19:22 的 A/B 真机测试（add_map true/false）崩溃一致。
- 2.4.0 的 `NavTrace.arm()` + `guarded()` 是取证/防回调杀进程措施，不是崩溃根因修复；仍保留。
- 2.4.1 “真机已能进入”的依据是 `docs/NAV_CRASH_INVESTIGATION.md` §7 的记录；原始 `nav-diag-*.txt` 未入库，属于未完全可追溯证据。

### 8.2 导航地图场景（2.5.0，未真机）

- 百度地图 SDK 与导航 SDK 共用进程级 native 引擎；`add_map=false` 不改变引擎归属，`onDestroy` 不复位场景。
- 决策：`MapSceneController` 进入导航前 `beginNaviScene()`，退出 `onDestroy` 后 `restoreCruiseScene()`；巡航地图通过 `sceneRevision` 重新应用 2D/浅色/相机。
- `setDayNightMode` / `setMap2DLook` 属 `comapi` 层，不是稳定公开 API；**只对 9.0.2 验证，升级 SDK 必须重新核对**。
- 导航日夜三档：`day/night/system`，默认 **day**；这是工程默认，不是用户最终裁决。巡航底图恒浅色也是当前实现选择。
- 退出后若仍残留路线，不要断言“已修”；需要另找路线图层清理接口并真机验证。

### 8.3 红绿灯与区间（2.3.8/2.3.9）

- 红绿灯主路线：**B = static_lamp_search + dynamic_lamp_search**；不再使用 `probe_lamp`/鹰眼 service_id/entity_name。
- 倒计时以百度返回的 `timestamp`（数据生成时间）为基准，不得再用本地 `now` 重置。
- 胶囊出现：`static_lamp_search` 发送当前 + 前向 50/100/150/200m 点，失败回退单点；**300m 是上限，不是保证距离**。
- 电子眼 800m 门控已获用户接受；区间测速已接 `IntervalTracker`，但均未真机。
- 不要因为红绿灯恢复就宣布车道已解决；车道仍等车信工单。

### 8.4 个性化地图（只调研，未改）

- Android SDK 9.0.2 / TextureMapView 支持 `.sty` + 在线 style ID；可用于后续底图重绘。
- **主页静态图 API 没有个性化样式参数**；重绘前必须先决定“放弃静态图 / 静态图同风格处理 / 接受差异”。
- 修改样式后不能使用百度标准审图号；公开使用前需审核；商用需授权。
- 本轮没有改任何地图样式；不要在没有用户排期时开始重绘。

### 8.5 名称/图标/发布边界

- 用户明确：应用名称、图标、地图视觉都后续处理。
- 工作区 `ic_launcher_*` 有未提交的极简弧+点改动；`strings.xml` 仍是 `Velora`；**不得当成最终名称/图标，也不得直接发布**。
- 任何名称/图标落库不得改 `applicationId`、`namespace`、签名证书/SHA1；否则百度 Key 失效。
- APK 含 HORIZON_AK / MiMo key，不能外发。

### 8.6 文档与验证边界

- **工作区有代码 ≠ 已进入 main**：2.4.0/2.4.1/2.5.0 目前没有 commit；文档必须标“未提交/未合并”。
- **改代码 ≠ 已修复**：没有真机证据的，一律标 🔧U/未验证。
- 本次只允许更新六份核心交接文档；不改代码、配置、依赖、图标或其他文件。
