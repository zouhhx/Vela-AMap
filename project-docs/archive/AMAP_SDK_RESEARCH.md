> **【历史调研归档】** 本文为 2026-12-11 项目启动前的选型评估原件（当时尚未拍板「方案 A 全高德 vs 方案 B 混用」）。现已定案采用全高德 `11.3.100`，现行架构、决策与实证坑点请以主目录 `ARCHITECTURE.md`、`DECISIONS_AND_BOUNDARIES.md`、`BUG_TRACKER.md` 为准。

# 高德 Android SDK 调研报告：全高德 vs 高德底图 + 百度巡航混用

> 调研日期：2026-12-11（含二轮补充核实：百度高级服务过期前提 + 高德电子眼坐标/限速字段与巡航/导航车道边界）  
> 信息来源：高德开放平台官方文档（`lbs.amap.com`）+ Velora v3.1.1 现行源码核查  
> 适用范围：纯个人实验版选型评估。**凡涉及真实道路行驶、实车回调触发与准确性的结论，在有车实测前一律标注为【未验证】。**

---

## 0. 关键业务前提更新（2026-12-11 用户确认）

1. **百度现有可用能力现状**：
   - 百度**超视距**（常态道路限速）与**红绿灯**（`static/dynamic_lamp_search`）两项高级试用服务**均已过期**；
   - 百度**巡航车道**依赖车信 `lane_arrow`，属商业收费能力，账号无权限（源码中有解析字段但服务端不下发）；
   - 当前百度侧仅剩**纯 HTTP 小客车巡航**（30s 轮询，提供测速电子眼与区间测速起终点，无道路限速、无红绿灯、无巡航车道）。
2. **本实验版核心目标**：
   - 核心初衷是**防被拍扣分扣钱**（明确知道电子眼在哪里、距离、类型与限速数值，以及区间测速），日常无电子眼路段的道路限速并非硬需求。
   - **由此带来的选型反转**：此前「方案 B 混用」最核心的优势（保住百度超视距道路限速与多方向红绿灯）已随试用过期而不复存在；**「全高德（方案 A）」的性价比大幅上升**。

---

## 1. 先看架构前提：哪些能混、哪些不能混

核查 Velora v3.1.1 源码后，可以明确两条硬工程边界：

1. **不能「高德底图 + 百度导航 SDK」混跑**  
   - 现有 `BaiduNavSource` 采用 `ADD_MAP=false` 方案，本质是让百度导航引擎直接渲染在百度自有的 `TextureMapView` 共享进程级 native GL 上下文中。
   - 一旦把地图底图换成高德 `TextureMapView`，百度导航 SDK 无法把路线/引导渲染到高德地图引擎上。
2. **可以「高德地图（+ 搜索/导航）+ 百度巡航数据」混用，且零 SDK 耦合**  
   - 核查现行源码确认，`BaiduCruiseProvider`、`BaiduHorizonProvider`、`BaiduCruiseApi`、`LampDynamicClient` 全链路均为**纯 OkHttp + Kotlin** 实现，**不含任何 `com.baidu.*` SDK 依赖**。
   - 它们只依赖两个输入：系统定位 `LocationRepository` 的 WGS-84 `GpsSample`，以及服务端 `HORIZON_AK`。
   - 这意味着换高德底图后，无论选哪种方案，都可以**彻底移除百度地图/导航/搜索 `.so`、RxJava 1.3.8、Glide 4.16.0 以及 4 KB 未对齐的 `libapp_BaiduNaviApplib.so`**。

因此，真正需要二选一（或分阶段组合）的路线是：

- **方案 A（全高德）**：高德地图 + 高德导航 SDK（含 `startAimlessMode` 智能巡航）+ 高德搜索；
- **方案 B（高德底图/搜索/导航 + 百度巡航数据混用）**：高德 SDK 负责底图渲染、搜索与导航引导；现有纯 OkHttp `MergedBaiduProvider` 继续负责巡航态限速/电子眼/区间/红绿灯数据。

---

## 2. 高德开放平台个人开发者免费权限、配额与工程限制

以下口径核实自高德开放平台（`lbs.amap.com`）配额、合规与更新日志文档；**最终精确额度与到期规则请以高德控制台「用量管理」实时页面为准**。

