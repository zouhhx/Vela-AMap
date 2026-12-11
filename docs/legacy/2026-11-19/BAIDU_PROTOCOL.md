# 百度超视距巡航协议说明

- 文档版本：v0.1（第一阶段调研）
- 查询日期：2026-11-08
- 证据等级标注：【确认】=官方文档明确给出；【待确认】=官方未公开或需开通后/商务确认；【推测】=基于文档的推断
- 主要来源：
  - 接口协议：https://lbs.baidu.com/docs/webapi?title=bvr/cruisebrv/api （页面更新时间 2026-10-26）
  - 服务概览：https://lbs.baidu.com/docs/webapi?title=bvr/cruisebrv/base （2026-10-22）
  - 使用准备：https://lbs.baidu.com/docs/webapi?title=3185
- 抓取方式：官方文档为 JS 单页，正文经浏览器渲染后提取；字段以渲染正文为准。

> 结论先行：本协议在公开文档层面**完整具备**项目所需的"当前道路 + 前方道路级限速"能力（`link.speed_limit` / `speed_limit_type`、`position` 绑路、`path` 拓扑、`camera_list` 电子眼）。但服务为**高级服务，需工单开通**；WebSocket 服务端地址、心跳/重连/超时细节、完整错误码、计费**未在公开文档给出**，列为待确认。

---

## 1. 服务定位与接入方式

- 【确认】超视距巡航 = 行驶/运动状态下，通过在线探路返回前方视距外动静态地图信息；支持**有路线规划（导航）**与**无路线规划（自由巡航）**两种场景。
- 【确认】基于 **WebSocket 长连接**双向交换；终端按固定频率上报位置，服务端推送地图数据。
- 【确认】自由巡航：按 **1Hz** 上报位置；前方预测距离可配置，**建议 2km**。
- 【确认】可返回：全局静态（路线坡度/曲率/限速）、局部路网拓扑、道路类型、**道路限速（km/h，支持小客车与货车）**、实时路况、红绿灯倒计时、动态事件、坡度曲率、**电子眼（测速类返回监控路段限速 km/h）**、车道箭头。
- 【确认】属**高级服务**；概览页明确"如需使用红绿灯倒计时服务请发起工单"。协议页明确 AK 需"通过工单申请开通超视距巡航服务，开通成功后应用中的 websocket 长连接服务权限将被激活"。
- 【确认】官方应用场景包含"车载语音硬件：无导航模式下测速点/拍照点播报、减速提示"与"车载智能屏幕：建议车速、减速提醒、闯红灯预警"——独立测速仪属于其目标场景之一（但**商用展示许可仍需单独确认**，见 API_ACCESS_AND_COST.md）。

## 2. 连接与鉴权（auth）

- 【确认】客户端建立 WebSocket 后发送 `qt=auth` 消息：
  ```json
  { "id":10011111, "qt":"auth", "ver":"1.0", "prt":1, "enc":1, "ts":1696738704000,
    "data": { "ak":"***", "entity_id":"et_123" } }
  ```
  - `ak`：服务端 AK。需在百度开放平台控制台创建**服务端类型**应用获取，并**工单申请开通超视距巡航**。
- 【确认·文档矛盾】"使用准备"页（title=3185）只写"拿服务端 AK→鉴权通过即可使用"，**未提工单**；但本协议页 `ak` 字段明确"通过工单申请开通…权限将被激活"。两页均更新于 2026-10-26。以详细协议页 + 控制台（超视距巡航列于高级服务、需"申请权限/联系我们"）为准：**默认不激活，需工单开通**。此矛盾已列入工单请百度官方澄清。
  - `entity_id`：终端唯一标识。**同一时刻只允许一台终端用同一 entity_id 连接**，重复连接会断开旧连接。
- 【确认】服务端响应 `qt=auth`：`data.status`（0=成功，其他=失败）、`data.message`（错误信息）、`data.ack`（对应请求 id）。
- 【确认】加密可选：`enc=1` 不加密；`enc=2` RSA；`enc=3` AES。
  - RSA 流程：客户端生成 RSA 密钥对，鉴权时 `enc=2` 并上传 urlencode 后的公钥 `rsa_puc`；服务端用该公钥 RSA 加密一个含 `aes_key`/`aes_iv` 的 data 并 base64 返回；客户端 base64decode + RSA 私钥解密拿到 AES 密钥+IV，后续通讯用 AES（`enc=3`）+ base64。
