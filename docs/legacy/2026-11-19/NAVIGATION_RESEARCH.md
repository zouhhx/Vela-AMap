# Velora 导航能力技术预研报告

> 研究日期：2026-11-12  
> 范围：只做技术研究与方案设计。本轮不修改源码、Gradle、依赖、SDK、UI，也不发起任何真实 AK 请求。  
> 结论来源：百度地图开放平台官方文档、官方 Maven 产物 `BaiduMapSDK_Map-Navi:9.0.2` / `carnavi:9.0.2`（用 `javap` 核对类、方法、字段），以及当前 `<workspace>` 源码。

---

## 0. 核心结论（先回答你最关心的问题）

**会比现在的超视距接口更丰富，但不是“全方位更强”，尤其车道数据存在关键缺口。**

| 数据类别 | 当前超视距 WS | 百度专业导航公开 API | 结论 |
|---|---|---|---|
| 路线 / ETA / 剩余距离 / 剩余时间 | 没有 | 有：`onRemainInfoUpdate`、`BNRoutePlanItem.passTime/length`、`BNaviResultInfo` | 导航明显更强 |
| 逐转引导 / 当前路名 / 下一条路 | 部分（只有车道箭头） | 有：`onRoadNameUpdate`、`onGuideInfoUpdate(BNaviInfo)`、`getNextGuideText` | 导航明显更强 |
| 电子眼 | 有：`camera_list`（类型、限速、坐标、偏移） | 有：`onCameraInfoChanged(List<BNCameraInfo>)`（type、dist、priority、iconId、speedLimit、LatLng） | 导航是路线相关、更适合导航态；覆盖需实测 |
| 当前道路限速 / 超速 | 有：`link.speed_limit` | 有：`onSpeedUpdate(speed, speedLimit)`、`onOverSpeed` | 导航更适合导航态 |
| 红绿灯状态 / 倒计时 | 有：`traffic_light`（多周期、period、timestamp） | 有公开监听：`IBNRouteGuideManager.setTrafficLightListener` → `BNTrafficLight`（颜色、倒计时、闪烁、方向） | 两者都有；导航数据更“已解析”，覆盖/授权需实测 |
| 结构化车道（车道数、每车道方向、推荐车道） | 方向有：`lane_arrow`；推荐车道无 | **专业导航 `onLaneInfoUpdate` 只给 `BNavLineItem.getResName()/getDrawable()`，没有结构化车道模型** | **导航不能直接喂现有 LaneGuide；超视距反而更适合自定义车道 UI** |
| 车道数 / 推荐车道 / 可用车道 | 车道数可从 `link.lanenum` 获取；推荐/可用无 | `BNLaneInfoModel` + `RGLineItem` + `BNLaneAction` 是结构化的，但只在 **TLCruiser 巡航页** 的 `ITLCruiseDataListener` 中开放，不是专业导航 | 需要区分“巡航结构车道”和“导航车道图” |
| 路况 / 拥堵 / 道路事件 | 没有 | 有：`onRoadConditionInfoUpdate`、`onHeavyTraffic`、`getForwardRoadEvent` | 导航更强 |
| 偏航 / 重新规划 / 多路线 | 没有 | 有：`onStartYawing`、`onYawingSuccess`、`onRouteForceSwitch`、多路线与 `selectRoute` | 导航更强 |
| 道路等级 / link 属性 | 有：`link` 的 `road_grade`、`lanenum` 等 | `BNRouteLinkInfo` 公开结构存在，但主要通过 `RouteLinkDataListener` 的 `Bundle` 暴露，具体键值和可用性需原型确认 | 超视距在道路属性上仍有价值 |

**一句话结论：**
1. **导航 SDK 能提供更完整的路线、ETA、逐转、路况、电子眼、限速、红绿灯数据**，且这些数据是“路线相关”的，适合导航态；  
2. **专业导航没有把结构化车道数据开放给第三方**，只给一张渲染好的车道图（`BNavLineItem` 的 drawable/resName）。因此现有 `LaneGuide` 这类自定义结构化车道 UI，在导航态无法直接由专业导航 SDK 驱动；**超视距的 `lane_arrow` 或 TLCruiser 的结构化车道反而更合适**；  
3. 百度导航 SDK 不是“在现有地图上叠加一个导航层”，**它会替换现有地图 SDK**（`BaiduMapSDK_Map:8.2.0` 必须移除，改用 `BaiduMapSDK_Map-Navi:9.0.2`），并自带一套导航 View/地图/UI；  
4. 推荐采用 **混合架构**：搜索、路线预览、地图浏览继续用现有 Compose/TextureMapView；正式导航使用导航 SDK 的引擎与数据；优先在 Phase 0 验证 `ADD_MAP=false` + 现有地图/自定义 UI 是否可行，如果不可行则退到专业导航 View + 自有胶囊叠层。  
5. 授权、TTS、高清/车道级、红绿灯覆盖范围必须在你的 AK/设备/城市上实测确认，**不能假设百度地图 App 的能力全部等于第三方 SDK 能力**。

---

## 1. 产品与版本边界（先分清几个“百度导航”）

| 产品/能力 | 是什么 | 与本项目的关系 |
|---|---|---|
| Android 地图 SDK（当前 8.2.0） | 地图渲染、覆盖物、POI/路线检索、步行/骑行导航等 | 当前已接入；无真实驾车导航引擎 |
| Android 导航 SDK V8.0.3（产品文档版本） | 驾车路线规划、专业导航、语音、车道、红绿灯、电子眼等 | 本次研究的核心；需单独授权/TTS |
| `BaiduMapSDK_Map-Navi:9.0.2`（官方 Gradle 集成） | 地图 SDK + 驾车导航组件的组合产物 | 官方当前推荐的驾车导航依赖；会替换当前 `BaiduMapSDK_Map` |
| `carnavi:9.0.2` | `Map-Navi` 的传递依赖，内含导航引擎与导航 UI | 与地图组件一起使用 |
| `BaiduMapSDK_Map-AllNavi:9.0.2` | 驾车导航 + 步骑行导航 | 本项目只需要驾车，`-Navi` 更合适 |
| `BaiduMapSDK_Map-BWNavi:9.0.2` | 步骑行导航组件 | 不需要 |
| Android HUD SDK | 让外部 App 读取**已安装的百度地图/百度导航 App** 的导航信息 | 不是内嵌导航；不能作为本项目的数据源 |
| 调起百度地图 URI | 跳到百度地图 App 导航 | 无数据回传；不是内嵌导航 |
| 地图 SDK 的 `RoutePlanSearch` / `DrivingRouteOverlay` | 只做路线检索/画线，不含逐转导航引擎 | 可用于路线预览；不能替代导航 SDK |
| TLCruiser / 轻导航 | 巡航/轻量导航产品 | 巡航结构化车道/红绿灯数据很有价值，但不能作为专业导航的车道数据源 |

**重要版本事实：**
- 产品下载页当前标注 **Android 导航 SDK V8.0.3**（2026-07-24），更新日志明确 V8.0.3 新增“车道级导航接口、路线解释、途径点编辑、红绿灯数据、小黄条”。
- 官方 Gradle 自动部署页（2026-11-12 更新）给出的驾车导航依赖是 **`com.baidu.lbsyun:BaiduMapSDK_Map-Navi:9.0.2`**，它依赖 `base:9.0.0` + `carnavi:9.0.2`。产品版本号与 Maven 版本号不是同一套编号，实际集成以 Gradle 页和下载平台为准。
- 官方下载页明确：**导航 SDK V5.2.0.1 及之后版本需要使用随包提供的地图库；如果已集成旧地图 SDK，需要删除旧地图库。** 这意味着当前 8.2.0 地图依赖不能和导航 SDK 并存。

---

## 2. 官方 API、回调与数据结构

以下类名、方法名、字段名均已用官方 Maven 产物 `carnavi:9.0.2` 的 `classes.jar` 通过 `javap` 核对；文档页中部分示例仍是旧版本签名（例如 `onGuideInfoUpdate(BNaviInfo)` 在新版是 `onGuideInfoUpdate(BNaviInfo, GuidePanelMessage)`），以实际 9.0.2 AAR 为准。

### 2.1 初始化、授权、隐私、定位

