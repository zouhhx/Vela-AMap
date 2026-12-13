<div align="center">

# Velora AMap

全高德 SDK 实验版 · 极简巡航测速与无头导航仪表

<br>

[下载 APK](https://github.com/zouhhx/Velora-AMap/releases) · [开发文档](project-docs/) · [正式版 Velora（百度）](https://github.com/zouhhx/Velora)

</div>

---

**Velora AMap** 是 [Velora](https://github.com/zouhhx/Velora) 的独立全高德实验版（包名 `com.zouhu.speedlimit.amap`，可与正式版 `com.zouhu.speedlimit` 同机共存、数据沙盒完全独立）。

全面迁至高德一体化合包 `navi-3dmap-location-search` `11.3.100`（`arm64-v8a` 全部 `.so` 原生 16 KB 页对齐），彻底移除百度 SDK、RxJava 与 Glide，延续 Velora Apple 式极简设计系统、限速对象三分、提示与警示分离及无超速提示音等核心理念。

## 核心特性

- **120 FPS 地图交互与快捷底图切换**：单 `TextureMapView` 不重建、统一 `16.8f` 比例尺、零 Offscreen 羽化展开/收起与事件驱动按需渲染；大地图右下角内置 3 档底图快捷切换（离线极简自定义 / 高德标准 / 高德导航），夜间导航自动切入低眩光 `MAP_TYPE_NAVI_NIGHT`，退出导航通过冻帧两阶段无缝回切无闪现。
- **全自绘无头导航（无 `AMapNaviView`）**：自绘 5 档路况纹理色带（朝前白箭头 + 已走置灰）、路口 3D 转向箭头、3D 车标 + 正北指南针环、3D 建筑、3D 前瞻中心偏移与指数缩放耦合总览滑行；原生结构化 `AMapLaneInfo` 推荐车道高亮；小米 MiMo TTS 直连播报（精简播报 / 高德原生，支持后台与锁屏连续播报）。
- **搜索 V2 与纯净路线预览**：输入联想防抖 + 子 POI 芯片 + 导航入口点；路线与目标视野瓦片双确认就绪前以纯净中性占位遮罩呈现，加载完成后一次性完整淡入。
- **高德自由巡航电子狗 & 零百加速**：基于 `startAimlessMode(3)` 仅在 800m 活跃测速电子眼自身限速下触发标红与全屏四边红光闪烁（`SevereEdgeGlow`）；内置纯 GPS 0–100 km/h 零百加速与离线 MiMo 语音。

> **验证状态说明**：120 FPS 地图展开/拖动、3 档底图与夜间退导航零闪现、冷缓存长途路线预览、高德搜索 V2 与统一诊断页已通过**室内真机验证**；自由巡航电子狗（`AimlessMode`）、真实道路导航电子眼/区间测速/偏航/实车 TTS 与零百实车精度目前均为 **【未验证】**，详见 [BUG_TRACKER.md](project-docs/BUG_TRACKER.md)。

## 使用与构建

- **直接安装**：在 [Releases](https://github.com/zouhhx/Velora-AMap/releases) 下载发行包即可安装体验（与正式版共存）；如需更换自己的高德 Key 或 MiMo Key，可在 **展开地图右上角设置 → 数据服务与密钥** 内覆盖配置（同时支持一键复制包名与签名 SHA-1）。
- **源码编译**（仓库源码严格零密钥）：
  1. 复制 `local.properties.example` 为 `local.properties`，填入高德 Android Key（绑定包名 `com.zouhu.speedlimit.amap` + 本机签名 SHA-1）及可选的 MiMo Key；
  2. 运行构建与双端单测：
     ```powershell
     .\gradlew.bat testDebugUnitTest testReleaseUnitTest assembleDebug --no-daemon
     python tools\check_16kb_alignment.py app\build\outputs\apk\debug\app-debug.apk
     ```

## 工程文档

完整架构、已拍板决策、高德 SDK `11.3.100` 实证坑点、设计规范与待验证清单见 [project-docs/](project-docs/)（建议从 [project-docs/README.md](project-docs/README.md) 与 [project-docs/HANDOFF.md](project-docs/HANDOFF.md) 读起）。

---

<sub>Kotlin 2.2 · Jetpack Compose · AMap SDK 11.3.100 (16 KB Aligned) · OkHttp · EncryptedSharedPreferences · MiMo TTS</sub>
