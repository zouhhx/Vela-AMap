# HANDOFF.md — Velora AMap 实验版当前交接状态

> 版本：`3.1.1-amap.1`（`applicationId = com.zouhu.speedlimit.amap`，应用名 `Velora AMap`）  
> 隔离方式：**独立物理副本**（自正式版 `v3.1.1` / `91d5912` 导出，独立本地 Git 仓库，无远端；原正式版仓库零改动）  
> 依赖基线：`com.amap.api:navi-3dmap-location-search:11.3.100_3dmap11.3.100_loc11.3.101_sea9.8.1`（已彻底移除百度地图/导航/搜索 SDK、RxJava 1.3.8、Glide 4.16.0、BNGlide4）

---

## 1. 当前自动化验证事实

- **JVM 单测**：**338 total / 336 passed / 2 skipped / 0 failures**（含 `AmapSdkDependencyTest` 3 条 + `AmapMappersTest` 5 条）；
- **Debug 构建**：`assembleDebug` 通过（产出本机调试包 `app/build/outputs/apk/debug/app-debug.apk`，约 `140.18 MiB`，内含本机 `local.properties` 凭据，**仅供个人真机测试，严禁外发**）；
- **16 KB 页大小对齐**：`tools/check_16kb_alignment.py` 实测 **9/9 个 `arm64-v8a/*.so` 全部 16 KB 对齐**（exit 0）。

---

## 2. 本轮已落地内容（代码 + 编译 + 单测通过）

1. **高德 SDK 初始化与隐私合规**：`data/map/amap/AmapSdk.kt`（统一调用 `MapsInitializer` / `ServiceSettings` / `AMapLocationClient` 三端 `updatePrivacyShow(ctx, true, true)` + `updatePrivacyAgree(ctx, true)` 与 Key 注入，并在 `AmapNaviCoordinator` 强制串联 `startAimlessMode` ↔ `startNavi` 互斥切换、关闭高德内置 TTS 音轨）；
2. **高德 `TextureMapView` 底图**：`ui/screen/MapScreen.kt` 完整保留 Velora v3.1.1 极简设计系统、单 View 羽化展开大地图（`aMap.getMapScreenShot` 边缘快照 + `DstOut`）、深浅色底图联动（`MAP_TYPE_NORMAL` / `MAP_TYPE_NIGHT` / `MAP_TYPE_NAVI` / `MAP_TYPE_NAVI_NIGHT`）、实时路况开关、GCJ-02 车标/路线/终点圆点、展开地图极简电子眼限速标点，以及无头导航 3D 跟随相机（`setPointToCenter` 下三分之一车标位 + 45° 倾角 + 拖图脱离与 6 秒/手动回正 + 2D 总览）；
3. **高德巡航电子狗适配器**：`provider/amap/AmapCruiseProvider.kt` + `AmapMappers.kt`（`startAimlessMode(3)` + `AimlessModeListener`），严格遵守「限速对象三分」与「提示与警示划清」（`RoadData.speedLimit` 恒为 `null`，仅活跃测速电子眼自身限速触发标红与全屏红光闪烁，无超速提示音）；
4. **高德搜索 V2**：`ui/nav/NavSearchScreen.kt` 接入 `GeocodeSearch` + `Inputtips` + `PoiSearchV2`（`ShowFields(CHILDREN | NAVI)` 支持子 POI 芯片与导航入口点；输入联想 450ms 防抖且 ≥2 字触发，保护个人 5,000 次/月搜索配额）；
5. **高德无头导航**：`data/nav/AmapNavSource.kt` 接入多路线规划、路线切换、`NaviType.GPS` 引导、`AMapLaneInfo` 结构化车道、`updateCameraInfo` 测速电子眼、`updateIntervalCameraInfo` 区间测速与 `onGetNavigationText` → MiMo `TtsPlayer` 播报；
6. **设置与密钥页**：`SettingsScreen.kt` 精简为「高德 Android Key + 当前安全码（`com.zouhu.speedlimit.amap`）+ MiMo / TTS Key + 高德电子狗巡航状态」，语音来源切换为「精简播报 / 高德原生」。

---

## 3. 【未验证】清单（严禁写成已验收）

> **纪律**：编译通过与单测全绿 ≠ 真机/实车可用。以下全部项当前均为 **【未验证】**：

### 室内真机即可先验（P0）
1. **双开共存安装**：`Velora AMap`（`com.zouhu.speedlimit.amap`）与手机现有正式版 `Velora` 同机安装互不覆盖、数据独立；
2. **高德 Key 鉴权与底图加载**：主页右上角小地图高德瓦片正常出图、羽化边缘平滑无重影、点击展开/收起弹簧流畅、深色/浅色切换底图同步变色、实时路况开关正常；
3. **高德搜索与多路线预览**：输入目的地联想、点搜索出子 POI 芯片、选点后画出蓝色路线与红色终点圆点、多方案切换与地图 fit 正常；
4. **点击开始导航**：能正常切入 3D 驾驶视角与 `NavHud`、单指拖图浮现「回正」按钮、点击「总览」/退出导航干净复位为 2D 浏览态且无残影；
5. **零百加速与 Debug 双演示页**：确认继承自 v3.1.1 的功能无回归。

### 需真实道路 / 实车验证（当前无车，长期【未验证】）
6. **高德巡航电子狗（`startAimlessMode(3)`）实车表现**：真实道路行驶时电子眼坐标打点、距离递减、限速数值（`limitSpeed`）、过滤非测速设施及区间测速行为；
7. **高德导航态实时引导**：`onNaviInfoUpdate` 转向与距离、`AMapLaneInfo` 实时车道高亮、`updateCameraInfo` / `updateIntervalCameraInfo` 电子眼与区间均速、3D 车头朝上旋转平滑度、偏航重算与 MiMo TTS 实车/锁屏播报听感。