```java
// 隐私：与地图 SDK 统一，必须先于 initialize
SDKInitializer.setAgreePrivacy(applicationContext, true);
SDKInitializer.initialize(applicationContext);

// 导航初始化
BNaviInitConfig config = new BNaviInitConfig.Builder()
        .sdcardRootPath(...)                 // 9.0.2 仍在 Builder 中
        .naviInitListener(new IBaiduNaviManager.INaviInitListener() {
            void onAuthResult(int status, String msg); // 0 成功
            void initStart();
            void initSuccess();
            void initFailed(int errorCode);
        })
        .build();
BaiduNaviManagerFactory.getBaiduNaviManager().init(context, config);
```

- 隐私合规：官方要求使用 `SDKInitializer.setAgreePrivacy(Context, boolean)`，在 `SDKInitializer.initialize` 之前设置。当前 Velora 的 `BaiduMapSdk.initialize()` 已经在做这一步，导航复用同一入口即可。
- 授权 Key：仍然是 `AndroidManifest.xml` 的 `com.baidu.lbsapi.API_KEY`，按包名 + 签名 SHA1 在控制台申请/配置；导航 SDK 初始化后通过 `onAuthResult` 返回授权结果。
- TTS 是**另一套授权**：需要在百度 AI 语音控制台创建应用，并在百度地图控制台申请离线 TTS 的 `audio_key`（`authSn`）。导航 SDK 可以内置 TTS，也可以外接 TTS。导航数据研究不依赖 TTS，但正式导航体验需要提前申请。
- 定位：导航 SDK 默认从系统定位获取，约 1Hz；官方也支持 `externalLocation(true)` + `BNLocationData` 传入外部 GPS（要求 WGS84，建议 1Hz）。当前 Velora 已有自己的定位/前台服务，后续可用外部定位复用现有 `LocationRepository`，避免双 GPS。
- 官方常见问题明确：**导航 SDK 不支持离线导航**，路线/导航需要网络。

### 2.2 路线规划与多路线

```java
List<BNRoutePlanNode> nodes = ...; // start, via..., end
BaiduNaviManagerFactory.getRoutePlanManager().routePlan(
        nodes,
        IBNRoutePlanManager.RoutePlanPreference.ROUTE_PLAN_PREFERENCE_DEFAULT,
        bundle,
        handler
);
```

回调消息：

- `IBNRoutePlanManager.MSG_NAVI_ROUTE_PLAN_START`
- `MSG_NAVI_ROUTE_PLAN_SUCCESS`
- `MSG_NAVI_ROUTE_PLAN_FAILED`
- `MSG_NAVI_ROUTE_PLAN_CANCELED`
- `MSG_NAVI_ROUTE_PLAN_TO_NAVI`（算路成功准备进入导航）
- 新版还通过 `MSG_NAVI_PARSE_ROUTE_SUCCESS` 后调用 `getRoutePlanInfo()` 获取路线结果。

路线结果：

- `IBNRoutePlanManager.getRoutePlanInfo()` / `getRoutePlanInfo(int)` → `BNRoutePlanInfos`
  - `routeTabInfos: ArrayList<BNRoutePlanItem>`：每条路线的 tab 信息
  - `cityLists` / `routeDetailLists` / `routeInfoLatLngLists`
  - `limitInfo: ArrayList<String>`
  - `sessionId`
- `BNRoutePlanItem`：`getToll()`、`getLights()`、`getLength()`、`getPassTime()`、`getPassTimeStr()`、`getLengthStr()`、`getPusLabelName()`、`getRoutemMD5()`、`getRouteMrsl()`
- `BNRouteDetail`：`getIndex()`、`getIconId()`、`getDescription()`、`getDistance()`、`getRoadConditions()`
- `IBNRoutePlanManager.selectRoute(int, SelectRouteListener)`
- 多路线：`BaiduNaviManagerFactory.getCommonSettingManager().setMultiRouteEnable(true)`；路线结果页支持 `selectRoute(index)`，导航中 `IBNRouteGuideManager.selectRoute(int)` 切换。
- 途经点：`setViaPointCount(4..18)`、`routePlan` 的节点列表；导航中 `addViaNodes`、`resetEndNodeInNavi`。
- 算路偏好：`ROUTE_PLAN_PREFERENCE_DEFAULT`、`NOHIGHWAY`、`NOTOLL`、`AVOID_TRAFFIC_JAM`、`DISTANCE_FIRST`、`TIME_FIRST`、`ROAD_FIRST`、`ECONOMIC_ROUTE`。
- `IBNRoutePlanManager.RouteLinkDataListener.onDataChange(ArrayList<Bundle>)`：可获取算路后的 link 数据 Bundle；具体键值和 `BNRouteLinkInfo` 的暴露方式官方指南未详细说明，需原型确认。
- 算路准确性：终点可用 `BNRoutePlanNode.Builder.id(uid)`，UID 从百度检索 SDK 获取；官方推荐用 UID 提高终点准确性。

### 2.3 专业导航的 View 与生命周期

```java
View onCreate(Activity activity, BNGuideConfig config);
void onStart(); void onResume(); void onPause(); void onStop();
void onDestroy(boolean isSwitchToLightNavi);
void onBackPressed(boolean ...);
void onBackground(); void onForeground();
```

- 官方文档说明：导航 View 依赖页面生命周期，Activity 或 Fragment 都可以；`onCreate` 返回的 View 加入布局即可显示导航过程。
- `BNGuideConfig.Builder` 支持在导航工具栏上方/下方添加自定义 View：
  - `addAboveBottomView(NaviAddViewCallback)`
  - `addBottomBarView(NaviAddViewCallback)`
  - `addBelowBottomView(NaviAddViewCallback)`
- `Bundle` 参数包括：
  - `BNaviCommonParams.ProGuideKey.IS_REALNAVI`：true 真实导航 / false 模拟导航
  - `BNaviCommonParams.ProGuideKey.IS_SUPPORT_FULL_SCREEN`
  - **`BNaviCommonParams.ProGuideKey.ADD_MAP`**：自定义 UI 示例中出现，传 `false` 意味着可研究“不添加导航自带地图、由 App 提供地图”的集成路径；官方文档没有进一步解释，必须用官方 Demo/真机验证。
- 导航视图监听：`IBNRouteGuideManager.setNaviViewListener(IBNaviViewListener)`，可监听返回/退出、全览、底部栏、地图点击、地图移动、缩放级别等。
- 导航数据监听：`IBNRouteGuideManager.setNaviListener(IBNaviListener)`。
- 红绿灯监听：`IBNRouteGuideManager.setTrafficLightListener(TrafficLightListener)`。
- 其他：`getNextGuideText()`、`getForwardRoadEvent()`、`getNaviResultInfo()`、`refreshRoute()`、`reCalcRouteWithPrefer()`、`resetEndNodeInNavi()`、`addViaNodes()`、`selectRoute()`、`stopNavi()`、`forceQuitNaviWithoutDialog()`。

### 2.4 导航实时数据：`IBNaviListener`

官方文档页列出的回调（与 9.0.2 AAR 合并后）：

| 回调 | 数据 | 用途 |
|---|---|---|
| `onRoadNameUpdate(String name)` | 当前路名 | 当前道路 UI |
| `onRemainInfoUpdate(int remainDistance, int remainTime)` | 剩余距离（米）、剩余时间（秒） | ETA / 剩余信息 |
| `onViaListRemainInfoUpdate(int[] remainDists, int[] remainTimes)` | 途经点 ETA | 多途经点 |
| `onGuideInfoUpdate(BNaviInfo info, GuidePanelMessage panel)` | 诱导信息 | 转向卡 / 诱导面板 |
| `onHighWayInfoUpdate(Action, BNHighwayInfo)` | 高速入口/出口/服务区 | 高速信息 |
| `onHighWayPanelUpdate(Action, BNHighwayPanelModel)` | 高速服务区面板 | 高速面板 |
| `onEnlargeMapUpdate(BNaviEnlargeMapInfo)` | 路口放大图数据 | 路口放大图 |
| `onRoadConditionInfoUpdate(double progress, List<BNRoadCondition>)` | 路线进度、路况分段 | 路况条 |
| `onMainSideBridgeUpdate(int type)` | 主辅路/高架桥 | 主辅路切换 |
| `onLaneInfoUpdate(Action, List<BNavLineItem>)` | 车道线信息 | **只有渲染资源，没有结构化车道模型** |
| `onSpeedUpdate(int speed, int speedLimit)` | 车速、限速（km/h，-1 无数据） | 限速/超速 |
| `onOverSpeed(int speed, int speedLimit)` | 超速回调（1km 内一次） | 超速提醒 |
| `onLocationChange(BNaviLocation)` | 导航定位 | 地图车标/位置 |
| `onStartYawing(String flag)` / `onYawingSuccess()` | 偏航开始/成功 | 重新规划 UI |
| `onRouteForceSwitch(String, long, int, BNaviLocation)` | 服务端主动推送更优路线 | 路线切换 |
| `onMainRouteChange(int type)` | 主路线变化 | 多路线 |
| `onRemainLightsUpdate(int remainLights, int viaRemainLights)` | 导航中红绿灯数量更新 | 剩余红绿灯数量（不是灯态） |
| `onCameraInfoChanged(List<BNCameraInfo>)` | 电子眼列表 | 电子眼胶囊 |
| `onTravelledDistanceChange(int)` | 已行驶距离 | 行程 |
| `onArriveDestination()` / `onNaviGuideEnd()` | 到达/结束 | 生命周期 |
| `onSatelliteNumUpdate(int)` | 卫星数 | 定位质量 |
| `onNotificationShow(String)` | 导航通知 | 提示 |
| `onHeavyTraffic()` | 前方 1km 严重拥堵 | 路况提醒 |
| `onMapStateChange(MapStateMode)` | 底图/导航态 | UI |

