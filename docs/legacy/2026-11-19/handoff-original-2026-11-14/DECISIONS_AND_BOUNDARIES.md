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
- 红绿灯主来源=lamp WebAPI(probe_lamp)，超视距 WS traffic_light 作 fallback；entity_name 必须与 WS entity 一致。
- 车道：巡航依赖车信 lane_arrow（未开通⛔）；导航用 navi drawable mapper(_gray=非推荐)。
- 导航闪退诊断：crash.log 全局未捕获处理器；先闭环红绿灯/车道再修闪退（用户顺序）。
- TTS=MiMo 直连（无网关时）/网关代理（有网关时）；设置开关。

## 6. 闭环顺序（用户确认）
路试红绿灯(lamp) → 工单问/申请车信 lane_arrow → 两者就绪后修导航闪退（crash.log 可插队）。

## 7. 待用户确认（见 OPEN_QUESTIONS）
- 若 B 真实导航不可用是否回退 A；红绿灯左转流向匹配；区间自动配对/均速；公网部署；Phase3/4 投入。