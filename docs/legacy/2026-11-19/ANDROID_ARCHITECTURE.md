# Android 架构说明（已实现）

- 日期：2026-11-09
- 包名：`com.zouhu.speedlimit` · 单模块 `:app`
- 语言/UI：Kotlin + Jetpack Compose + StateFlow

## 工具链（已验证可构建）
| 项 | 版本 |
|---|---|
| Gradle wrapper | 8.13 |
| AGP | 8.13.2 |
| Kotlin / compose / serialization plugin | 2.2.20 |
| Compose BOM | 2024.06.00（Compose 1.6.8 / Material3 1.2.1） |
| compileSdk / targetSdk / minSdk | 34 / 34 / 26 |
| JDK | 17（`<workspace>\.tools\jdk17`） |
| 关键依赖 | core-ktx 1.13.1 · activity-compose 1.9.0 · lifecycle 2.8.2 · datastore-preferences 1.1.1 · coroutines 1.9.0 · OkHttp 4.12.0 · kotlinx-serialization-json 1.7.3 |

> 锁定旧 BOM/androidx 以避开缺失的 android-35；首次依赖同步走阿里云镜像（settings.gradle），无需代理。

## 分层与目录
```
app/src/main/java/com/zouhu/speedlimit/
  domain/model/        Enums, GpsSample, CameraInfo, Lane, IntervalSnapshot, RoadData
  domain/engine/       OverspeedDetector, IntervalEngine, SpeedFilter, LimitTransitionDetector, DistanceFormat
  provider/            SpeedLimitProvider(接口), DemoState, SimulationProvider
  provider/baidu/      BaiduCruiseProvider
  data/location/       GnssLocationSource, LocationRepository
  data/settings/       SettingsRepository(DataStore), AppSettings
  data/map/baidu/      BaiduCruiseApi(OkHttp), BaiduDtos(serialization), BaiduMappers
  data/log/            JsonlDebugLogger
  service/             CruiseService(前台 location 类型)
  di/                  AppGraph(手动 DI + providerFlow)
  ui/                  MainActivity, CruiseViewModel
  ui/theme/            Color(SlmColors 深/浅), Theme, Type
  ui/component/        SpeedGauge, LimitSign, IntervalAvgCircle, LaneGuide, CameraCapsule, StatusBadge, ConnectionIndicator, MapBackdrop
  ui/screen/           CruiseScreen(竖/横), DemoPanel
```

## 数据流
1. `GnssLocationSource`（GPS_PROVIDER，1Hz）→ `LocationRepository.latest: StateFlow<GpsSample>`。
2. `CruiseViewModel` combine：`providerFlow.flatMapLatest{observeRoadData}` + `sim.demo` + 连接状态 + GPS + 设置 → 每帧把 GPS 喂给 `provider.updateLocation()` → 计算 `CruiseUiState`。
3. Compose `CruiseScreen` 订阅 `state` 渲染；`DemoPanel` 驱动仿真/设置。

## 数据源抽象与切换
- `SpeedLimitProvider`：connect/disconnect/startCruise/stopCruise/updateLocation/observeRoadData/connectionStatus。
- `SimulationProvider`：离线复刻原型演示循环（默认，无需 AK/GPS）。
- `BaiduCruiseProvider`：OkHttp GET `api_cruise/v1/detection|refresh`，`ext_info=20`(电子眼0x04|车道0x10)，3s 节流；`BaiduMappers` 把响应映射为 `RoadData`（车道右→左反转、direction 码映射、限速仅取电子眼 speed_limit、haversine 估算距离）。
- 切换：`AppGraph.providerFlow` + 设置 `providerMode`/`baiduAk`；ViewModel 监听设置自动 `useBaidu`/`useSimulation`，`flatMapLatest` 重订阅。启用百度会同时开启真实 GPS。

## 安全契约（OverspeedDetector，已单测）
- limit=null → UNKNOWN（不判超速、显式"限速未知"）。
- 无电子眼 → NORMAL（永不标红）。
- 区间内瞬时 → 只 OVER 不 SEVERE。
- 有电子眼：>limit×(1+阈值) → SEVERE(闪)；>limit → OVER(红)；否则 NORMAL。阈值默认 10%（持久化设置）。

## 前台服务与权限
- `CruiseService` foregroundServiceType=location；通知显示车速。
- 权限：FINE/COARSE_LOCATION、FOREGROUND_SERVICE(_LOCATION)、POST_NOTIFICATIONS、INTERNET。
- MainActivity 先运行时授权再 startForegroundService；设置 useRealGps 开关控制启停。

## 构建 / 测试
- `build.ps1`：自动发现 JDK17 → `assembleDebug` → `dist/SpeedLimitMeter-v1.apk`。
- `test.ps1`：`testDebugUnitTest`。
- 装饰地图为 `MapBackdrop` Canvas 风格化矢量（非真实瓦片，无地图 SDK）。

## 待真机/真实数据核实（Phase 4/5）
- 百度真实响应：坐标系转换（WGS84→bd09/gcj02 的距离精度）、区间电子眼表示、完整 direction 码表、电子眼"前方"语义与距离。
- 真机：GPS 低速漂移/隧道丢星、前台服务后台存活、权限拒绝降级、断网恢复。
- 个人非商用合规边界与配额（发布前确认）。