| 维度 | 官方规则与限制 | 对 Velora 实验版的影响 |
|---|---|---|
| **账号身份与用途** | 需完成**个人实名认证**（未认证配额为 0）；免费配额**仅限非商业目的**（个人学习、测试、兴趣研究）。商用/上架运营须企业认证并购买商业授权 | 符合“纯个人折腾实验版”定位；**不得作为公开商用版本分发** |
| **基础地图定位服务** | 个人认证免费月配额约 **150 万次/月**，QPS 约 **10 次/秒** | 个人使用极充裕；且 Velora 定位仍可继续由系统 `LocationRepository` 提供，无需依赖高德在线定位 |
| **基础 LBS / 路径规划** | 个人认证免费月配额约 **15 万次/月**，QPS 约 **3 次/秒**（驾车/步行/骑行算路、逆地理编码、坐标转换等共享；导航 SDK 底层算路计入此项） | 个人测试与日常导航足够 |
| **⚠️ 基础搜索服务** | 个人认证免费月配额仅 **5,000 次/月**，QPS 约 **3 次/秒**（关键字搜索 `PoiSearchV2`、周边搜索、ID 搜索、**输入提示 `Inputtips`** 各端共享） | **最紧缺配额**。个人日常够用，但打字联想必须保留防抖（如 300–500ms）且开发联调期间避免高频刷搜 |
| **超额处理** | 个人账号超出免费配额后通常无法直接大规模商用扩容，需控制用量或在控制台确认可用流量包规则 | 实验版需做好请求节流与防抖 |
| **Maven 合包与 16 KB 对齐** | 自 `10.0.700` 起合包策略调整为一体化包（如 `navi-3dmap-location-search` / `navi-3dmap`），已演进至 **V11.2 / V11.3** 系列，并已针对 Android **16 KB 页大小**完成适配 | 相比百度 `carnavi:9.0.2`（`libapp_BaiduNaviApplib.so` 为 4 KB 对齐，依赖 `pageSizeCompat` 兜底），高德新版工程包袱显著更轻 |
| **隐私合规红线** | 8.1.0+ 强制要求：在调用**任何**高德地图/导航/搜索/定位接口前，必须先调用 `MapsInitializer.updatePrivacyShow(ctx, true)` 与 `updatePrivacyAgree(ctx, true)`（及对应组件合规接口） | 漏调会导致 `TextureMapView` 白屏、抛异常或崩溃；实验版启动最前端统一调用 |
| **Key 绑定机制** | Android Key 绑定 **`applicationId`（包名）+ SHA-1 指纹** | 实验版使用独立 `applicationId` 时，须在高德控制台绑定该实验包名 + 本机 Debug/Release SHA-1 |
| **视图与深色底图** | 提供 `com.amap.api.maps.TextureMapView`（支持 Compose `graphicsLayer` 缩放、透明、圆角与羽化动画）；内置 `AMap.MAP_TYPE_NIGHT` / `AMap.MAP_TYPE_NAVI_NIGHT`，也支持自定义 JSON 样式 | 兼容 Velora 主页小地图羽化展开大地图架构与全局深浅色联动 |

---

## 3. 核心能力边界逐项核实（巡航态 vs 导航态 vs 百度巡航）

对照 Velora v3.1.1 的核心产品能力（道路限速、测速电子眼、区间测速、红绿灯、导航 HUD 与语音），逐项核实边界如下：