> 说明：`onCameraInfoChanged`、`onRouteForceSwitch`、`onRemainLightsUpdate` 等是 9.0.2 AAR 中存在的公开回调；官方“导航实时数据获取”文档页仍滞后于新版，未逐项解释。所有字段已按 AAR 核对，但数据触发频率和覆盖范围需要真机日志验证。

### 2.5 数据结构细节（重点）

#### `BNaviInfo`（诱导）

```java
String roadName;
int distance;
Bitmap turnIcon;
String turnIconName;
boolean isFuzzy;
```

- 只有路名、距离、转向图标/图标名、是否模糊；**没有结构化的“下一路名/转向类型枚举”**。
- `GuidePanelMessage` 只有 `Drawable icon` + `SpannableStringBuilder` 文案。
- 因此自定义 UI 可以显示转向图标/文案，但不能可靠地把它映射成结构化 turn type（除非解析 `turnIconName`，这不是官方文档保证的枚举）。

#### `BNaviLocation`（导航定位）

```java
double longitude;
double latitude;
float speed;
long time;
float direction;
double altitude;
double accuracy;
int satellitesNum;
```

- 通过 `onLocationChange(BNaviLocation)` 获取；坐标系跟随初始化时的地图坐标系（官方说明 v5.3.0.1 之后如此）。
- 可用于车标、电子眼/红绿灯距离计算、地图跟随；如果使用 `externalLocation(true)`，则改为 App 传入 WGS84 的 `BNLocationData`，导航 SDK 不再使用系统定位。

#### 车道

**专业导航：**

```java
class BNavLineItem {
    String getResName();
    Drawable getDrawable();
}
```

- 仅渲染资源名和 Drawable；**没有 laneCount、每车道方向、推荐车道、可用车道字段**。
- 这是专业导航 `onLaneInfoUpdate` 的完整公开数据模型。

**TLCruiser（红绿灯巡航页）的结构化车道：**

```java
interface ITLCruiseDataListener {
    void onSpeedChanged(int speed, int speedLimit);
    void onIntervalSpeedChanged(BNIntervalSpeedInfo info);
    void onLaneLineUpdate(BNLaneInfoModel model, BNLaneAction[] actions);
    void onTrafficLightUpdate(List<BNTrafficLight> lights);
}
```

`BNLaneInfoModel`：

```java
RGLineItem[] laneLineList;
int lineNumber;     // 车道数
int startDist;
int remainDist;
int id;
double x, y;
int driveHabbit;
boolean isLaneShow, isShow;
int needDisplay, aceUpdate, dynamicUpdate;
```

`RGLineItem` 关键字段（每个车道）：

```java
boolean isFront; boolean isFrontBright;     // 直行
boolean isLeft;  boolean isLeftBright;      // 左转
boolean isRight; boolean isRightBright;     // 右转
boolean isBack;  boolean isBackBright;      // 掉头
boolean isLeftSloping; boolean isLeftSlopingBright;   // 左斜
boolean isRightSloping; boolean isRightSlopingBright; // 右斜
boolean bVailable;   // 可用
boolean bRecommend;  // 推荐车道
boolean isBusLine/isORNLane/isVariable/isHov/isTidal... // 公交/潮汐/可变/HOV
```

`BNLaneAction` 是车道动作枚举（直行、左转、直左、右转、直右、掉头、左右、直左右、公交、潮汐等）。

**结论：结构化车道数据存在，但只在“红绿灯巡航页/TLCruiser”产品里开放，不是专业导航。** TLCruiser 是巡航产品，不能作为专业导航态的车道数据源；专业导航只给绘制好的车道图。若要在导航态保留现有 LaneGuide 的结构化方向/推荐车道，需要继续用超视距 `lane_arrow`（方向可用，但推荐车道没有）或接受导航自带车道图。

#### 电子眼

```java
class BNCameraInfo {
    int getType();
    int getDist();
    int getPriority();
    int getIconId();
    int getSpeedLimit();
    LatLng getLatLng();
}
```

- 由 `onCameraInfoChanged(List<BNCameraInfo>)` 回调。
- 字段类型、距离、优先级、图标 ID、限速、坐标；比超视距的 `camera_list` 更适合“导航路线前方电子眼”。
- `type` 的枚举值官方指南未在新版页面明确列出；很可能沿用百度地图开放平台的电子眼类型码（1 限速、2 闯红灯、3 违章、4 压线、5 区间开始、9 区间结束、26 移动测速等，具体以旧版地图 SDK 类型码为准），需要在真机日志中确认后再映射到现有 `CameraType`。
- `onSpeedUpdate` 的 `speedLimit` 是**当前道路限速**；`BNCameraInfo.getSpeedLimit()` 是**电子眼自身的限速**。两者是分开的，正好满足“道路限速 vs 电子眼测速”的区分需求。

#### 区间测速与路线 link

```java
class BNIntervalSpeedInfo {
    boolean intervalState;
    int intervalLimitSpeed;
    int intervalTotalDist;
    int intervalRemainDist;
    int intervalAverageSpeed;
    boolean isValid();
}

class BNRouteLinkInfo {
    long linkId;
    int level;
    int ownerShip;
    int length;
    int speedLimit;
    int type;
    String roadName;
    List<BNPos3D> posList;
    double travelTime;
}
```

- `BNIntervalSpeedInfo` 通过 **TLCruiser 巡航页**的 `ITLCruiseDataListener.onIntervalSpeedChanged` 开放，不是专业导航；专业导航可按 `BNCameraInfo.type` 的区间开始/结束类型，结合现有 `IntervalEngine` 计算。
- `BNRouteLinkInfo` 是公开结构，字段包含 linkId、道路等级、限速、路名、几何点、预计通行时间；官方主要通过 `RouteLinkDataListener.onDataChange(ArrayList<Bundle>)` 暴露，Bundle 键值/可用性需原型确认。超视距 `link` 数据仍可提供 road_grade/lanenum 等巡航属性。

#### 红绿灯

```java
class com.baidu.navisdk.adapter.struct.BNTrafficLight {
    double getX();
    double getY();
    ArrayList<BNLightData> getDetailList();
}

class BNLightData {
    boolean isMainFlow();       // 是否主路/主流向
    int getDirection();         // 方向（直行/左转/右转等，具体枚举需实测）
    int getColor();             // 颜色（具体 int 值需实测）
    int getCountdownTime();     // 倒计时（秒）
    long getBlinkPeriod();      // 闪烁周期
    boolean isBlinkShowCountDown();
    String getBlinkText();
}
```

- 通过 `IBNRouteGuideManager.setTrafficLightListener(TrafficLightListener)` → `onTrafficLightUpdate(ArrayList<BNTrafficLight>)` 获取。
- 这是 9.0.2 公开接口；官方“导航实时数据获取”页未列出它，V8.0.3 更新日志明确新增“红绿灯数据”。
- `onRemainLightsUpdate(int remainLights, int viaRemainLights)` 是“剩余红绿灯数量”，不是灯态/倒计时；不要把它当作红绿灯状态。
- 颜色/方向的具体 int 枚举、触发距离、城市覆盖、是否需要额外服务授权，官方文档没有完整说明，必须用真机日志标定。
- `BNTrafficLight` 只有坐标 x/y，没有距离字段；距离需用 `onLocationChange` 的当前位置自行计算。

