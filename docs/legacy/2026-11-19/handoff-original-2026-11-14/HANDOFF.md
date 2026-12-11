# HANDOFF.md — Velora (SpeedLimitMeter) 总交接报告

> 生成方式：交接审计模式。证据来源 = ① 完整会话 transcript（145 条人类消息，`<home>\.qoder\projects\D--1\db65aabf-….jsonl`，提取件 `<workspace>\_audit_user_messages.txt`）；② git 历史（19 commits）；③ 项目 docs/；④ 用户/项目 memory；⑤ 当前代码实测。
> 原则：区分【用户明确要求】/【我的技术判断】/【未确认建议】；不臆补丢失信息；改过代码≠已验证。
> 配套：BUG_TRACKER.md / PRODUCT_REQUIREMENTS.md / DECISIONS_AND_BOUNDARIES.md / DEVELOPMENT_HISTORY.md / OPEN_QUESTIONS.md。

## 0. 一句话现状
Velora = 独立 Android GPS 限速巡航测速仪（Kotlin+Compose，包名 com.zouhu.speedlimit，品牌 Velora），正在从"巡航"扩展到"地图+导航"。巡航主页 UI 已被用户真机认可并**冻结保护**；地图/导航已搭好骨架但**红绿灯/车道/导航闪退尚未闭环**（部分卡在百度服务端权限）。当前由本 Agent 全栈负责（2026-11-12 用户弃用 LLXX 后升级）。

## 1. 项目 identity 与工程基线

### 1.0 工作区地图（在哪开发・三个文件夹关系・必读）
<workspace> 下有三个易混文件夹，**只有一个是在研项目**：
| 文件夹 | 角色 | 是否在此开发 |
|---|---|---|
| `<workspace>` | **Velora 主仓库**(git, branch `main`, head 6c9b02b)。含 app(Android)+backend(Node)+docs+prototype+dist。**当前唯一开发位置** | ✅ 是 |
| `<workspace>-navi` | 同一仓库的 **git worktree**(branch `feature/navi-phase0`, head 01a1bb6)，Phase0 探针沙箱。**已落后于 main，内容已全部并入 main，冗余** | ❌ 否（可删/勿在此开发） |
| `<workspace>\SpeedMeter` | **旧的独立项目**(加速/零百测速)，自有 git，与 Velora 无关、不复用代码 | ❌ 否（仅历史参考） |

- **一切开发/构建/测试都在 `<workspace>`(main)**。`build.ps1`/`test.ps1` 在此运行。
- navi worktree 是历史 Phase0 沙箱，main 已 ff 合并其全部成果（含 probe/diag），**不要**再在 navi 里改代码；如需清理可 `git worktree remove`（先确认无未提交改动）。
- SpeedMeter 仅早期历史（见 DEVELOPMENT_HISTORY 阶段0），勿混入 Velora。

### 1.1 工程基线
- 路径 `<workspace>`；**git 仓库**，双 worktree：`main`(在研) + `feature/navi-phase0`(冗余沙箱)。main 已 ff 合并 Map-Navi 9.0.2。
- 与 `<workspace>\SpeedMeter`（加速/零百测速）**完全独立、不复用代码**。早期 SpeedMeter 的 UI/交接历史见 DEVELOPMENT_HISTORY。
- 技术栈：Kotlin 2.2.20 / Compose BOM 2024.06.00 / compileSdk 34 / minSdk 26 / targetSdk 34；Map-Navi 9.0.2 + Search 9.0.0；arm64-v8a 单 ABI；APK≈120MB；直接 sideload（**不用 AAB**）。
- 构建/测试：`build.ps1`(assembleDebug→dist/Velora-preview-debug.apk)、`test.ps1`(testDebugUnitTest)。基线 **android 83 单测(2 live 联网 skipped) + backend 166(node --test)**，0 失败。
- 真机：三星 SM-S9210 / Android 16 sdk36 / arm64。debug SHA1 `BB:27:23:23:0A:06:55:5D:F9:51:2F:D4:F2:FE:07:26:CC:9F:D1:5E`。
- 后端：`backend/` Node 网关（server/cruise/stream/maps/baidu/cache/validation + /tts MiMo 代理）。**公网未部署**，本地启动。