- 【待确认】**WebSocket 服务端 URL（wss://…）公开文档未给出**；协议页仅链接到一个第三方 C++ 示例（github.com/yintaizhou/map-horizon，非官方）。服务端地址需开通后/官方确认，**不得自行编造**。
- 【待确认】心跳机制、断线重连策略、连接超时、服务端主动断开策略：公开协议正文未单列，需官方确认。

## 3. 消息公共字段

【确认】WebSocket body 为 JSON，结构：

| 字段 | 说明 | 必填 | 默认 | 取值 |
|---|---|---|---|---|
| `id` | 消息 id，自增唯一；收发双方都据此判断顺序 | 是 | — | 如 1001 |
| `qt` | 消息类型 | 是 | — | `auth` / `horizon` / `ack` |
| `ver` | 协议版本 | 否 | 1.0 | 如 1.0 |
| `prt` | 编码类型 | 否 | 1 | 1=JSON，2=ProtocolBuffer（**目前仅支持 JSON**） |
| `enc` | 加密方式 | 是 | — | 1 不加密 / 2 RSA / 3 AES |
| `ts` | 毫秒时间戳 | 是 | — | 如 1696738704000 |
| `data` | 消息内容，按 `qt` 解析 | 是 | — | 对象 |

- 【确认】`qt=horizon` 为巡航服务消息，其 `data` 内再细分 loc/route/path/link/position/… 等子类型（见下）。
- 【确认】`qt=ack` 用于确认已收到的消息 id；已收到且无变化的数据不会重复下发。

## 4. 巡航消息类型总表（qt=horizon 下）

【确认】

| 子类型 | 方向 | 含义 |
|---|---|---|
| `loc` | 车→云 | 上报位置 |
| `route` | 车→云 | 上报路线（需百度路线规划/SDK） |
| `path` | 云→车 | 前方局部路网拓扑 |
| `link` | 云→车 | 局部路网属性（道路等级、**限速**等） |
| `position` | 云→车 | 车辆绑路位置 |
| `slope` | 云→车 | 坡度 |
| `curvature` | 云→车 | 曲率 |
| `lane_arrow` | 云→车 | 车道级箭头（车信） |
| `camera_list` | 云→车 | 电子眼 |
| `traffic_light` | 云→车 | 红绿灯 |
| `traffic` | 云→车 | 实时路况 |
| `event` | 云→车 | 动态事件 |
| `warning_info` | 云→车 | 交通警示标牌 |
| `route_info` | 云→车 | 全量路线信息 |
| `ack` | 双向 | 确认消息 |

## 5. 上报位置（loc）

【确认】车辆启动即连接，然后按固定频率（1Hz）上报：
```json
{ "id":1234, "qt":"horizon", "ver":"1", "prt":1, "enc":1, "ts":1696738704000,
  "data": { "loc": { "x":116.324523, "y":40.345612, "ts":1696738704000,
    "coordtype":1, "speed":23, "dir":55, "car_dir":60,
    "link_id":1111111110, "link_offset":11.0, "link_index":1 } } }
```

| 字段 | 含义 | 类型 | 必选 | 取值 |
|---|---|---|---|---|
| `x` | 经度 | double | 是 | -180~180 |
| `y` | 纬度 | double | 是 | -90~90 |
| `ts` | 定位时间 | 毫秒时间戳 | 是 | — |
| `coordtype` | 坐标类型 | int | 否(默认1) | **1=wgs84，3=gcj02，5=bd09ll** |
| `speed` | 速度 | double | 是 | **单位 m/s** |
| `dir` | 方向 | int | 是 | **[0,359]，0=正北，顺时针** |
| `car_dir` | 投影 link 方向 | double | 否 | — |
| `link_id` | 当前所在 link | int64 | 否 | 配合导航 SDK 同步位置 |
| `link_offset` | 当前 link 偏移 | double | 否 | — |
| `link_index` | 当前 link 在导航路线数组下标 | int | 否 | — |
| `match_route_state` | 定位与路线匹配状态 | int | 否 | 如 3=导航绑路、5=巡航绑路 |
| `route_id` | 当前导航路线 id | string | 上传 link_id 时必选 | 须与 route 消息一致，否则该点被丢弃 |

