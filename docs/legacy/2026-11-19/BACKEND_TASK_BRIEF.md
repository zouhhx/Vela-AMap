# 后端任务书 · 地图/导航底座与数据网关（交给后端专家）

- 日期：2026-11-10
- 交接对象：后端工程师（架构/技术栈自选，本文只给目标与边界，不做过度约束）
- 客户端现状：Android（Kotlin+Compose）已有 `SpeedLimitProvider` 抽象 + 仿真/百度HTTP 两个实现；品牌 Velora；超视距/车信权限申请审批中。

## 1. 背景与为什么需要后端
- 目前 Android 端**内嵌百度 AK** 直连 Web API，属客户端持钥的反模式（可被提取、配额难控）。
- 超视距巡航是 **WebSocket 长连接 + 服务端 AK**，心跳/重连/鉴权适合放在服务端维护，再推送给客户端。
- 地图/导航功能（进入地图、搜目的地、路线规划、偏航重算）已规划但暂缓；其 POI/算路/地理编码等服务端能力可**先行建设**，不依赖超视距审批。

## 2. 目标（按价值排序）
1. **数据网关（持钥服务端化）**：服务端持有百度/高德 AK，对 Android 暴露干净的内网/公网 API；客户端不再持钥。代理巡航 `detection/refresh`（含 point_list 组装、坐标转换、节流、缓存）。
2. **超视距 WebSocket 中继**（审批通过后）：服务端维护对百度的 WS（auth/心跳/断线重连/版本管理），把 `path/link/position/camera_list` 归一化为统一道路数据流，经 WS/SSE 推给 App。这是"前方拓扑+连续限速+车道"的核心。
3. **地图/导航服务**（地图功能底座，可现在做）：目的地搜索（输入提示+POI）、驾车路线规划、地理/逆地理编码、坐标转换；路线结果 enriched 供导航模式使用。
4. **统一道路数据模型**：服务端输出 provider-agnostic 的 RoadData（roadId/pathId/speedLimit/speedLimitType/lanes/cameras/interval/confidence/version/ts），客户端 `SpeedLimitProvider` 直接消费，厂商字段不渗透 UI。

## 3. 客户端对接契约（建议，专家可调整）
- REST：`POST /cruise/detect`、`POST /cruise/refresh`（body: 轨迹点+速度+朝向）；`GET /poi/tips?kw=`、`GET /poi/search`、`POST /route/driving`、`POST /geocode`、`POST /coord/convert`。
- 流式：`WS /stream/road`（或 SSE）推送归一化 RoadData + 连接状态。
- 鉴权：客户端用自有 token（非厂商 AK）；厂商 AK 仅存服务端。
- Android 侧已有 `SpeedLimitProvider` 接口与统一模型，新增一个 `RemoteProvider` 实现即可接入，UI 零改动。

## 4. 边界与前提（轻量，非禁止清单）
- 个人非商业自用；遵守厂商许可（不爬取/不逆向）；AK 与配额服务端管理。
- 坐标系（WGS84/GCJ02/BD09）转换在服务端统一处理。
- 超视距中继依赖审批通过 + 官方 wss/心跳/错误码文档（ currently 未公开，获批后取得）；其余（网关/地图服务）不依赖审批，可立即开工。

## 5. 验收
- 客户端移除内嵌 AK 后仍能经网关拿到电子眼/车道/限速（审批前为基础巡航数据）。
- 地图底座：搜目的地→算路→返回可导航路线 payload，联调通过。
- 审批后：WS 中继稳定推送前方拓扑+连续限速+车道，断线自动重连。
- 提供接口文档 + 部署说明 + 最小联调示例。

## 6. 参考
- 客户端架构：`docs/ANDROID_ARCHITECTURE.md`；数据源论证：`docs/FALLBACK_ANALYSIS.md` §9；超视距协议：`docs/BAIDU_PROTOCOL.md`；百度巡航接口：`docs/API_ACCESS_AND_COST.md` §1.3。