## 2. 密钥与 AK（重要，勿再让用户填）
- `local.properties`(gitignored)：`baidu.map.ak`=YOUR_ANDROID_APP_AK（**Android/导航/检索 AK**，包名+SHA1 绑定）；`horizon.ak`=YOUR_SERVER_AK（**服务端 AK**，超视距巡航+红绿灯服务）；`mimo.api.key`=YOUR_MIMO_API_KEY…（MiMo TTS）。
- `backend/.env`(gitignored)：BAIDU_AK=YOUR_SERVER_AK…、GATEWAY_TOKEN、MIMO_API_KEY（已预填，用户明确"你key帮我预填好吧"）。
- **AK 分流**：地图/导航/检索用 baidu.map.ak；超视距 WS + lamp 红绿灯用 horizon.ak。曾误用导航 AK 跑超视距导致限速/车道/红绿灯全缺（已修，8b18c32）。
- 用户明确"我不在乎密钥，直接加明文"→ 明文进 local 非 git 配置；**严禁进 git/分发包**。

## 3. 已完成且【真机验证】的成果（保护项，勿重构/回退）
- 主页沉浸地图：¼分辨率快照模糊 + 双蒙版并集 + 层内 DstOut 边缘溶入；点击地图区域展开（非按钮）；共享元素缩放转场；120fps（首帧有一次预热掉帧，用户接受）。用户原话"确实好了，保持这一版的主页设计"。
- zoom 连续（方案A）：detail=HOME+log2(homeScale)，竖屏16.604/横屏18；展开只增大视口不缩小内容；手动缩放不被数据/生命周期重置。用户确认"比例合适"。
- 三胶囊（车道/电子眼/红绿灯）无数据隐藏、有数据丝滑滑入；电子眼胶囊浮起顶开车道。
- 安全红线显示逻辑（见 PRODUCT_REQUIREMENTS）。
- 废弃方案勿复活：单对角模糊蒙版、MapFade 叠加融入层（实机失效）。
- 权威视觉参考 `prototype/velora-ui-handoff.html`；`prototype/cruise-ui.html` 与旧根 HANDOFF 过期勿用。导航视觉参考 `prototype/velora-nav-ui-design.html`(B vs A)。

## 4. 已改代码但【未真机复验】（不要当成已修复）
- 小地图持续跟随（position-keyed recenter，8b18c32）。
- 预览 fit 触发读 Compose state firstFrame（8b18c32）→ 修"比例尺不变"。
- 巡航限速回归（directAk 默认 horizon.ak，cd12efe/8b18c32）。
- 全国搜索 + 无 GPS 可搜（532565c）。
- 导航入口待机不自动跑仿真（532565c）。
- lamp 红绿灯接入 + entity 与 WS 对齐（1bb6a27/6c9b02b）→ **仍未确认出灯**（曾 status=5 not found service_id）。
- bd09 距离修正（8b18c32）。

## 5. 未修复 / 阻塞（详见 BUG_TRACKER / OPEN_QUESTIONS）
- 巡航车道不显示：超视距 WS 不下发 lane_arrow（车信未开通）；需工单。导航态车道用 navi drawable mapper（不依赖车信）。
- 巡航红绿灯：lamp status=5（service_id 未找到）→ entity 对齐后待复测；可能仍需服务端 provisioning。
- 导航点击开始闪退：未修（用户要求先闭环红绿灯/车道再修）；crash.log 已可定性。
- 红绿灯代码缺陷：黄闪全暗、countdown/period 不同步、相位耗尽提前隐藏、首相位 UNKNOWN 整体 null、时钟 skew（部分缓解，黄闪未修）。
- Phase3(HD/车道级)/Phase4(硬化/发布) 未做；区间测速自动配对/均速、公网部署未做。

## 6. 接手者行动顺序（用户确认的闭环顺序）
1. 路试确认红绿灯(lamp)可用 → 2. 工单问/申请超视距车信 lane_arrow → 3. 两者就绪后修导航闪退（crash.log 可插队定性）。
- 守保护项与安全红线；改前端先说明影响；后端走新增接口/服务层；密钥不入 git/包；改后跑 build+test 保持绿。

## 7. 证据可信度分级
- 【直接证据】git commits、docs/PHASE0_G0.md、真机探针日志、transcript 用户原话、build/test 结果。
- 【残留记忆】本会话压缩后仍保留的近期上下文（已尽量用 transcript 校验）。
- 【可能丢失】见 OPEN_QUESTIONS"信息缺失"节。