- 【确认】流量：JSON 每条约 200 Byte，1Hz 上报约 **720 KB/小时**。
- 回答任务书问题：速度单位 **m/s**；方向 **0 正北顺时针 [0,359]**；必填 x/y/ts/speed/dir。

## 6. 上报路线（route，导航巡航）

【确认】用百度 webapi/SDK 规划路线后传入，服务端按规划路线探路；**偏航重新规划后需重新传入路线**。
```json
{ "route": { "type":2, "session_id":"…", "mrsl":"…", "route_id":"17128094712920",
  "steps":[], "route_rsp_field":["link","slope"],
  "linkids":[16187785020,…], "linklength":[118,337,…] } }
```

| 字段 | 含义 | 必选 |
|---|---|---|
| `type` | 1=巡航，2=导航 | 是 |
| `route_rsp_field` | 需下发全量路线的哪些信息：link/slope/curvature/traffic/truck_limit | 否 |
| `session_id` | 算路 session 标识（导航 SDK/在线 API 返回） | type=2 必选 |
| `mrsl` | 一次算路中路线唯一标识 | type=2 必选 |
| `steps` | 路线分段（path 为 GCJ02 坐标串） | type=2 必选 |
| `route_id` | 路线唯一标识 | type=2 必选 |
| `linkids` | 导航路线 linkid 序列 | type=2 必选 |
| `linklength` | 各 link 长度（用于判断起点/途经点） | type=2 必选 |

- 【确认】**关键限制**：协议原文"注意官网公版部分字段没有返回，需要通过商务合作获取特定版本"。即**公版路线规划接口无法提供超视距巡航所需的全部路线字段**（如 linkids/linklength/session_id/mrsl 等），需商务合作获取特定版本。这是导航巡航模式的阻塞点。

## 7. 下发局部路网拓扑（path）

【确认】车辆前方出现路口时下发前方道路拓扑。模型：车辆行驶在 **main path**（预测行驶路径，路口优先直行探路）；从 main path 延伸 **sub path**（直接拓扑关系道路）；路口摘取一段作为**脱出 path**（主路延续）。

`data` 含 `version`、`route_id`、`path[]`：

| 字段 | 含义 | 取值 |
|---|---|---|
| `id` | 道路 id | int |
| `pid` | 父级道路 id | int |
| `offset` | 在父道路上的偏移 | m |
| `type` | 道路类型 | 0 可通行 / 1 汇入 / 2 父 path 延续 |
| `is_complex_intersection` | 是否复杂路口（含交叉点内 link） | bool |
| `relative_probability` | 进入该 path 的概率 | double |
| `is_part_of_route` | 是否属于导航路线 | bool |
| `is_last_stub_at_offset` | 是否父 path 最后一个 | bool |
| `turn_angle` | 子 path 与父延长线夹角 | 0-360 |
| `pathclass` | 道路功能等级 | 1-5（附录A） |
| `lanenums2e` / `lanenume2s` | 行驶方向车道数 / 汇入车道数 | int |
| `right_of_way` | 路权 | 0 更高优先 / 1 需让行 / 2 未知 |
| `form_of_way` | 道路形态 | 0 未知 / 1 高速城快 / 2 多车道 / 3 单车道 / 4 环岛 |
| `version` | 局部路网版本；**偏离预测路线后重新生成并下发，版本号增加** | int |

- 【确认】距离计算示例：path8 起点为零点，sub path 在 offset 50m；车在 path8 offset 10m → 前方 50-10=40m 有路口。

## 8. 下发道路属性（link）——道路级限速核心

【确认】`data` 含 `version`、`route_id`、`max_send_length`（最大下发距离，米，示例 2000）、`path[]`、`link[]`。`link[]` 关键字段：