#### 路况/道路事件

- `onRoadConditionInfoUpdate(double progress, List<BNRoadCondition>)`：`BNRoadCondition` 有 `index`、`type`、`endAddDist`；适合画路况条。
- `getForwardRoadEvent()`：`RoadEventItem`（`roadEventType`、`roadEventTypeStr`、经纬度）。
- `onHeavyTraffic()`：前方 1km 严重拥堵。
- `BNHighwayInfo`：高速名、方向、入口/出口/服务区名称和剩余距离。

### 2.6 搜索与路线预览相关 API

目的地搜索不属于导航 SDK，属于百度地图检索 SDK（同一 Android AK，官方依赖 `BaiduMapSDK_Search:9.0.0`）：

```java
SuggestionSearch.newInstance();
setOnGetSuggestionResultListener(OnGetSuggestionResultListener);
requestSuggestion(new SuggestionSearchOption().city("北京").keyword("肯"));
destroy();

PoiSearch.newInstance();
setOnGetPoiSearchResultListener(OnGetPoiSearchResultListener);
searchInCity(new PoiCitySearchOption().city("北京").keyword("美食").pageNum(0));
searchNearby(new PoiNearbySearchOption().location(latLng).radius(100).keyword("餐厅"));
searchInBound(new PoiBoundSearchOption().bound(bounds).keyword("餐厅"));
destroy();
```

- Suggestion 结果包含 UID 和经纬度；第一条可能只有文字联想、没有坐标。
- POI 结果 `PoiInfo.uid` 可直接用于 `BNRoutePlanNode.Builder.id(uid)`，提高终点算路准确性。
- 地图 SDK 另有 `RoutePlanSearch` / `DrivingRouteSearch` / `DrivingRouteOverlay`，只做路线检索/画线，不含逐转导航引擎；可用于“搜索后的路线预览”，但正式导航仍需要导航 SDK。

### 2.7 数据开放程度矩阵

| 能力 | 官方文档明确 | 公开 API 存在但文档不完整 | 仅内置 UI/不开放 | 需授权/覆盖确认 |
|---|---|---|---|---|
| 当前路名/剩余距离/时间 | 是 |  |  |  |
| 逐转诱导（图标/文案/距离） | 是 |  |  |  |
| 多路线/ETA/路况/偏航 | 是 |  |  |  |
| 电子眼 `BNCameraInfo` |  | 是（9.0.2 AAR） |  | 覆盖 |
| 红绿灯 `BNTrafficLight` |  | 是（9.0.2 AAR） |  | 覆盖/授权 |
| 结构化车道（专业导航） |  |  | **是（只有 drawable）** |  |
| 结构化车道（TLCruiser 巡航） |  | 是 |  | 巡航产品限制 |
| 推荐车道/可用车道 |  | TLCruiser 有 | 专业导航无 |  |
| 车道级/HD 导航 | 更新日志提及 | `enableHdNavi` | 可能仅 SDK UI 内呈现 | 很可能需要授权/服务 |
| 道路 link 属性 |  | `BNRouteLinkInfo` / RouteLinkDataListener |  | 键值需验证 |
| 红绿灯倒计时 | 更新日志提及 | `BNLightData.getCountdownTime` |  | 覆盖/授权 |
| App 内完整导航 UI 自定义 |  | 部分（above/below views, 隐藏按钮） | 专业导航主面板不可完全替换 |  |

---

## 3. SDK 版本、依赖、授权与包体影响

### 3.1 官方 Gradle 依赖（驾车导航）

```gradle
dependencies {
    // 注意：它会替换当前地图 SDK，不能与 BaiduMapSDK_Map 8.2.0 同时存在
    implementation 'com.baidu.lbsyun:BaiduMapSDK_Map-Navi:9.0.2'
    implementation 'com.baidu.lbsyun:BNGlide4:1.0.1'       // 或 BNGlide3，取决于 Glide 版本
    implementation 'com.baidu.lbsyun:NaviTts:4.0.0'       // 内置 TTS
    implementation 'com.baidu.lbsyun:BaiduMapSDK_Search:9.0.0' // 目的地搜索
    implementation 'com.baidu.lbsyun:BaiduMapSDK_Util:9.0.0'   // 视需要
    // 定位可继续用现有 LocationRepository；如用导航自带定位，可加 BaiduMapSDK_Location:9.7.0
    implementation 'com.airbnb.android:lottie:3.6.0'      // 导航底部栏依赖
    implementation 'androidx.appcompat:appcompat:1.2.0'
    implementation 'androidx.cardview:cardview:1.0.0'
    implementation 'androidx.recyclerview:recyclerview:1.2.1'
    implementation 'androidx.constraintlayout:constraintlayout:2.1.4'
}

android {
    // 官方文档要求；AGP 8 上需验证是否仍需要
    useLibrary 'org.apache.http.legacy'
    defaultConfig {
        multiDexEnabled true
        // 官方文档要求，但 AGP 8/Kotlin 2.x 可能不再支持 includeCompileClasspath，需实测
        javaCompileOptions {
            annotationProcessorOptions { includeCompileClasspath = true }
        }
    }
}
```

官方自动部署页还列出：

- `BaiduMapSDK_Map:9.0.0`（纯地图）
- `BaiduMapSDK_Map-Navi:9.0.2`（驾车导航）
- `BaiduMapSDK_Map-AllNavi:9.0.2`（驾车 + 步骑行）
- `BaiduMapSDK_Map-BWNavi:9.0.2`（步骑行）
- `BaiduMapSDK_Location:9.7.0` / `BaiduMapSDK_Location_All:9.7.0`
- `BaiduMapSDK_Panorama:2.9.2`
- `BNGlide3:1.0.1` / `BNGlide4:1.0.1`
- `NaviTts:4.0.0`

**Maven POM 事实：**

- `BaiduMapSDK_Map-Navi:9.0.2` 依赖 `base:9.0.0` + `carnavi:9.0.2`。
- `BaiduMapSDK_Map-Navi:9.0.2` AAR 约 **52.5 MB**。
- `carnavi:9.0.2` AAR 约 **46.1 MB**。
- arm64-v8a 原生库：
  - `libBaiduMapSDK_map_for_navi_v9_0_0.so` ≈ **25.0 MB**
  - `libapp_BaiduNaviApplib.so` ≈ **31.2 MB**
  - 合计 ≈ **56.2 MB**（还不含 base/c++/TTS）
- 当前项目地图 SDK 8.2.0 的 arm64 原生库约 **19 MB**，当前 APK 约 **32 MB**。
- 因此切到导航 SDK 后，**仅原生库就可能增加 37 MB+**，加上导航资源/UI/TTS，APK 很可能达到 **75–100 MB**；需要考虑 ABI split/App Bundle/按需下载。
- 官方只支持 `armeabi-v7a`、`arm64-v8a`，不支持 x86；当前项目只打包 arm64，需确认用户设备。

### 3.2 授权、隐私、权限

**授权：**
- 导航 SDK 的 SDK 授权：控制台按包名 + SHA1 申请 Key；Manifest 仍配置 `com.baidu.lbsapi.API_KEY`。
- TTS 授权是独立的：百度 AI 语音控制台创建应用（App ID/API Key/Secret Key），并在百度地图控制台申请离线 TTS 的 `audio_key`（`authSn`）。
- 检索/POI 使用同一 Android AK，但需确认控制台应用已开启“检索”服务。
- 高清/车道级、红绿灯数据是否需要在控制台额外开通/工单，官方文档没有给出明确的一键式说明；V6.0.0 更新日志说“开放车道级和红绿灯功能”，V8.0.3 又说“新增车道级导航接口、红绿灯数据”，但第三方可用范围/城市覆盖需在 Phase 0 实测。
- 官方概述称导航服务“免费、无次数限制”，但 TTS/部分高级数据/商业使用条款可能另有限制；以控制台和商务条款为准。

**隐私：**
- 官方要求 `SDKInitializer.setAgreePrivacy(Context, false/true)` 必须在 `SDKInitializer.initialize` 之前；当前 Velora 已经调用（固定 true）。正式产品需要有真实的隐私同意流程，而不是直接 true。
- 导航 SDK 会使用定位、网络、设备标识等；需要更新隐私政策/第三方 SDK 清单。

**权限（官方工程配置页）：**

