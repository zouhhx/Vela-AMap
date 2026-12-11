# 百度工单：超视距车信 lane_arrow 开通

> 用途：复制下面正文到百度地图开放平台工单。按用户偏好：精简、陈述口吻，不问文档已写明的字段。
>
> 说明：这是历史工单模板，AK 已脱敏；当前服务权限以百度控制台为准。

---

应用名称：Velora
应用类型：Android App（个人开发者，自用非商用）
服务端 AK：YOUR_SERVER_AK（已开通超视距巡航、红绿灯服务）
地图/导航 AK：YOUR_ANDROID_APP_AK（Android 应用，包名 com.zouhu.speedlimit）

使用场景：Android 自由巡航（无路线规划），通过超视距 WebSocket 获取前方道路数据。

当前现象：
1. WebSocket 鉴权成功（auth status=0），position、link、slope、curvature、warning_info 均正常下发；
2. 但从未收到 lane_arrow（车道箭头/车信）消息；
3. 使用 HTTP 小客车巡航接口（ext_info=20，含 0x10 车信位）时，camera_list 正常返回，但 lane_info 为空。

需求：请协助开通/确认超视距巡航的「车道箭头（车信）lane_arrow」权限。如需补充材料、走商务授权或该能力不对个人开发者开放，请告知具体路径。

---