| 字段 | 含义 | 取值 |
|---|---|---|
| `path_id` | 所在 path id | int |
| `link_id` | link id | int |
| `offset` | link 起点在当前 path 的偏移 | double |
| `length` | link 长度 | double |
| `distance_to_pos` | link 起点到车辆距离 | **正=未驶过，负=已驶过** |
| `road_grade` | 道路等级 | 0x00 高速 / 0x01 城市高速 / 0x02 国道 / 0x03 省道 / 0x04 县道 / 0x06 乡镇村道 / 0x08 其它 / 0x09 特服 / 0x0a 轮渡 / 0x0b 步行 |
| `road_name` | 道路名称 | string |
| `pathclass` | 功能等级 | 1-5 |
| `kind` | 道路形态（后两位 hex） | 如 0x0a 辅路 / 0x0f 隧道 / 0x08 桥 / 0x22 立交桥 / 0x17 主辅路出入口 等 |
| `uflag` | 是否城区 | 1 城区 / 0 非城区 |
| `lanenum` / `lanenume2s` | 通行方向车道数 / 反向车道数 | int |
| **`speed_limit`** | **路段限速** | **int，km/h** |
| **`speed_limit_type`** | **限速类型** | **1 现场标牌 / 2 理论限速 / 3 区间限速 / 4 未调查** |
| `shape` | 形状点 | 经纬度数组，**GCJ02** |
| `relative_probability` | 行驶到该 link 的概率 | double |
| `is_part_of_route` | 是否在导航路线上 | bool |
| `ownership` | 所有权 | 0 公有 / 1 私有 |
| `link_index` | 在导航路线数组下标 | int |
| `form_of_way` | 道路形态 | 同 path |

- 【确认】这是项目所需的**完整道路级限速**来源；`speed_limit_type=4` 表示"未调查"，**不能当作不限速**。

## 9. 下发车辆绑路位置（position）

【确认】`data` 含 `route_id`、`version`、`position`：

| 字段 | 含义 | 取值 |
|---|---|---|
| `path_id` | 车辆所在道路 id | int |
| `offset` | 在当前 path 的偏移 | m |
| `speed` | 速度 | **m/s** |
| `dir` | 航向 | [0,360) |
| `gps_loc` / `gps_loc_time` | 上报 GPS 坐标/时间 | GCJ02 / 毫秒 |
| `rectify_loc` / `rectify_loc_time` | 绑路纠偏坐标/时间 | GCJ02 / 毫秒 |
| `link_id` | 当前所在 link | int |
| `link_offset` | 当前 link 偏移 | double |
| **`probability`** | **当前位置置信度** | double |
| `link_dir` | 所在 link 方向 | double |
| **`elevated`** | **是否高架** | **0 非高架 / 1 高架** |

- 【确认】服务端做绑路（含轨迹绑路、主辅路/高架判断），客户端应**优先采用 position 的 path_id/link_id/offset**，而非自己按最近几何距离匹配。

## 10. 电子眼（camera_list）

【确认】静态数据**增量下发**：构造视野时先下发前方约 **2km**，之后每前进约 **200m** 增量下发前方约 200m。`data` 含 `version`、`route_id`、`camera_list[]`：

| 字段 | 含义 |
|---|---|
| `distance_to_pos` | 摄像头到车辆距离（m） |
| `type` | 摄像头类型（1 限速 / 5 区间限速开始 / 9 区间限速结束 / 26 移动测速 / 40 可变限速测速 / 58 车道级测速 等，详见协议） |
| `speed_limit` | **摄像头监控路段限速（km/h）**；type=1 时有值但非必须 |
| `loc` | 坐标（GCJ02） |
| `linkid` / `offset` / `path_id` | 所在 link/偏移/path |
| `angle` | 照射角度（0 正北顺时针 0-359） |

- 【确认】**匹配规则**：camera_list 与 position 必须基于**同一 version + path_id** 匹配计算；可用车辆 offset 变化量对 `distance_to_pos` 实时扣减得到最新距离。
- 【确认】注意：`camera_list.speed_limit` 是**摄像头监控路段限速**，不等同于完整道路级限速（道路级限速取 `link.speed_limit`）。