```xml
INTERNET
ACCESS_COARSE_LOCATION
ACCESS_FINE_LOCATION
ACCESS_LOCATION_EXTRA_COMMANDS
ACCESS_NETWORK_STATE
ACCESS_WIFI_STATE
FOREGROUND_SERVICE
SYSTEM_ALERT_WINDOW          <!-- 诱导悬浮窗，按需 -->
MANAGE_OVERLAY_PERMISSION    <!-- 诱导悬浮窗，按需 -->
```

当前项目已有 INTERNET、COARSE/FINE_LOCATION、FOREGROUND_SERVICE、POST_NOTIFICATIONS；还缺 `ACCESS_LOCATION_EXTRA_COMMANDS`（导航需要），若使用悬浮窗还需 `SYSTEM_ALERT_WINDOW/MANAGE_OVERLAY_PERMISSION`（属于敏感权限，建议避免，除非确实需要后台悬浮诱导）。

### 3.3 其他工程风险

- **OkHttp**：官方 FAQ 明确“okhttp 版本过高，建议使用 3.11.0”。当前项目使用 OkHttp 4.12.0 做超视距 WS/HTTP。导航 SDK 可能依赖 3.x API；4.x 在二进制兼容上不保证。需要在 Phase 0 做依赖冲突排查/排除/降级测试，避免运行时 `NoSuchMethodError`。
- **AppCompat/主题**：导航 UI 依赖 appcompat/cardview/recyclerview/constraintlayout/lottie；当前是纯 Compose + ComponentActivity。建议用独立的 `AppCompatActivity`/`FragmentActivity` 作为导航宿主，使用 AppCompat 主题，避免改坏现有 Compose 主界面。
- **多 Dex/编译**：官方要求 `multiDexEnabled true` 和 `includeCompileClasspath`；后者在 AGP 8 可能不可用/不推荐，需按当前工具链验证。
- **混淆**：官方要求 keep `com.baidu.**` 等；当前 release `minifyEnabled false`，暂不受影响；若后续开启混淆，需要完整 ProGuard 规则。
- **离线**：官方 FAQ 明确导航 SDK 不支持离线；路线/导航需要网络。
- **系统/架构**：官方只支持 Android 5.0+、armeabi-v7a/arm64-v8a；当前 minSdk 26，满足；无 x86。
- **包体/方法数**：导航 SDK 会显著增加方法数和资源，Compose + 导航 + 地图同时存在时需检查 64K/启动时间/内存。

---

## 4. 现有项目架构分析

### 4.1 当前 Velora 架构

| 层 | 关键文件 | 现状 |
|---|---|---|
| UI | `ui/screen/CruiseScreen.kt`、`MapScreen.kt`、`ui/component/*` | 主页 HUD、地图详情、三胶囊、设置页；Compose |
| 地图 | `MapScreen.kt`、`BaiduMapSdk.kt` | 常驻 `TextureMapView`、共享元素缩放、¼ 快照模糊、双蒙版、DstOut、高刷、zoom 18/16.604（横屏 18） |
| ViewModel | `CruiseViewModel.kt` | 合并 GPS、RoadData、设置，产出 `CruiseUiState` |
| 数据源 | `BaiduHorizonProvider`、`BaiduCruiseProvider`、`MergedBaiduProvider` | 超视距 WS + HTTP 电子眼/限速兜底 |
| 协议/模型 | `BaiduHorizonProtocol`、`BaiduMappers`、`RoadData`、`CameraInfo`、`Lane`、`TrafficLight` | 限速、电子眼、车道箭头、红绿灯相位 |
| 设置/密钥 | `SettingsRepository`、`local.properties`、Manifest | 地图 AK 在 local.properties；超视距服务端 AK 在设置仓库（历史遗留） |
| 服务 | `CruiseService`、`LocationRepository` | 前台定位服务、GPS 1Hz |

**当前地图 SDK**：`com.baidu.lbsyun:BaiduMapSDK_Map:8.2.0`，`TextureMapView`，只打包 `arm64-v8a`。  
**当前没有**：导航 SDK、TTS、检索 SDK、路线规划、导航 UI、导航数据桥。

### 4.2 现有地图能否直接扩展为导航地图？

- 当前是 `TextureMapView`（TextureView）；导航 SDK 的专业导航 View 使用自己的地图，`IBNMapManager.getMapView()` 返回的是 `com.baidu.mapapi.map.MapView`（SurfaceView），**不是同一个实例**。
- 官方下载页明确：导航 SDK 需要随包地图库，旧的 `BaiduMapSDK_Map` 必须删除；因此不能“在 8.2.0 地图上再叠加导航 SDK”，必须把整个地图依赖升级为 `BaiduMapSDK_Map-Navi:9.0.2`。
- 好消息：9.0.2 的 Map-Navi AAR 仍提供 `TextureMapView`、`BaiduMap.snapshot`、`setOnFirstFrameDrawListener`、`setBuildingsEnabled`、`UiSettings` 等当前代码使用的 API；**API 面基本兼容**，但版本从 8.2.0 升到 9.0.2，必须对现有常驻真图、快照模糊、DstOut、zoom 18/16.604（横屏 18）、中性加载、标记/相机做完整回归。
- 专业导航 View 自带地图/UI，无法直接套用当前主页的地图转场和模糊层；如果要在导航态保留现有地图视觉，需要走 `ADD_MAP=false`/`IBNMapManager` 的自定义路径（未官方详细说明，Phase 0 核心验证项）。

### 4.3 必须保护的前端成果

以下不因导航功能而改动：
- 常驻真图 `TextureMapView` 单实例、共享元素缩放；
- ¼ 分辨率快照模糊、双蒙版并集、`DstOut` 边缘溶入；
- zoom 18（主页，0.38 缩放后等效 16.604）/16.604（展开，横屏 18）、`animateMapStatus` 平滑切换；
- 中性加载面 → 真图 crossfade；
- 三胶囊的 fade + 上滑 + expand 入场、SlmEase；
- 高刷请求、`setOnFirstFrameDrawListener`/snapshot 生命周期。

导航功能应作为**新增数据源和新增导航宿主**接入，不要重构现有地图/动画路径。

---

## 5. 导航接入方案

### 5.1 方案 A：专业导航 View + 自有胶囊叠层（最稳）

- 用 `IBNRouteGuideManager.onCreate(Activity, BNGuideConfig)` 创建百度专业导航 View，加入一个独立的 `NaviHostActivity`（AppCompatActivity/FragmentActivity）。
- 导航的路线、地图、逐转面板、车道图、语音由百度负责；我们在其上方/外围叠加 Velora 的顶栏、速度/限速、电子眼、红绿灯胶囊（Compose 或 Android View）。
- 优点：最稳定、数据最全、生命周期/偏航/语音/TTS 官方处理；开发量最小。
- 缺点：导航 UI 是百度的，和 Velora 设计语言不完全一致；专业导航主面板无法完全替换；自带地图 SurfaceView 与现有 TextureMapView 是两套；需要接受导航态的视觉差异。
- 适用：先把导航功能做出来、路测、验证数据；后续再决定是否投入自定义 UI。

### 5.2 方案 B：`ADD_MAP=false` + 现有地图 + 导航引擎数据（最贴合 Velora，但需原型）

- 用 `BNaviCommonParams.ProGuideKey.ADD_MAP=false`，研究让导航 View 不添加自带地图；用现有 `TextureMapView` 绘制路线/车标/覆盖物；用 `IBNaviListener`/`TrafficLightListener` 驱动自有 HUD。
- 导航 View 仍负责引擎/语音/偏航/数据；地图和 UI 由 Velora 负责。
- 优点：保留现有地图视觉、转场、三胶囊，最符合“导航集成到现有地图界面”。
- 风险：`ADD_MAP` 的官方说明极少；“不添加地图”后 RouteGuide View 是否还能正常引导、路线图层/车标/放大图如何工作、是否仍需要 `IBNMapManager`，都必须在官方 Demo + 真机验证。不能把它当作已确定可行的方案。
- Phase 0 的核心实验：A/B 两套原型，记录 `ADD_MAP=false` 时导航 View 的实际表现、地图归属、数据回调是否正常。

### 5.3 方案 C：轻导航（`IBNLightNaviManager`）+ 自定义 UI

