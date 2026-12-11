# Velora 后端交付与接入

日期：2026-11-10。对应 BACKEND_TASK_BRIEF.md。

## 交付范围

- Node.js 24+、原生 ESM，无 npm 第三方运行依赖。启动入口 `backend/src/server.js`。
- 百度基础巡航 detection/refresh、服务端组装轨迹、客户端自有 Bearer token、统一 RoadData。
- 百度输入提示、POI 搜索、轻量驾车算路、正/逆地理编码；统一 GCJ02 输出。
- 本地 WGS84/GCJ02/BD09 近似转换；不是官方测绘精度服务，结果明确标记 `local-approximation`。
- 基础巡航结果可经 SSE 下发。此 SSE 转发 HTTP 巡航结果，**不是百度超视距 WebSocket 中继**。
- Android RemoteProvider；AK 仅由后端持有。主页布局、仪表、车道组件、主题不因本任务重写。

**尚不能承诺**：未获批车信、超视距持续道路限速/拓扑、区间测速起终点自动配对与均速、导航 SDK 的实时引导/绑路/偏航检测。重新算路可再次调用 `/route/driving`；是否偏航由未来导航模块判断。

## 本地启动

```sh
npm --prefix backend test
npm --prefix backend start
```

不需要 `npm install`。复制 `backend/.env.example` 到 `backend/.env` 并填写私密配置；已有 `.env` 时不要覆盖。此交付已将原客户端开发 AK 迁入本机 `.env`，并生成独立随机网关 token；正文和日志不记录其值。

| 环境变量 | 用途 / 默认 |
|---|---|
| `BAIDU_AK` | 百度服务端类型 AK；需启用相应 API，配置服务端出口 IP 白名单 |
| `GATEWAY_TOKEN` | 独立私密 token，32–256 个非空白字符；不能填厂商 AK |
| `HOST` | 默认 `127.0.0.1`，只允许本机接入 |
| `PORT` | 默认 `8787` |
| `UPSTREAM_REQUESTS_PER_MINUTE` | 所有接口共享的本实例上游预算，默认 90 |
| `UPSTREAM_TIMEOUT_MS` | 单次上游超时，默认 8000ms |

生成新 token 可用 `node -e "console.log(require('node:crypto').randomBytes(32).toString('base64url'))"`，然后手动配置两端。未配置网关 token 时拒绝启动；未配置 AK 时可用 health/坐标转换，其余上游功能返回 503。

### 手机接入与部署

- 推荐网关置于自有服务器、HTTPS 反向代理之后。Node 默认监听回环，公网仅开放 HTTPS 代理入口；代理读取超时应允许 SSE，禁用 SSE 缓冲。服务端 AK 白名单填写服务器出口 IP。
- 不附带免费公网转发隧道，不替用户购买主机/域名或发布密钥。不启用宽泛 CORS，也不信任客户端提交的上游地址。
- USB 调试可运行 `adb reverse tcp:8787 tcp:8787`，调试 APK 使用 `http://127.0.0.1:8787`；仅回环地址允许开发用 HTTP。正式设备访问使用 HTTPS，避免裸 HTTP 传输精确位置与 token。
- Android 演示控制台中填写网关地址、网关访问令牌，启用网关并允许真实定位。不要再填写百度 AK。token 不内嵌 APK，手机配置数据不应进入系统备份。
- 每个运行实例一个 token，定位会话使用独立 `sessionId`；这是个人单实例服务，不是多租户平台。多个副本不会共享限流、缓存或 SSE；当前按单实例部署。
- 退出终端会结束服务。生产使用系统服务/容器进程管理，HTTPS 代理和系统环境安全配置由部署方负责；此交付不改系统防火墙、代理或账户权限。

## 公共接口规则

除 `GET /health` 外均需：

```http
Authorization: Bearer <GATEWAY_TOKEN>
Content-Type: application/json
```

所有 POST body 为 JSON，上限 64 KiB。未知值使用 `null` 或空数组，不等于无电子眼/不限速。经纬度一律使用对象 `{latitude, longitude}`，距离米、速度 m/s、限速 km/h、时间戳毫秒。`coordType` 支持 `wgs84` / `gcj02` / `bd09`，输入默认 `wgs84`。

错误：

```json
{"error":{"code":"UNAUTHORIZED","message":"A valid gateway bearer token is required"}}
```

| HTTP | 常见含义 |
|---|---|
| 400 | JSON/字段/坐标/GPS 时效不合法；重复 query 参数 |
| 401 | token 缺失或错误 |
| 404 | 路径或方法不支持 |
| 409 | 同一会话收到比已提交位置更旧或相同的时间戳 |
| 413 / 414 / 415 | body/URL 过大或非 JSON、压缩 body |
| 429 | 巡航节流或总额度限制，遵守 `Retry-After` 秒数 |
| 502 | 厂商拒绝、权限/配额不足、坏响应、网络异常 |
| 503 | 未配置 AK、并发/会话/流数量超限 |
| 504 | 上游超时 |

