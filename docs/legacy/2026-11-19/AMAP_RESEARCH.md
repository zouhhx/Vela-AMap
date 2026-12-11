# 高德 Android 导航 SDK 研究

- 文档版本：v0.1（第一阶段调研）
- 查询日期：2026-11-08
- 证据等级：【确认】官方文档/javadoc 明确；【待验证】需实测或官方进一步确认；【参考】第三方。
- 主要来源：
  - 智能巡航：https://lbs.amap.com/api/android-navi-sdk/guide/navigation-map/cruise-navi
  - 导航实时数据：https://developer.amap.com/api/android-navi-sdk/guide/navigation-map/navi-info
  - 更新日志：https://developer.amap.com/api/android-navi-sdk/changelog
  - javadoc SimpleNaviListener：https://a.amap.com/lbs/static/unzip/Android_Navi_Doc/com/amap/api/navi/SimpleNaviListener.html
  - javadoc AMapNaviTrafficFacilityInfo：https://a.amap.com/lbs/static/unzip/Android_Navi_Doc/com/amap/api/navi/model/AMapNaviTrafficFacilityInfo.html

> 结论先行（修正版）：高德**并非只有电子眼限速**。导航模式自 **9.6.0** 起提供**路段限速回调** `onUpdateNaviSpeedLimitSection(int speed)`；巡航模式提供**道路设施限速** `AMapNaviTrafficFacilityInfo.getLimitSpeed()` 与电子眼限速。但**前方下一路段限速 / 前方道路拓扑**未见公开证据，自由巡航能否拿到"连续当前道路限速"仍需实测。

---

## 1. 智能巡航（无目的地，Aimless Mode）

- 【确认】入口：`mAMapNavi.addAimlessModeListener(new AimlessModeListener(){…})`；`startAimlessMode(int aimlessMode)`（1=只播报电子眼，2=只播报特殊路段，3=两者），`stopAimlessMode()`。
- 【确认】回调：
  - `onUpdateTrafficFacility(AMapNaviTrafficFacilityInfo[] infos)`：巡航道路设施信息。
  - `onUpdateAimlessModeElecCameraInfo(AMapNaviTrafficFacilityInfo[] cameraInfo)`：巡航电子眼信息。
  - `updateAimlessModeStatistics(AimLessModeStat)`：巡航统计；另有拥堵信息回调。
- 【确认】`AMapNaviTrafficFacilityInfo` 字段：`distance`（米）、`latitude`、`longitude`、`limitSpeed`（km/h）；`getLimitSpeed()` = **道路设施限速速度（公里/时）**。
- 【待验证】巡航模式给出的是"道路设施/电子眼"点状限速，是否等价于"连续的当前道路限速"；以及巡航是否也能触发路段限速回调（`onUpdateNaviSpeedLimitSection` 属于 DriveListener，倾向导航模式）。

## 2. 导航模式路段限速（关键能力）

- 【确认】`AMapNaviDriveListener.onUpdateNaviSpeedLimitSection(int speed)`：**路段限速事件更新**；`speed` 为限速值，**0 则隐藏路段限速信息**；**since 9.6.0**。
  - 这是**当前路段级限速值**，可用于"当前道路限速"显示与超速判断。
- 【确认】更新日志 V9.6.0（2023-01-16）："增加部分道路属性透出；增加超速相关回调"——与上述能力对应。
- 【确认】更新日志 V10.0.600（2024-03-15）："增加**超速脉冲（高级功能）**"——超速提示属高级功能，可能涉及授权。
- 【待验证】是否提供**前方/下一路段限速**与**限速变化点距离**；`onUpdateNaviSpeedLimitSection` 似乎只给当前路段，未见前方拓扑（对比百度 path/link）。

## 3. 电子眼与区间测速

- 【确认】`AMapNaviListener.updateCameraInfo(AMapNaviCameraInfo[] infoArray)`（since 5.0.0）：电子眼类型、是否限速、坐标、距离。
- 【确认】`AMapNaviCameraInfo`：`getCameraType()`、**`getLimitSpeed()`**（电子眼限速值）、`getCameraCoord()`、`getDirection()`。
- 【确认】区间测速（since 6.0.0）：`updateIntervalCameraInfo(startCameraInfo, endCameraInfo, status)`，含自车与区间测速路段位置关系。
- 注意：电子眼限速 ≠ 完整道路限速；道路级限速应取 `onUpdateNaviSpeedLimitSection`（导航）或设施限速（巡航）。

