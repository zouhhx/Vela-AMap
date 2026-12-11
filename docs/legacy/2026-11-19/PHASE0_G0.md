# Phase 0 · G0 技术验证结论（真机探针日志分析）

- 日志来源：velora-probe-20261112-152759.log（用户真机回传）
- 设备：samsung SM-S9210 / Android 16 (sdk 36) / arm64-v8a
- 包体：125,995,597 B ≈ 120 MB（arm64 单 ABI）
- 签名 SHA1：BB:27:23:23:0A:06:55:5D:F9:51:2F:D4:F2:FE:07:26:CC:9F:D1:5E（与 debug keystore 一致）
- 结论：**G0 通过，导航宿主选 B（ADD_MAP=false + 自有地图 + 自研 HUD）**

## 逐项结论（证据 → 判定）

| 项 | 日志证据 | 判定 |
|---|---|---|
| 授权/初始化 | `onAuthResult status=0 …success`；`initSuccess sdkVersion=9.0.0` | 通过（个人 AK 已生效，Android 16 可用） |
| 地图快照(¼模糊依赖) | visible 时 `#1 39ms / #4 16ms / #6 55ms ok`；hidden/idle 时 `#3 6693ms / #5 14943ms` | 可行，但**仅地图可见时快照**；隐藏/空闲会 stall → 保留 timeout+reveal fallback |
| Search/Sug/POI/UID | `POI error=NO_ERROR total=93`、`SUG NO_ERROR count=10`、uid 齐全 | 通过 |
| 算路/多路线/ polyline | `MSG_SUCCESS tabs=3 pathSets=3`、path points 359/403/440、`limits=[]` | 通过；**路线规划不含限速**(limits 空) |
| A 宿主 | viewTypes 含 `MapView=1,MapSurfaceView=1`；ourTextureMap `shown=false` | A 自带地图、隐藏我们的地图 → 不选 |
| B 宿主 | viewTypes **无** MapView；`mapManager.getMapView attached=false`；ourTextureMap `shown=true` | **B 可行**：不建自有地图，我们的 TextureMapView 保持可见 → 选 B |
| 车道 | `lane action=SHOW count=3 res=nsdk_ic_lane_turn_left_90_gray,…_gray,nsdk_ic_lane_turn_right_90` | **仅 drawable 名，无结构化方向/推荐**；启发式：`_gray`=非推荐、非 gray=推荐；方向从名字解析(turn_left/turn_right/straight/2cross_*) → 做 mapper+降级 |
| 红绿灯 | 仅 `remainLights=14/13` 计数；无逐灯 color/countdown 回调 | 模拟导航不给逐灯详情 → 缺口；真车复测 / 巡航态回退超视距 |
| 电子眼 | `cameras count=null` | 模拟导航无电子眼回调 → 缺口；真车复测 / 回退超视距 |
| 限速/车速哨兵 | `speed=0 limit=500`、`speed=-1 limit=0` | 500/-1/0 视为 unknown → 映射 null |
| 内存 | 基线 PSS 192–294MB；导航峰值 524–575MB；stop 后 463–483MB（未完全释放） | 旗舰可用(avail≈3.3GB)；**退出需释放 navi**；低端机监控 |
| 生命周期 | A/B stop 后 `destroyed; our TextureMapView restored` | 通过 |

## 缺口与对策（进入 Phase 1/2 处理）
1. 结构化车道：drawable 名启发式 mapper（gray=非推荐）+ 超视距结构化车道降级；契约 lanes 保持结构化。
2. 逐灯倒计时/电子眼：模拟不给 → Phase 2 真车复测 TrafficLightListener/相机回调；巡航态回退超视距；导航态缺失时胶囊隐藏（不造假）。
3. 限速：路线规划 limits 空 + limit=500 哨兵 → 以 navi speed 回调/超视距为准，unknown 映射 null。
4. 快照 stall：仅可见时快照 + timeout fallback（已有）。
5. 内存：退出导航释放 navi manager；Phase 4监控发热/耗电。
6. 包体 120MB：Phase 1/4 定 ABI split / navi so 按需加载；直接 APK 不用 AAB。

## Phase 1 已启动
- main 已 fast-forward 到 `01a1bb6`（Map-Navi 9.0.2 + debug 探针），构建成功、77 单测 0 失败。
- 下一步：Search/路线预览 UI + navi 桥接(NavSource) + 数据仲裁 + MiMo TTS。