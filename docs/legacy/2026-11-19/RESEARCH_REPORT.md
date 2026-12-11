# 第一阶段技术可行性调研报告（执行摘要）

- 文档版本：v0.1
- 查询日期：2026-11-08
- 产品目标：独立 Android GPS 智能限速测速仪（自由巡航 + 导航巡航 + 前方道路级限速 + 超速监测，无地图展示）。
- 阶段定位：**技术可行性研究**。本阶段只调研与交付文档，未编写 App 业务代码。

---

## 1. 一句话结论

**核心数据能力（前方道路级限速 + 自由巡航）在公开文档层面只有"百度超视距巡航（WebSocket）"完整具备；但它是需工单开通的高级服务，个人非商用可用性、计费与商用展示许可均未公开——真正的阻塞是权限/商务，而非技术。建议先向百度官方确认开通与授权，再进入接口 Demo；高德导航 SDK 作为集成度更高的备选。**

## 2. 关键发现

1. **百度超视距巡航（WebSocket）**【确认】
   - 完整道路级限速：`link.speed_limit`（km/h）+ `speed_limit_type`（1 标牌/2 理论/3 区间/4 未调查）；前方 `path` 拓扑；`position` 服务端绑路（含 `probability` 置信度、`elevated` 高架）；`route_info` 全量路线限速；`camera_list` 电子眼。
   - 自由巡航 1Hz 上报、建议预测 2km；速度单位 **m/s**，方向 0 正北顺时针。
   - 属高级服务，AK 需**工单开通**；导航巡航公版路线**缺字段需商务合作**。
   - 未公开：wss 服务端地址、心跳/重连/超时、完整错误码、具体计费。
2. **百度小客车巡航API（HTTP）**【确认】
   - `api.map.baidu.com/api_cruise/v1/detection|refresh`，AK 鉴权，有配额体系；但返回 `speed_limit` **仅在电子眼段**，**无道路级限速字段** → 不满足核心需求。
3. **高德导航 SDK**【确认 + 待验证】
   - 导航模式自 9.6.0 有**路段限速回调** `onUpdateNaviSpeedLimitSection(int speed)`（0=隐藏）；巡航有道路设施限速 `getLimitSpeed()`、电子眼/区间测速。
   - **前方/下一路段限速、前方拓扑无公开证据**；自由巡航连续道路限速、隐藏地图、授权需实测/确认。
4. **腾讯**【有限调查】导航 SDK 存在，营销提到"限速"，但无公开道路级限速接口/巡航模式证据，暂不首选。
5. **商用授权**【确认门槛存在】百度技术服务授权基础版 5 万/年、尊享版 10 万/年（公司主体；扶摇计划初创 180 天免费）；高德有许可协议。个人非商用边界均需官方确认。

## 3. 可行性判定

| 需求 | 判定 |
|---|---|
| 自由巡航 + 前方道路级限速 | 技术可行（百度超视距巡航），**授权/开通待确认** |
| 导航巡航 + 当前道路限速 | 技术可行（百度 / 高德），百度公版路线缺字段需商务 |
| 仅电子眼限速播报 | 可行且更易（百度 HTTP / 高德巡航），但非本项目核心 |
| 个人开发者合法商用 | **未确认**，最高优先级阻塞 |

## 4. 建议路线

1. **P0 阻塞先行**：按 `API_ACCESS_AND_COST.md` 咨询清单向百度工单/商务确认 A1–A5（个人开通、计费、转发、展示许可、wss/心跳）。**未确认前不写 Demo。**
2. 若百度可开通 → 进入第二阶段：Kotlin + OkHttp WebSocket 最小验证 Demo（真实 GPS → 鉴权 → loc 上报 → 解析 path/link/position → 提取限速 → 调试界面 + JSONL 日志），真实道路验收。
3. 若百度个人/商用受阻 → 评估高德导航 SDK 备选（验证巡航道路限速、前方能力、授权），或调整产品定位（如仅导航模式当前限速 + 电子眼）。
4. 架构保持 `SpeedLimitProvider` 抽象，不提前绑定厂商；协议字段不渗透 UI。

## 5. 本阶段交付物

- `PROJECT_STATUS.md` — 状态总览
- `docs/BAIDU_PROTOCOL.md` — 百度协议完整说明
- `docs/API_ACCESS_AND_COST.md` — 权限/成本 + 百度咨询清单
- `docs/AMAP_RESEARCH.md` — 高德研究
- `docs/PROVIDER_COMPARISON.md` — 可行性对比
- `docs/OPEN_QUESTIONS.md` — 待解决问题
- 本报告 `docs/RESEARCH_REPORT.md`

## 6. 尚未做（按任务书留待后续阶段）

- 接口最小验证 Demo（需开通确认后）。
- `ANDROID_ARCHITECTURE.md` / `TEST_PLAN.md`（架构与测试计划，研究确认后再定）。
- 任何完整 App 代码。

## 7. 主要来源

- 百度协议 https://lbs.baidu.com/docs/webapi?title=bvr/cruisebrv/api
- 百度概览 https://lbs.baidu.com/docs/webapi?title=bvr/cruisebrv/base
- 百度使用准备 https://lbs.baidu.com/docs/webapi?title=3185
- 百度小客车巡航 https://lbs.baidu.com/docs/webapi?title=api_cruise/passenger-car-cruise-base
- 百度授权 https://lbsyun.baidu.com/cashier/auth
- 高德智能巡航 https://lbs.amap.com/api/android-navi-sdk/guide/navigation-map/cruise-navi
- 高德导航实时数据 https://developer.amap.com/api/android-navi-sdk/guide/navigation-map/navi-info
- 高德更新日志 https://developer.amap.com/api/android-navi-sdk/changelog
- 高德 javadoc https://a.amap.com/lbs/static/unzip/Android_Navi_Doc/com/amap/api/navi/SimpleNaviListener.html
- 腾讯导航 https://lbs.qq.com/mobile/AndroidNavigationX/guide/summary