| 能力项 | 仅高德纯地图 SDK (`3dmap`) | 高德导航 SDK 巡航态 (`startAimlessMode`) | 高德导航 SDK 导航态 (`startNavi`) | 现有百度巡航链路 (`MergedBaiduProvider`) |
|---|---|---|---|---|
| **是否必须引入导航 SDK** | ❌ 纯地图 SDK 无电子眼/限速/巡航能力 | ✅ **必须引入导航 SDK**，通过 `AMapNavi.startAimlessMode(3)` + `AimlessModeListener` 启用（与 `startNavi` **互斥**，必须联网 + 真实 GPS 移动） | ✅ `AMapNavi` 核心引擎；支持**不挂 `AMapNaviView` 的无头导航**（保留自有 `TextureMapView` + 自绘 `Polyline`/车标 + 现有 `NavHud`） | 纯 OkHttp，不依赖地图/导航 SDK |
| **当前道路限速（常态、无电子眼路段）** | ❌ 无 | ⚠️ **核心缺口**：`AimlessModeListener` 仅有电子眼、交通设施、拥堵、统计 4 类回调；无预设路线时常态道路限速经常缺失或仅伴随电子眼附近出现（**【未验证】**） | ✅ `onNaviInfoUpdate(NaviInfo)` 提供当前路名及限速信息（具体 getter 名称随 SDK 版本有差异，以实装 AAR JavaDoc 为准，**【未验证】**） | ✅ 超视距 `HorizonLink.speedLimit` 独立提供当前道路限速（严格区分道路限速与电子眼限速） |
| **测速电子眼（位置 + 距离 + 类型 + 限速数值）** | ❌ 无 | ✅ **原生支持**：`onUpdateAimlessModeElecCameraInfo` / `onUpdateTrafficFacility` 返回 `AMapNaviTrafficFacilityInfo[]`，含经纬度 `getCoorX()`/`getCoorY()`（GCJ-02）、距离 `getDistance()`（米）、限速 `getLimitSpeed()`（km/h）与类型 `getBroadcastType()`（如 `4` 测速/雷达、`28` 监控、`29` 专用道等；完整枚举以实装 AAR 为准，**【未验证】**） | ✅ **原生免费且结构化**：`updateCameraInfo(AMapNaviCameraInfo[])` 返回坐标、`getCameraDistance()`、`getCameraSpeed()`（限速）与 `CameraType` 枚举（`SPEED` 固定测速、`FLOWSPEED` 流动测速、`TRAFFICLIGHT` 闯红灯、`BREAKRULE` 违章、`BUSWAY` 公交道、`EMERGENCY` 应急车道、`INTERVALVELOCITYSTART`/`END` 区间起终点等；**无需像百度那样受 `mAp & 4` 商业权限卡死**，**【未验证】**） | ✅ 仅剩 HTTP 小客车巡航存活（30s 轮询 + 800m 口径 + `PassedCameraTracker` 本地过点淘汰，**【未验证】**） |
| **车道展示 / 车道数据** | ❌ 无 | ❌ **不支持**：官方明确 `showLaneInfo(AMapLaneInfo)` 依赖已算路逐向导航（LNDS），**`startAimlessMode` 巡航模式下不会触发 `showLaneInfo`** | ✅ **原生免费且为结构化数组**：`AMapNaviListener.showLaneInfo(AMapLaneInfo)` / `hideLaneInfo()` 返回 `laneCount`、`backgroundLane`（全部车道）、`frontLane`（推荐高亮车道）与 `getLaneTypeIdArray()`，比百度图片名解码更干净，可直接驱动现有 `LaneGuide`（**【未验证】**） | ❌ 巡航无数据（车信商业收费，有解析字段无下发）；导航端为百度 drawable 图片名解码 |
| **区间测速** | ❌ 无 | ⚠️ **能力不完整**：官方及开发文档明确巡航态无完整预设路径，对区间测速全程控制与平均速度计算不如专业导航模式精准；`AMapNaviTrafficFacilityInfo` 巡航下是否包含区间起终点枚举需以实装 AAR 与实车验证为准（**【未验证】**） | ✅ `updateIntervalCameraInfo(start, end, status)` + `AMapNaviIntervalCameraDynamicInfo` + `CarEnterCameraStatus`（`ENTER`/`LEAVE`）提供起终点、进出状态、剩余距离与区间均速（**【未验证】**） | ✅ HTTP 巡航返回 `rawType 5/9` 起终点，由本地 `IntervalTracker` + `IntervalEngine` 推进（**【未验证】**） |
| **红绿灯与倒计时** | ❌ 无 | ❌ **公开 API 缺失**：巡航态无公开多方向红绿灯倒计时回调 | ⚠️ **标准公开回调缺失**：高德红绿灯倒计时主要在内置 `AMapNaviDriveView` 内部渲染，或属高级/定制权限能力（车机/AIoT 定制协议）；标准公开 `AMapNaviListener` 无直接多方向读秒回调 | ⛔ **已过期**：百度红绿灯高级试用已过期，不再可用 |
| **导航语音播报** | — | SDK 自带语音或监听文本 | ✅ `onGetNavigationText(int type, String text)` 可接管播报文本，直接接入 Velora 现有 **MiMo TTS（`TtsPlayer`）**，无需额外购买高德语音 | — |
| **导航单指拖图 / 退导航复位** | — | — | ✅ 无头模式下底图相机 100% 由我们在自有 `TextureMapView` 上控制，彻底避开百度 `comapi` 私有接口与 `MAP-01` 退出后 POI/拖动失灵顽疾（实现后需真机复测） | — |

### 关键结论汇总（基于用户“防被拍优先”目标 + 百度高级服务已过期）

1. **电子眼位置 + 限速数值**：高德**巡航态**（`startAimlessMode`）和**导航态**（`startNavi`）都能原生拿到电子眼的**坐标、距离、类型与限速数值**（个人免费可用，实车表现【未验证】）；
2. **车道数据**：**巡航态高德与百度免费端均无车道数据**（高德 `showLaneInfo` 不会在 `startAimlessMode` 触发）；但**导航态**高德原生免费提供结构化 `AMapLaneInfo` 数组（比百度图片名映射更干净）；
3. **巡航区间测速**：高德导航态原生完整支持区间测速，但高德纯巡航态对区间测速全程跟踪弱于导航态；百度侧目前唯一存活的纯 HTTP 巡航能提供 30s 轮询电子眼与区间起终点，但同样无道路限速、无红绿灯、无巡航车道。

---