- 官方轻导航：只有一张底图，其他上层 UI 由开发者定制；无语音，只有提示音；路线保持全览；提供简易诱导、剩余时间/距离。
- 数据监听 `BNLightNaviListener` 只有：路名、诱导信息、剩余信息、主路线变化、偏航、到达；**没有电子眼/红绿灯/结构化车道**。
- 优点：UI 自由度高；缺点：数据不足，无法支撑三胶囊，且仍会引入导航 SDK 包体/授权。
- 适用：如果最终决定“自定义 UI 优先”，且愿意用现有超视距数据补足电子眼/车道/红绿灯；但导航态的车道与路线一致性会变差。

### 5.4 方案 D：地图 SDK 路线规划 + 自研导航（不推荐）

- 用 `RoutePlanSearch`/`DrivingRouteOverlay` 画路线，自己实现定位跟随、逐转、偏航、重算、语音。
- 优点：完全自定义地图/UI；缺点：没有导航引擎，偏航/重算/车道/语音/路况都要自己做，质量和成本不可接受；只适合做“搜索 + 路线预览”，不适合正式导航。

### 5.5 推荐路线

1. **Phase 0 先做 A/B 对照原型**：同一测试路线、同一 AK/设备，分别验证专业导航 View 和 `ADD_MAP=false` 自定义地图；记录数据完整性、UI 可控性、性能、包体。
2. **产品主线**：
   - 搜索 + 路线预览：保持现有 Compose 地图（TextureMapView），用 Search SDK + Navi route plan 数据；路线画在现有地图上。
   - 正式导航：如果 B 可行，用 B（现有地图 + 自研 HUD + 导航引擎）；否则用 A（专业导航 View + 我们的胶囊叠层）。
   - 无论 A/B，**不把现有主页地图转场/模糊/高刷替换掉**；导航是新的屏幕状态/宿主，返回后恢复现有地图。
3. **数据仲裁**：导航态优先使用导航 SDK 数据；超视距 WS 在导航期间暂停（省配额、避免覆盖），退出导航后恢复。车道数据在导航态按“导航车道图 or 超视距车道箭头”二选一，不能同时显示两套不一致的车道。

---

## 6. 导航界面状态与交互建议

### 6.1 状态机

```
Home（现有主页）
  └─ 点地图 → MapBrowse（现有展开地图）
        ├─ 点搜索框 → Search（搜索建议/结果）
        │     └─ 选目的地 → RoutePreview（路线规划/多路线）
        │           └─ 开始导航 → Navigating（导航宿主）
        │                 ├─ 偏航/重算 → Rerouting（导航内状态）
        │                 ├─ 到达 → Arrived
        │                 └─ 退出 → MapBrowse
        └─ 关闭 → Home
```

- 原有 Home → MapBrowse 的共享元素缩放、模糊、DstOut、高刷保持不变。
- Search/RoutePreview 在现有地图上进行，复用现有地图实例/相机；不要创建第二张地图。
- Navigating 才切换到导航宿主（专业导航 View 或 `ADD_MAP=false` 自定义地图）；切换用淡入/缩放过渡，避免突然换图；导航地图的初始相机尽量对齐当前地图（位置/zoom/方向），减少跳变。
- 退出导航时回到 MapBrowse/Home，恢复现有地图和超视距数据源。

### 6.2 搜索状态

- 地图展开后，顶部出现搜索框（现有 close/settings/红绿灯胶囊需要重新排布）。
- 输入时 `SuggestionSearch` 联想；选择建议后再 `PoiSearch` 确认具体 POI；结果包含名称、地址、距离、UID。
- 地图可同时显示搜索结果的 POI 标记；点击结果选中目的地。
- 搜索 UI 是新增 Compose 层，不改变现有地图转场/模糊。

### 6.3 路线预览状态

- 用导航 SDK 的路线规划结果（`BNRoutePlanInfos`）在现有地图上画路线；支持 1–3 条备选路线。
- 路线卡片显示：距离、预计时间、红绿灯数量、收费、拥堵标签；字段来自 `BNRoutePlanItem`。
- 选中路线后 `selectRoute`，点击“开始导航”。
- 也可以先用内置 `IBNRouteResultManager` 路线结果页做快速验证；但自定义卡片更符合 Velora 视觉。

### 6.4 导航状态

- A 方案：百度专业导航 View 自带地图/逐转/车道/语音；Velora 只叠加顶栏、速度/限速、电子眼、红绿灯胶囊；通过 `IBNProfessionalNaviSetting` 尽量隐藏重复控件。
- B 方案：现有 TextureMapView 继续显示地图/路线/车标；自研顶部逐转卡（转向图标 + 距离 + 路名）、底部车道图/三胶囊、ETA/剩余信息；导航引擎只提供数据/语音。
- 无论 A/B，必须明确：
  - 车道：专业导航只给 drawable，不能直接变成现有 LaneGuide 的结构化 cell；A 方案保留百度车道图，B 方案要么显示 drawable、要么继续用超视距 lane_arrow（但可能与规划路线不一致）。
  - 电子眼/红绿灯/限速：用导航 SDK 数据优先；超视距作为退出导航后的数据源。
  - 语音：内置 TTS 或外接 TTS；超速提示只保留一套，避免 App beep + 导航语音重复。

---

## 7. 三个胶囊如何接入导航数据

### 7.1 电子眼胶囊

数据：`onCameraInfoChanged(List<BNCameraInfo>)`。

映射：
- `BNCameraInfo.type` → `CameraType`（需实测类型码；大概率沿用百度地图电子眼类型：1 限速、2 闯红灯、3 违章、4 压线、5 区间开始、9 区间结束、26 移动测速等）。
- `dist` / `LatLng` → 距离；`speedLimit` → 电子眼限速；`priority` 可用于选择最近/最重要。
- 只让测速类触发“测速拍照”；闯红灯/压线等保持普通电子眼或忽略。
- 段间测速：`BNIntervalSpeedInfo` 只在 TLCruiser 巡航监听里有；专业导航可看 `BNCameraInfo` 的区间开始/结束类型，区间平均仍由现有 `IntervalEngine` 计算。
- 回退：导航数据缺失时保留现有超视距/HTTP 电子眼。

### 7.2 红绿灯胶囊

数据：`setTrafficLightListener` → `onTrafficLightUpdate(List<BNTrafficLight>)`。

映射：
- 取 `BNLightData`：`getColor()`、`getCountdownTime()`、`getDirection()`、`isMainFlow()`、`getBlinkPeriod()`、`isBlinkShowCountDown()`、`getBlinkText()`。
- 选择与当前导航路线一致的主流向/直行灯（`isMainFlow` + `direction`）；同一路口多方向灯不要混用。
- 颜色 int → `TrafficLightState`（需真机日志标定；不能猜）；倒计时直接使用 `countdownTime`；闪烁使用 `blinkPeriod/blinkShowCountDown`。
- 距离：`BNTrafficLight` 只有 x/y，用当前 `BNaviLocation` 做 haversine，300m 内显示；现有胶囊的 300m 门控可复用。
- 回退：导航红绿灯未下发时，可继续用超视距 `traffic_light`（但路线可能不同，需标注数据源优先级）。
- 注意 `onRemainLightsUpdate(remainLights, viaRemainLights)` 只是“剩余红绿灯数量”，不能当状态/倒计时。

### 7.3 车道胶囊（关键缺口）

- 专业导航 `onLaneInfoUpdate` 的 `BNavLineItem` 只有 `getResName()/getDrawable()`；**无法得到车道数、每车道方向、推荐车道**，因此不能直接驱动现有 LaneGuide 的结构化 cell。
- 可选：
  1. **A 方案保留百度导航自带车道图**，导航态隐藏我们的 LaneGuide；最简单、路线一致，但视觉不是 Velora 的 cell 风格。
  2. **B 方案显示 `BNavLineItem.getDrawable()`**：在自定义胶囊里显示百度渲染好的车道图；能保留“有车道图”的体验，但样式/分辨率/主题不受我们控制。
  3. **继续用超视距 `lane_arrow` 驱动现有 LaneGuide**：结构化和视觉都保留，但它是巡航路径预测，不一定与导航规划路线一致；在转弯/分叉路口有错配风险。
  4. **TLCruiser 的结构化车道**：`BNLaneInfoModel`/`RGLineItem`/`BNLaneAction` 可以提供车道数、每车道方向、推荐/可用车道；但它是红绿灯巡航页的数据，不是专业导航，且巡航不能与导航同时使用；适合未来主页/巡航态升级，不适合导航态。