错误不透传厂商 message、AK、token、上游 URL。无请求体、精确轨迹或密钥访问日志。配置/进程启动错误仅输出不含密钥的说明。

### 1. 状态

- `GET /health` → `{"status":"ok"}`：只证明网关进程响应，不证明厂商可用。
- `GET /capabilities` → schemaVersion 和真实能力标记。`continuousSpeedLimit=false`，`lanes=permission-dependent`，超视距为 `awaiting-approval-and-official-protocol`。

### 2. 巡航

`POST /cruise/detect`：启动/偏航/失败后重新探路。

`POST /cruise/refresh`：持续巡航；网关无成功探路状态时自动改用 detection，不伪造上游会话。

```json
{
  "sessionId":"unique-per-cruise-session",
  "coordType":"wgs84",
  "points":[
    {"latitude":31.97,"longitude":118.80,"speedMps":10,"bearingDeg":90,"accuracyM":5,"timestampMs":1794270000000}
  ]
}
```

示例时间仅展示格式，调用必须换成当前时间。轨迹 1–25 点、由旧到新、时间严格递增；最新点不超过 15 秒，全部点不超过 120 秒，不接受未来超过 5 秒的时间。sessionId 1–64 位字母/数字/`_`/`-`。手机与服务端需正常校时。

网关对上游请求最低间隔 3 秒，**跨 sessionId 共用**，更换会话不能绕过；相同请求 3 秒内合并/复用，不拿上一位置的结果冒充新位置。失败不缓存。缓存上限 256 项，并发上游最多 16；会话最多 128、10 分钟不活跃过期。预算仅计算实际上游调用，不对失败自动循环重试。

响应：

```json
{
  "schemaVersion":1,
  "coordType":"gcj02",
  "road":{
    "roadId":null,"pathId":null,"roadName":null,
    "speedLimit":null,"speedLimitType":null,
    "cameras":[],"lanes":[],
    "cameraAhead":false,"cameraType":"OTHER","distanceToCameraM":0,
    "interval":{"phase":"NONE","distanceToStartM":0,"traveledM":0,"elapsedS":0,"avgKmh":0,"lengthM":0},
    "confidence":0,"dataVersion":null,"timestampMs":1794270000000,"isValid":true
  },
  "capabilities":{"continuousSpeedLimit":false,"lanes":"permission-dependent"}
}
```

`capabilities` 上例为节选。timestampMs 保守使用最新定位的观测时间，不用请求完成时间延长旧定位寿命；上游完成时定位已超 15 秒则返回失效空数据。无预测路线 `isValid=false`。基础巡航没有道路级 ID/置信度，不把 route_id 冒充 roadId；confidence=0 表示未知，不是低置信度绑路结果。

- Camera：`{type,speedLimit,priority,latitude,longitude,linkId,offsetM,distanceM}`；type 为 `SPEED/MOBILE/INTERVAL/OTHER`。低速监测不当作超速测速点。未知/0 限速 → null。
- Lane：`{directions:["STRAIGHT"],validityPeriod:null}`；方向与 Android LaneDirection 一致，右→左的厂商数组转为左→右。未知码 → EMPTY，不猜左右转。未获得有效时间协议时不伪造时间段。
- `speedLimit` 是预测路径上测速电子眼的点状限速，**不是连续当前道路限速**。距离无上游有符号距离时使用 GCJ02 球面直线估算，不是沿道路剩余距离；不能凭此可靠判断高架/辅路或完成区间配对。
- INTERVAL 仅表示存在区间类设施，intervalTracking=false；当前没有可靠起终点/已进入区间状态。正式道路验收需特别复核区间设施的展示语义。

### 3. SSE

`GET /stream/road?sessionId=<same-session-id>`，仍用 Authorization 请求头，token 不放 URL。

```text
event: status
data: {"connection":"CONNECTING"}

event: road
data: {"schemaVersion":1,"coordType":"gcj02","road":{...},"capabilities":{...}}
```

POST 巡航后仅向同 sessionId 的流广播；每 5 秒注释心跳，超过 15 秒未得到有效新数据则推失效空 RoadData/OFFLINE。最多 8 个连接，慢消费者关闭。不缓存 SSE 历史，不支持断线事件重放；重连后下一次 POST 推送最新数据。浏览器原生 EventSource 不能自定义 Authorization，使用 fetch 流或支持 header 的客户端。

### 4. 地图底座