## 11. 全量路线信息（route_info，导航巡航）

【确认】上报 route 后，服务端可下发路线全量属性：`route_info.link[]` 含 `link_id`/`offset`/`length`/`road_grade`/`shape`/**`speed_limit`**/**`speed_limit_type`**/`traffic_status`/`truck_limit_info`；以及 `slope`/`curvature`（以路线起点为零点）。
- 【确认】导航巡航可由此获得**整条规划路线的限速属性**。

## 12. 其他下发数据（简述）

- 【确认】`traffic_light`：红绿灯灯态/倒计时/置信区间（period），按 timestamp diff 选当前可信灯态；`lamp_status` 11 灭/21 红/22 黄/23 绿/24 黄闪。
- 【确认】`traffic`：拥堵 status 1 畅通/2 缓行/3 拥堵/4 非常拥堵 + 平均车速（km/h）。
- 【确认】`event`：动态事件（type 见附录D：拥堵/事故/管制/封路/施工/能见度等）。
- 【确认】`slope`/`curvature`：按 1m 间隔、相同值合并、1023 占位未知；坡度 `slope=下发值*0.1-51.1`。
- 【确认】`lane_arrow`：车道级箭头，增量下发，需与 position 同 version/path_id 匹配。
- 【确认】`warning_info`：警示标牌（type_code 见附录B）。
- 【确认】`ack`：`data.ack` 为已收到消息 id 数组。

## 13. 道路匹配与限速变化判断（实现要点）

- 【确认】当前道路：用 `position.path_id` + `position.link_id` + `position.offset`（同 version）定位，**不要仅按最近几何距离选路**。
- 【确认】前方道路：沿 `path` 拓扑（main path + sub path + `relative_probability`）向前；`link.distance_to_pos`/`offset` 给出距离。
- 【确认】限速变化位置：比较相邻 link 的 `speed_limit`，结合 `offset`/`distance_to_pos` 计算变化点距离。
- 【确认】高架/主辅路：`position.elevated`、`link.kind`（辅路 0x0a、主辅路出入口 0x17）、`road_grade` 辅助判断。
- 【确认】版本一致性：path/link/position/camera_list/lane_arrow 都带 `version`，偏离路线后 version 增加并重新下发；跨消息计算必须同 version。
- 【推测】自由巡航首次连接后：auth → 持续 loc 上报 → 前方出现路口时下发 path/link/position。服务端是否要求车辆移动才下发，公开文档未明确（概览称"行驶或运动状态"），列为待确认。

## 14. 未公开 / 需官方确认（阻塞项）

| 项 | 状态 |
|---|---|
| WebSocket 服务端 URL（wss://…） | 【待确认】公开文档未给出；不得编造 |
| 心跳 / 断线重连 / 连接超时 / 服务端断开策略 | 【待确认】协议正文未单列 |
| 完整错误码表（除 auth.status） | 【待确认】 |
| 超视距巡航具体计费 / 免费测试额度 / 并发限制 | 【待确认】属高级服务，需工单/商务 |
| 个人开发者能否开通该高级服务（非商用） | 【待确认】需工单审批 |
| 自由巡航是否要求移动状态才下发 | 【待确认】 |
| 导航巡航公版路线缺失字段的具体清单与获取方式 | 【待确认】需商务合作特定版本 |

## 附录（关键枚举）

- `speed_limit_type`：1 现场标牌 / 2 理论限速 / 3 区间限速 / 4 未调查。
- `pathclass`（附录A）：0 未知 / 1 高速 / 2 城市快速路 / 3 国道 / 4 省道 / 5 县道 / 6 乡道（普通道路/内部道路/小路）。
- `coordtype`：1 wgs84 / 3 gcj02 / 5 bd09ll；下发 shape/loc 多为 GCJ02。
- 电子眼 type 关键值：1 限速 / 5 区间开始 / 9 区间结束 / 26 移动测速 / 40 可变限速 / 41 隐蔽限速 / 58 车道级测速。