- 建议：导航态 A 方案用百度车道图（隐藏我们的 LaneGuide）；B 方案只有在官方 Demo 验证 `ADD_MAP=false` + 导航引擎数据完整时才考虑 drawable；不要用超视距车道去“猜”导航路线。

### 7.4 速度/限速/超速

- `onSpeedUpdate(speed, speedLimit)` 给当前车速和限速；`onOverSpeed` 给超速事件。
- 现有仪表的速度来自 App 的 `SpeedFilter`；导航态建议：
  - 速度表继续用 App 的 GPS/speed（与现有 UI/滤波一致），或使用 `BNaviLocation.speed`（导航滤波）二选一，不要两边混用。
  - 限速牌/超速判定用导航的 `speedLimit`（路线相关）；现有超视距 `speedLimit` 在导航态作为回退。
  - 超速提示只保留一套：要么 App beep，要么导航语音/`onOverSpeed`；避免同时响。
- `BNCameraInfo.getSpeedLimit()` 与 `onSpeedUpdate.speedLimit` 分开：前者是电子眼限速，后者是道路限速，正好满足“道路限速 vs 电子眼实际测速”的区分。

### 7.5 数据仲裁与生命周期

建议新增（未来实现，不是本轮）：

```
NavigationController
  ├─ NaviEngine (init/auth/routePlan/start/stop)
  ├─ NaviDataBridge (IBNaviListener, TrafficLightListener, IBNaviViewListener)
  ├─ NavigationRepository (StateFlow<NavigationState/GuidanceData>)
  └─ SourceArbitrator (navigation vs horizon/http)
```

- 导航中：`SourceArbitrator` 把导航数据置为最高优先级；`CruiseViewModel`/胶囊读取统一 `GuidanceState`；超视距 WS 暂停或降频，避免覆盖和配额。
- 退出导航：恢复超视距数据；电子眼/车道/红绿灯回到现有逻辑。
- 生命周期：
  - App 启动：地图 SDK 隐私/初始化 → 导航 SDK 初始化（异步，不阻塞主页首帧）→ 授权结果。
  - 搜索/算路：在主页/地图展开态完成；算路失败/取消有明确状态。
  - 开始导航：创建导航宿主/View → 转场 → 注册监听 → 开始。
  - 偏航/重算：SDK 内部处理，UI 通过 `onStartYawing/onYawingSuccess/onRouteForceSwitch` 更新。
  - 到达/退出：注销监听 → 停止导航 → 恢复现有地图/数据源。
  - 后台：导航需要前台服务/通知；现有 `CruiseService` 可复用定位前台服务，但导航语音/屏幕常亮/后台绘制需单独验证。

---

## 8. 技术难点与风险

| 风险 | 影响 | 说明/缓解 |
|---|---|---|
| 结构化车道不开放 | 高 | 专业导航只给 drawable；现有 LaneGuide 无法在导航态完全复用。A 方案隐藏 LaneGuide 用百度车道图；B 方案需 drawable/回退 |
| 地图 SDK 被替换 | 高 | 当前 8.2.0 → Map-Navi 9.0.2；API 面基本兼容，但常驻真图/快照/模糊/DstOut/zoom 必须完整回归 |
| `ADD_MAP=false` 未验证 | 高 | 官方说明极少；B 方案能否用现有 TextureMapView 是 Phase 0 关键实验 |
| 包体/内存 | 高 | arm64 原生库 +56MB，APK 可能 75–100MB；需要 ABI split/App Bundle；双地图实例内存 |
| 授权/服务范围 | 高 | 导航/检索/TTS/高清/车道级/红绿灯覆盖需控制台确认；不能假设地图 AK 自动覆盖所有服务 |
| TTS 独立授权 | 中 | AI 语音 App ID/Key/Secret + 地图控制台 audio_key/authSn；未申请则无语音 |
| OkHttp 版本冲突 | 中 | 当前 4.12；官方 FAQ 建议 3.11；需依赖排除/降级/实测 |
| AppCompat/主题/生命周期 | 中 | 导航 UI 依赖 AppCompat/Lottie；当前 ComponentActivity + Compose；建议独立 NaviHostActivity |
| SurfaceView vs TextureView | 中 | 导航自带 MapView 是 SurfaceView；当前地图是 TextureView；叠层/转场/截图/模糊行为不同 |
| 双定位/双数据源 | 中 | 导航 SDK 默认定位 vs 现有 LocationRepository；建议 externalLocation + 单一定位源；超视距导航中暂停 |
| 坐标一致性 | 中 | 搜索 BD09、GPS WGS84、导航初始化坐标系、路线节点坐标系；需统一转换/验证 |
| 红绿灯/电子眼字段语义 | 中 | `BNCameraInfo.type`、`BNLightData.color/direction` 官方未完整枚举；需真机日志标定 |
| 数据覆盖/实时性 | 中 | 导航/红绿灯/车道级覆盖因城市/道路而异；与超视距对比需实路测试 |
| 无离线导航 | 中 | 官方 FAQ 明确不支持；网络差时导航不可用 |
| 商业/配额条款 | 中 | 官方称免费无限，但 TTS/高级数据/商业使用需确认；不要假设无限制 |
| 前端回归 | 高 | 任何地图 SDK/依赖变更都可能影响现有 120fps 转场、模糊、快照、胶囊动画；必须跑 71 项测试 + 真机回归 |

---

## 9. 分阶段开发计划（建议）

### Phase 0：技术验证（1–2 周，不进入主线）

目标：把“能不能做”变成“有数据、有截图、有帧率/内存”的事实。

1. 在独立分支/独立 Demo 验证：
   - `BaiduMapSDK_Map-Navi:9.0.2` + `NaviTts:4.0.0` + `BaiduMapSDK_Search:9.0.0` 能否在当前 AGP 8.13/Kotlin 2.2/Compose 工具链下构建；
   - 导航 SDK 初始化/授权结果；
   - 一条测试路线：专业导航 View（A）与 `ADD_MAP=false` 自定义地图（B）各跑一次；
   - 记录 `IBNaviListener`/`TrafficLightListener` 原始日志：电子眼类型/距离/限速、红绿灯颜色/倒计时/方向、车道 `BNavLineItem` resName、`BNCameraInfo` 类型码；
   - 对比超视距同路段数据。
2. 验证 `ADD_MAP=false`：导航 View 是否正常、地图归属、路线/车标/放大图、生命周期、返回、后台。
3. 验证包体/ABI/依赖冲突/启动时间/内存；出一份数据对比表。
4. 验收：明确 A/B 哪条可行；明确电子眼/红绿灯/限速/车道各自可用性；明确授权/TTS/覆盖缺口。

### Phase 1：地图 SDK 迁移 + 搜索/路线预览（2–3 周）

1. 将 `BaiduMapSDK_Map:8.2.0` 替换为 `BaiduMapSDK_Map-Navi:9.0.2`；补齐权限/隐私/多 Dex/ABI split/ProGuard。
2. 全量回归现有地图：常驻真图、快照模糊、双蒙版、DstOut、zoom 18/16.604（横屏 18）、中性加载、三胶囊动画、71 项单测；真机 120fps/内存。
3. 新增 Search SDK：搜索框、Sug/POI、结果列表、选中目的地。
4. 新增 Navi 路线规划 + 路线预览：`BNRoutePlanInfos`、多路线卡片、`selectRoute`；在现有地图上画路线。
5. 验收：搜索→选点→路线预览可用；现有主页/地图回归通过；不改变前端动画/转场。

### Phase 2：正式导航接入（3–4 周）

1. 导航宿主/导航 View/生命周期/返回/到达/偏航/重算/多路线。
2. `NaviDataBridge`：`IBNaviListener`、`TrafficLightListener`、`IBNaviViewListener` → 领域模型。
3. 三胶囊接入：电子眼、红绿灯、限速/超速；车道按 Phase 0 结论（A：百度车道图；B：drawable/回退）。
4. 数据仲裁：导航态暂停/降频超视距；退出恢复。
5. TTS/语音/超速提示去重；后台/前台服务/通知；屏幕常亮。
6. 验收：完整导航可用；胶囊数据正确；导航退出恢复主页；无重复报警；无崩溃/ANR；路测通过。

### Phase 3：自定义 UI / 高级能力（可选，2–3 周）