| 请求 | 参数 | 返回 |
|---|---|---|
| `GET /poi/tips` | `kw` 必填，`region` 默认全国 | `coordType,items` |
| `GET /poi/search` | `kw,region` 必填；`page=0..50`，`pageSize=1..20` | `coordType,total,page,pageSize,items` |
| `POST /route/driving` | `origin,destination,coordType`，可选 `waypoints` 至多 5 点 | `schemaVersion,coordType,routes,capabilities` |
| `POST /geocode` | `{mode:"forward",address,city?}` | `coordType,location,confidence,precise,level` |
| `POST /geocode` | `{mode:"reverse",location,coordType}` | `coordType,location,address,components` |
| `POST /coord/convert` | `{from,to,points:[{latitude,longitude}]}`，1–100 点 | `coordType,method,points` |

POI item：`{id,name,address,province,city,district,location}`。行政区提示可能无 location，不可直接算路，先进一步搜索取得坐标。

驾车：每条 route 含网关生成的 routeId、distanceM、durationS、steps、geometry、navigationReady、beyondVisualRangeReady。step 含 instruction（去除 HTML 标签）、distanceM、durationS、direction、turn、start/end、geometry、speedLimit=null。重复步骤接缝点去重；无可用几何不声称 navigationReady。

`navigationReady` **仅表示有可供后续导航模块使用的分段几何**，不是内建完整导航。routeId 是网关标识，不可代替百度超视距的 route_id/mrsl/session_id/linkids/linklength；公版轻量算路不提供完整超视距导航参数。POI 缓存 30 秒、路线 5 秒、地理编码 60 秒；内存短缓存，不建立或持久化厂商地图数据库。

## 最小联调

服务启动后，在项目根目录运行：

```sh
npm --prefix backend run smoke
```

读取本机 `.env` 的 token；可用 GATEWAY_URL 指向自有 HTTPS 网关。示例按公共地点坐标执行输入提示→POI→算路、正逆地理编码、坐标转换、基础巡航，各调用一次；会消耗少量真实 API 配额，只输出计数/能力，不输出密钥或轨迹明细。轨迹为接口连通性测试，不是实际行驶记录。

## 验证记录与限制

- 后端 163 项自动化测试全部通过；Android 38 项单元测试通过，debug/release 构建成功。
- 与交接前备份比较，主页、组件、主题、资源和原型共 48 个受保护文件逐字不变；仅演示控制台的数据源配置区替换为网关配置。
- 可安装的调试 APK：`dist/Velora-gateway-debug.apk`。原 `dist` 中的 APK 保留不覆盖；不要误用旧版本进行网关联调。
- 新 debug/release APK 已检查未包含原硬编码 AK；release 构建产物未签名，不作为可直接安装的交付包。

2026-11-10 本机真实百度 AK 联调：输入提示 10 项、POI 20 项、驾车路线 1 条/22 个步骤；正逆地理编码成功；基础巡航 isValid=true、电子眼 6 个、车道 0 条。结果只反映此次公共地点样本。车道缺失与既有个人基础权限实测一致，接口不能保证所有地点的覆盖率。

Android 真机/模拟器 UI 尚未验收：当前 adb 无连接设备，也无可用 AVD。单测/构建/静态文件哈希不能替代真实 GPS、断网、后台存活与道路实测。

## 超视距后续接入条件

取得官方批准、wss 地址、心跳/超时/错误码/配额和版本协议后，才实现真实百度 WS 鉴权、重连和增量合并。必须按同 version/pathId/position 对齐 link/camera/lane，偏航切版本清理旧路网。当前不使用第三方示例猜地址，不模拟鉴权成功或持续道路限速。相关已确认/待确认项见 BAIDU_PROTOCOL.md §14。

## 备份与回滚

交接前全目录备份（823 个文件，含原 APK、源码、构建文件和资源）：

`<workspace>-before-backend-20261110-122319.zip`

SHA-256：`bd906360609849629436dcd51b364d90af338b37356657573d4b9e49bced5978`

逐文件摘要在相邻 `SpeedLimitMeter-before-backend-20261110-122319.manifest.json`。已验证 ZIP CRC、每项 SHA-256 与交接前磁盘文件一致。回滚时先停止构建/服务，把当前项目整个移到另一个目录留存，再将 ZIP 中的 SpeedLimitMeter 解压到 <workspace>；不要直接覆盖目录，以免残留本次新增文件。

备份和旧 APK 仍包含原开发 AK，需仅本地私密保存；新的后端 .env 包含服务器 AK 和网关 token，不能发布/上传/提交。原 AK 曾内嵌客户端，建议在百度控制台轮换并收紧服务端 IP 白名单；本次不会擅自吊销现有 AK。
