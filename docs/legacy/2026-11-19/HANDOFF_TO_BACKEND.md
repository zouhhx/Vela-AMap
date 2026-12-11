# HANDOFF 通知书 · 致后端工程师（Phase 0 中断后由前端/全栈接手的工作说明）

- 日期：2026-11-12
- 背景：你在 Phase 0 中途掉线（依赖与 ProbeActivity/ProbeLog 已写、但探针未声明/未出包/未验签名）。此后由我（前端/全栈）接手并完成 Phase 0 收尾 + Phase 1/2 + 巡航回归修复 + 导航整合与修复。本通知说明我做了什么、当前状态、以及需要你 review/接手的部分。
- 证据基线：git（main 分支）。Phase 0 收尾提交 = `01a1bb6`；其后所有改动见下表。测试：Android 83 项 0 失败、backend 166 项 0 失败。
- 说明：本任务为本地代码/文档工作，未调用任何 URL 工具，无代理地址替换。

## 一、你中断后我完成的提交（01a1bb6 之后，按时间序）

| 提交 | 内容 |
|---|---|
| `42d128b` | docs：Phase 0 G0 结论（依据真机探针日志）：授权 OK、快照仅可见时可用、Search/算路/多路线 OK、**B(ADD_MAP=false) 可行**、车道仅 drawable、逐灯/电子眼模拟缺失、navi 内存未完全释放。见 docs/PHASE0_G0.md |
| `540a8f3` | Phase 1/2：搜索→选点→多路线预览→开始导航 UI；BaiduNavSource 真实桥接(NavSource 契约)；LaneDrawableMapper(_gray=非推荐)；NavSentinels(limit500/speed-1→null)；MiMo TTS 后端 /tts 代理+前端播放+设置开关；CruiseViewModel navActive 仲裁 |
| `2e30a2a` | TTS：无网关时直连 MiMo 兜底（手机连不到开发电脑） |
| `2dc1af3` | TTS 改 direct-only（全应用不依赖任何网关） |
| `cd12efe` | 设置：directAk 默认取本地 build key（零配置手机直连）——**修复巡航限速/车道/红绿灯整体消失的回归根因** |
| `69d35e3` | debug 包启动页改回 MainActivity（探针改 adb 唤起，不再劫持 launcher） |
| `532565c` | 导航入口待机（不再自动跑仿真）；搜索改用逆地理编码城市+POI+错误状态 |
| `08fceb0` | 巡航限速回归根因+horizon 车道/红绿灯健壮性+诊断日志；**导航整合进展开地图页**（顶部搜索框、原地规划/HUD，删除独立导航页 NavScreen） |
| `76ff5cb` | 导航：routePlan 前先初始化 navi SDK（排队到 initSuccess）；预览地图 fit 路线范围；路线点已 bd09 不再二次转换 |
| `237b4f3` | 导航：算路起点 WGS84→bd09；地图页内挂载 guideView（GONE）；屏内导航 init/算路状态显示 |

## 二、关键文件与架构（review 重点）

- 契约：`domain/model/NavUiState.kt`（navState/speed/limit/turn/结构化lanes/trafficLight/camera/eta/route/reroute/arrived/tts）。
- 数据源：`data/nav/NavSource.kt`(接口) + `BaiduNavSource.kt`(真实桥接, B 方案) + `SimNavSource.kt`(演示)。
- 车道/哨兵：`data/nav/LaneDrawableMapper.kt`、`NavSentinels.kt`（+单测 NavMappersTest）。
- TTS：`backend/src/tts.js`(MiMo 代理, key 仅 backend/.env) + `data/tts/TtsPlayer.kt`(direct-only) + 设置 ttsEnabled。
- 仲裁：`CruiseViewModel.setNavActive`（导航态抑制巡航胶囊/beep）。
- 巡航数据：`provider/baidu/BaiduHorizonProvider.kt`（加了 lane pathId fallback、traffic 单相 fallback、VeloraHorizon 诊断日志）。
- UI：`CruiseScreen.kt`(导航宿主在展开地图页)、`MapScreen.kt`(MapChrome 搜索/演示入口、route polyline、fit bounds)、`NavSearchScreen.kt`、`NavHud.kt`。
- 保护项（**不要重构/回退**）：主页沉浸模糊(¼快照+双蒙版)、DstOut 边缘溶入、共享元素缩放、zoom 连续(竖16.604/横18)、120fps、三胶囊丝滑入场。

## 三、需要你 review / 接手的部分

1. **backend 网关**：/tts 代理(MiMo)、/cruise、/route、/poi 等；key 管理(.env, 不入 git/包)。当前 App 默认 direct 直连，网关为可选 remote 模式。
2. **超视距/车信授权**：巡航限速(道路级)/车道/红绿灯依赖 horizon WS；若该 AK 未开通超视距/车信则无数据（诊断日志 VeloraHorizon 可定性）。需你在百度控制台确认/开通，或提供已授权 AK。
3. **数据仲裁细化**：导航态超视距降频/暂停、退出恢复的 provider 级实现（目前 UI 级抑制已做）。
4. **Phase 3/4**：HD/车道级、后台续导、离线、包体/发热/弱网硬化、发布签名；真车路测验收（逐灯/电子眼回调）。
5. **review 我的导航桥接**：BaiduNavSource 的 init/算路/guide 生命周期、坐标转换(bd09)、guideView 挂载、内存释放(onDestroy(false))。

## 四、已知开放问题（非阻塞，待真车/授权）

- 巡航道路级限速/车道/红绿灯：取决于 horizon 授权与路段覆盖（已加诊断+fallback）。
- 导航态逐灯倒计时/电子眼：模拟不给，需真车验证 TrafficLightListener/onCameraInfoChanged。
- 导航 HUD 观感/车道 mapper 精度：待真车校准。
- navi 内存 stop 后未完全释放：退出已 onDestroy，长期会话需监控。

## 五、协作边界

- 以当前 main 为基线；**不得重构/覆盖/回退保护前端**；改前端先说明影响与方案。
- 后端新功能走新增接口/服务层/数据适配；契约 NavUiState 为前后端唯一数据约定。
- 密钥不入 git/分发包；direct APK 自用、不外发。
- 改动后跑 build.ps1 + test.ps1（Android 83 / backend 166 保持绿）。