## 4. 坐标系衔接成本实查（WGS-84 / GCJ-02 / BD-09）

核查现有代码确认，**无论方案 A 还是方案 B，坐标系衔接成本几乎为零**：

- **系统定位源**：`LocationRepository` 输出标准 **WGS-84**；
- **高德全链路**：地图渲染、标点、路线、搜索、导航统一使用 **GCJ-02**；仓库现有 `data/map/baidu/CoordUtil.kt` 已内置纯本地离线 `wgs84ToGcj02`，零网络请求、零外部依赖；
- **百度巡航链路（方案 B 混用时）**：
  - `BaiduCruiseApi.kt` 请求参数为 `coord_type=wgs84`、`ret_coordtype=gcj02`；
  - `LampDynamicClient.kt` 请求参数为 `coord_type=wgs84`，内部距离计算已转为 GCJ-02；
  - `BaiduHorizonProvider.kt` 直接消费 WGS-84 定位，向 UI 输出的是路名、限速值、距离标量、灯态与区间状态，不向地图层输出 BD-09 图形坐标；
- **结论**：混用方案**不需要引入任何 BD-09 ↔ GCJ-02 互转**，地图层全链路保持纯 GCJ-02。

---

## 5. 方案对比与落地建议（结合百度高级服务过期后的最新评估）

| 维度 | 方案 A：全高德（当前最推荐） | 方案 B：全高德为主 + 保留百度纯 HTTP 电子眼作可选兜底 |
|---|---|---|
| **电子眼位置 / 距离 / 限速** | ✅ 高德巡航 `startAimlessMode` + 导航 `updateCameraInfo` 全包（可把电子眼坐标画在底图上，实车【未验证】） | ✅ 高德为主，额外保留百度 30s HTTP 巡航用于实车对比或巡航区间测速兜底 |
| **车道展示** | 巡航态无；导航态原生结构化 `AMapLaneInfo` 免费可用 | 与方案 A 完全一致（百度巡航同样无车道） |
| **架构与凭据简洁度** | ✅ **最干净**：彻底去百度，只维护 1 个高德 Key（+ 可选 MiMo Key），代码与设置页极简 | 多保留百度 `BaiduCruiseProvider`（纯 OkHttp，无 SDK）及 `HORIZON_AK` 选填项 |
| **搜索配额风险** | 个人搜索 5,000 次/月（需严格防抖） | 相同 |

### 推荐的渐进式实施节奏

- **Phase 1（先换底图 + 跑通高德巡航电子眼适配层）**：在独立物理副本中移除全部百度地图/导航/搜索 SDK，换上高德 `TextureMapView`（保留小地图羽化展开、实时路况、深浅色底图、主页极简仪表与零百）并接入高德 `AMapNavi.startAimlessMode(3)` 电子眼解析（若选方案 B，可顺手保留纯 OkHttp `BaiduCruiseProvider` 作对照/开关）；
- **Phase 2（再接高德搜索与无头导航）**：接入高德搜索（强防抖保配额）与高德 `AMapNavi` 无头导航（保留自有 `TextureMapView` + 现有 `NavHud` + 结构化 `AMapLaneInfo` 车道 + 电子眼/区间测速 + MiMo TTS）。

---

## 6. 明确标注的【未验证】与实装前待核对项

1. **实装 AAR 后必做静态核对（开工第一步）**：
   - 核对实际拉取的 `com.amap.api` Maven 精确版本号与 Artifact ID（如 `navi-3dmap-location-search` V11.x）；
   - 通过 AAR 字节码 / JavaDoc 核实当前版本 `NaviInfo`、`AMapNaviTrafficFacilityInfo`、`AMapNaviCameraInfo`、`AMapNaviIntervalCameraDynamicInfo`、`AMapNaviListener`、`AimlessModeListener` 的**精确方法签名**，绝不凭记忆硬写；
   - 运行 16 KB 对齐检查确认实验版全部 `.so` 已对齐。
2. **高德控制台实时核对**：
   - 确认当前个人实名账号在控制台「用量管理」中的实际剩余月配额、QPS 与 Key 绑定状态。
3. **实车/真实道路【未验证】清单（当前无车，不得写成已验收）**：
   - 高德 `startAimlessMode` 在真实道路上的电子眼距离精度、常态道路限速有无、区间测速连续性；
   - 高德 `AMapNavi` 真实导航态下的 `updateCameraInfo`、`updateIntervalCameraInfo`、偏航重算、车标平滑跟随与无头模式下手动拖图/回正手感；
   - 高德 `onGetNavigationText` 接入 MiMo TTS 的实车播报延迟、打断与锁屏后台连续性；
   - 百度纯 HTTP/WS 巡航链路本身的真实道路表现（继承自 v3.1.1 未验证项）。