- 如果 Phase 0 证明 `ADD_MAP=false` 可行：把导航地图/路线/车标接到现有 TextureMapView，自定义逐转卡/车道/胶囊，保留 Velora 视觉。
- 验证 `enableHdNavi`/车道级/高清地图的授权与数据；验证红绿灯覆盖。
- 评估 TLCruiser 的结构化车道（巡航态）是否能升级主页 LaneGuide；注意巡航不能与导航同时使用。
- 验收：导航 UI 与 Velora 视觉一致（或明确接受的差异）；性能/内存达标。

### Phase 4：硬化与发布（1–2 周）

- 弱网/丢星/偏航/隧道/后台/权限拒绝/授权失败/算路失败/到达/退出。
- 真机 120Hz、内存、发热、耗电、启动时间、APK 体积。
- 隐私政策/第三方 SDK 清单/TTS 授权/商业条款。
- 回归 71 项测试 + 全量 UI/导航路测。

---

## 10. 功能可行性判断表

| 功能 | 可行性 | 依据/限制 |
|---|---|---|
| 目的地搜索（Sug + POI） | 高 | Search SDK 官方支持；UID 可用于算路 |
| 驾车路线规划 | 高 | Navi `IBNRoutePlanManager` 官方支持 |
| ETA/剩余距离/时间 | 高 | `onRemainInfoUpdate` + `BNRoutePlanItem` |
| 多路线/路线切换 | 高 | `setMultiRouteEnable` + `BNRoutePlanInfos` + `selectRoute` |
| 偏航/重算 | 高 | SDK 内部 + `onStartYawing/onYawingSuccess/onRouteForceSwitch` |
| 专业导航 UI | 高 | 官方 View + 生命周期；自定义有限 |
| 自定义导航 UI（现有地图） | 中/需原型 | `ADD_MAP=false` + `IBNMapManager`/TextureMapView；官方说明不足 |
| 当前路名/逐转/路况 | 高 | 官方回调 |
| 电子眼结构化数据 | 高（数据覆盖待测） | `onCameraInfoChanged(BNCameraInfo)`；类型码需标定 |
| 道路限速/超速 | 高 | `onSpeedUpdate/onOverSpeed` |
| 红绿灯状态/倒计时 | 中高（覆盖/授权待测） | `setTrafficLightListener` + `BNTrafficLight`；官方文档少 |
| 结构化车道（导航） | **低/不开放** | 专业导航只给 `BNavLineItem` drawable |
| 推荐车道/可用车道（导航） | 低 | 专业导航无；TLCruiser 巡航有 |
| 结构化车道（TLCruiser 巡航） | 高（巡航限定） | `BNLaneInfoModel`/`RGLineItem`；不能与导航同用 |
| 车道级/HD 导航 | 未知/需授权 | `enableHdNavi`；覆盖/授权/是否仅 UI 需实测 |
| 道路 link 属性 | 中 | `BNRouteLinkInfo`/RouteLinkDataListener；键值/暴露需原型 |
| 实时路况/事件 | 高 | `onRoadConditionInfoUpdate`、`getForwardRoadEvent` |
| 内置 TTS | 中 | 需单独 TTS 授权/audio_key |
| 后台导航 | 中/需实测 | 官方有 onBackground/前台服务；与现有定位服务协调 |
| 现有地图复用 | 中/需原型 | 导航自带 MapView；`ADD_MAP=false` 是唯一希望；版图 SDK 替换 |
| 离线导航 | 不可行 | 官方 FAQ 明确不支持 |
| 完全替代超视距 | 不可行 | 结构化车道、巡航数据仍有价值；导航是路线相关产品 |

---

## 11. 官方参考文档

### 导航 SDK 官方文档
- 概述：https://lbsyun.baidu.com/docs/android?title=android-navsdk/index
- 导航实时数据获取：https://lbsyun.baidu.com/docs/android?title=android-navsdk/guide/realtimedata
- 实时导航与模拟导航：https://lbsyun.baidu.com/docs/android?title=android-navsdk/guide/professional-nav
- 驾车路线规划：https://lbsyun.baidu.com/docs/android?title=android-navsdk/guide/driving
- 路线结果页：https://lbsyun.baidu.com/docs/android?title=android-navsdk/guide/routeresult
- 多路线导航：https://lbsyun.baidu.com/docs/android?title=android-navsdk/guide/multiroute
- 高级功能：https://lbsyun.baidu.com/docs/android?title=android-navsdk/guide/advancefun
- 自定义 UI 控件：https://lbsyun.baidu.com/docs/android?title=android-navsdk/guide/customUI
- 其他自定义能力：https://lbsyun.baidu.com/docs/android?title=android-navsdk/guide/customOther
- 轻导航：https://lbsyun.baidu.com/docs/android?title=android-navsdk/guide/SimulateNavi
- 智能巡航：https://lbsyun.baidu.com/docs/android?title=android-navsdk/guide/smartinspection
- 传入外部 GPS：https://lbsyun.baidu.com/docs/android?title=android-navsdk/guide/OuterGPS
- 丢星回调：https://lbsyun.baidu.com/docs/android?title=android-navsdk/guide/lostStar
- 工程配置与 SDK 集成：https://lbsyun.baidu.com/docs/android?title=android-navsdk/guide/projectConfiguration
- 隐私/授权注意事项：https://lbsyun.baidu.com/docs/android?title=android-navsdk/guide/create-project/attention
- 自动部署（Gradle 依赖）：https://lbsyun.baidu.com/docs/android?title=android-navsdk/guide/autodeploy
- 手动部署：https://lbsyun.baidu.com/docs/android?title=android-navsdk/guide/manualdeploy
- 常见问题：https://lbsyun.baidu.com/docs/android?title=android-navsdk/guide/questions
- 更新日志：https://lbsyun.baidu.com/docs/android?title=android-navsdk/theupdatelog
- 相关下载（V8.0.3）：https://lbsyun.baidu.com/docs/android?title=android-navsdk/navsdk-android-download
- 类参考（7.1.2，部分语义仍适用）：https://mapopen-pub-androidsdk.cdn.bcebos.com/nav/doc/7.1.2/index.html

### 地图/检索 SDK 官方文档
- 地点输入提示检索：https://lbsyun.baidu.com/docs/android?title=androidsdk/guide/search/suggestion
- POI 检索：https://lbsyun.baidu.com/docs/android?title=androidsdk/guide/search/poi
- 驾车路线规划（地图 SDK，仅路线/画线）：https://lbsyun.baidu.com/docs/android?title=androidsdk/guide/route/drive

### 官方 Maven 产物（用于核对 9.0.2 类/字段）
- `BaiduMapSDK_Map-Navi:9.0.2` POM：https://repo1.maven.org/maven2/com/baidu/lbsyun/BaiduMapSDK_Map-Navi/9.0.2/BaiduMapSDK_Map-Navi-9.0.2.pom
- `carnavi:9.0.2` POM：https://repo1.maven.org/maven2/com/baidu/lbsyun/carnavi/9.0.2/carnavi-9.0.2.pom

> 说明：本报告中的类/方法/字段（如 `IBNaviListener.onCameraInfoChanged`、`BNCameraInfo`、`BNTrafficLight`、`BNLaneInfoModel`、`IBNTLCruiserPageManager.ITLCruiseDataListener`、`IBNMapManager`、`BNaviCommonParams.ProGuideKey.ADD_MAP`）均通过 `javap` 在上述官方 9.0.2 AAR 中核对；官方文档页未逐项说明的，已在正文标注“需实测/文档未完整说明”。

---

## 12. 最终建议（给决策用）

1. **不要现在就接**：先用 Phase 0 的 A/B 原型确认 `ADD_MAP=false`、授权、TTS、红绿灯/电子眼/车道数据的真实可用性；这决定是走“现有地图 + 导航引擎”还是“专业导航 View + 胶囊叠层”。
2. **导航和超视距不是替代关系**：导航负责路线/逐转/ETA/电子眼/限速/红绿灯（路线相关）；超视距继续负责结构化车道、巡航数据和退出导航后的主页体验。
3. **最可能的产品形态**：
   - 搜索/路线预览：现有 Velora 地图 + 自定义 Compose UI；
   - 正式导航：如果 B 可行，现有地图 + 自研 HUD + 导航引擎；否则 A 的百度导航 View + 我们的胶囊叠层；
   - 车道：导航态接受百度车道图（A）或 drawable（B）；不要假装专业导航能提供结构化车道。
4. **先解决授权和包体**：TTS 单独授权、导航/检索服务开通、HD/车道级/红绿灯覆盖确认；APK 体积/ABI split/依赖冲突（OkHttp/AppCompat）是上线前必须过的硬门槛。