## 4. 其他相关

- 【确认】导航信息 `onNaviInfoUpdate`：当前道路名称、距终点时间/距离等（NaviInfo）。
- 【确认】猎鹰轨迹服务"轨迹道路属性查询"（https://lbs.amap.com/api/track/lieying-kaifa/api/grasproad ）：可查轨迹点所在道路的**道路等级、道路名称、道路限速**，但属**高阶服务**且为**事后轨迹查询**，非实时巡航，不适合本项目实时主线。

## 5. 对任务书问题的逐项回答

| 问题 | 结论 | 等级 |
|---|---|---|
| 智能巡航能否完全隐藏地图 UI | 巡航以数据回调为主，但是否可完全无地图运行需实测 | 待验证 |
| 是否可只调 SDK 获取数据 | 可以，数据通过回调获取 | 确认 |
| 是否必须用高德导航引擎定位 | 导航 SDK 通常用自身定位；巡航能否用外部定位需实测 | 待验证 |
| AimlessModeListener 能否取电子眼限速 | 能，`getLimitSpeed()`（设施/电子眼） | 确认 |
| 是否有完整道路级限速字段 | 导航模式有路段限速 `onUpdateNaviSpeedLimitSection`；巡航为设施限速 | 确认（导航）/待验证（巡航） |
| 有目的地导航能否取下一路段限速 | 未见公开证据 | 待验证 |
| 是否支持自定义超速判断与 UI | 可基于回调自定义；"超速脉冲"为高级功能 | 确认/待验证授权 |
| SDK 是否允许独立测速仪场景 | 需商用授权与场景确认 | 待确认 |
| 授权与收费 | 存在技术服务许可协议；确切金额/是否覆盖导航 SDK 需官方确认 | 待确认 |

## 6. 授权与合规

- 【确认】存在技术服务使用许可协议（https://lbs.amap.com/pages/authorization）与基础服务计费说明（https://lbs.amap.com/pages/base_service_price）；个人/企业认证配额不同。
- 【确认】隐私合规：自 8.1.0 起调用任何接口前须先调 `updatePrivacyShow`、`updatePrivacyAgree`。
- 【待确认】导航 SDK（含巡航/路段限速/超速脉冲高级功能）的商用授权门槛、个人非商用可用性、确切价格、独立测速仪与隐藏地图的合规性。

## 7. 小结

- 高德**导航模式**可满足"当前道路限速 + 自定义超速判断"，且有电子眼/区间测速；**前方道路级限速拓扑**弱于百度。
- 高德**自由巡航**主要给设施/电子眼限速，能否稳定给出连续当前道路限速需实测。
- 若项目核心是"前方道路级限速 + 自由巡航"，百度 WebSocket 超视距巡航数据能力更完整；高德是 SDK 集成度更高的备选，但前方拓扑与巡航道路限速需验证。

## 8. 控制台实测（2026-11-08，个人开发者账号已登录）

> 【实测】登录高德控制台（console.amap.com）直接看到；**未创建任何应用/Key**。

- 账号：开发者类型 **认证个人开发者**（邹怀昕）；授权类型 **未获得技术服务使用许可**（即非商用）；账号信息页注明"仅用于技术开发，不能用于高德商户等用途"。
- 首页计费：当月费用 ￥0.00，含"**个人学习减免**"项；账户余额 ￥0。
- 应用管理：可"创建新应用"。新建应用表单 = 应用名称 + **应用类型（应用类别）**：出行/工具/导航/天气/生活/效率等（这是 App 分类，**不是 SDK 平台**）；**平台/Key 类型在建完应用后添加 Key 时选择**（Android 平台 Key 绑定导航/地图/定位 SDK）。
- 企业认证权益提示：服务配额最高提升 20 倍、解锁企业级 API（高级接口+更高并发）、企业技术支持、优先商务对接。
- 结合官方 FAQ（个人可用除智能硬件定位外所有产品）：**个人账号可建应用并绑定 Android 导航 SDK，无需工单审批**；商用需另行取得技术服务使用许可。
- 仍待验证：导航 SDK 个人 Key 能否完全隐藏地图纯数据运行、智能巡航连续道路限速、前方/下一路段限速。