# IMPLEMENTATION_STATUS.md — Vela AMap 里程碑实施记录

> 版本基线：`1.3.7`（`versionCode 54`，2027-01-01 更新）。
> 纪律：**代码修改不等于问题解决；单测全绿不等于真机验收；室内冒烟不等于实车可用。**
> 后续每次里程碑提交按「背景 / 实际改动 / 验证状态（严格区分证据等级）」三段式在文末追加。

---

## 1. 里程碑总览表

| 阶段 | 提交 | 日期 | 一句话摘要 | 最高证据等级 |
|---|---|---|---|---|
| M0 | `cc67f66` | 2026-12-11 | 从正式版 `v3.1.1 (91d5912)` 物理切出独立仓库并隔离 `com.zouhu.speedlimit.amap` | 【代码确认】 |
| M1 | `be61a49` | 2026-12-11 | 全量迁移至高德 SDK `11.3.100`（底图/搜索 V2/无头导航/巡航电子狗/隐私合规） | 【单测 + 室内真机确认】 |
| M2 | `68dbdc1` | 2026-12-12 | 120 FPS 小地图展开/拖动重构、统一 `16.8f` 缩放与离线自定义底图样式 | 【单测 + 室内真机确认】 |
| M3 | `078c2d8` | 2026-12-13 | 3 档底图快捷切换器、高德真实模拟导航与高德真实能力双演示/诊断 | 【单测确认】 |
| M4 | `a422e8a` | 2026-12-13 | 首次引入跨模式两阶段样式保护与预览暂停主地图防竞争 | 【单测确认】 |
| M5 | `6105383` | 2026-12-13 | 自绘无头导航视觉大升级（宽幅路况色带/已走置灰/3D 转向箭头/车标指南针/3D 建筑） | 【单测确认】 |
| M6 | `e52e549` | 2026-12-13 | 修复精简语音被 1 Hz 距离刷新取消、高德废弃三参清空车道与单参语音双播 | 【字节码 + 单测确认】 |
| M7 | `a2b438f` | 2026-12-13 | 合并重构统一 Compose 诊断与日志页 `AmapDiagActivity` | 【单测 + 室内真机确认】 |
| M8 | `30b6e5e` | 2026-12-13 | 夜间导航直切 `MAP_TYPE_NAVI_NIGHT`、总览/回正修复、预览刷新与冷启动去阻塞 | 【单测 + 室内真机确认（夜间样式）】 |
| M9 | `51256d0` | 2026-12-13 | 进导航静止初始切线方位、移除 `setPointToCenter` 改 3D 前瞻偏移 + 指数耦合总览滑行、修白箭头朝向 | 【单测确认】 |
| M10 | `7fe4efd` | 2026-12-13 | 路线预览双确认中性遮罩 + 退出夜间导航冻帧两阶段遮罩 + `project-docs/` 完整重构 | 【单测 + 室内真机 4/4 确认】 |
| M11 | `e0804d6` → `c47d7be` → `519e5fd` → `02f3143` | 2026-12-13 ～ 2026-12-15 | 公开仓清理、升级 `1.0.0-beta / 41` 发布 GitHub Release、能力对比表 `README.md` 与文档基线对齐 | 【代码 + 单测确认】 |
| M12 | `c1ab9c4` → `fd18e4b` → `8cdc1f7` | 2026-12-16 | Release 化发版脚本 + 诊断迁入 `main`（限容轮转/去坐标）+ 组件 `exported="false"` + 切断旧百度凭据注入 + 算路竞态/巡航残留/停车归零/区间端点/搜索防双发/`Q-30`/服务健康/主页 `≤500m` 文案修复 + 替换 GitHub Release `v1.0.0-beta` 为正式 Release 包 & 更新 `Velora-Baidu` 外链 | 【代码 + 字节码 + 双端单测 + Release 校验确认】（真机/实车【未验证】） |
| M13 | `b051ad1` | 2026-12-17 | 修复路线预览页透明遮罩永不卸载致地图手势与选路卡片全部失效；补显高速预估过路费 `¥XX`；切避堵多路线策略并实现 `≥3` 卡单屏 2 卡横滑防截断 + 替换 GitHub Release `v1.0.0-beta` 为 M13 正式 Release 包 | 【单测 + Release 校验 + 室内真机确认】 |
| M14 | `eba344e` | 2026-12-17 | 落地高德 `frontLane` 复合车道单分支高亮（推荐分支纯白、其余分支淡灰）+ `hideLaneInfo` 诊断日志；同步百度端 `FORK_BOTH` 三向箭头 1.28:1 宽画布与高锚定描边；MiMo TTS 增加 `米，` 逗号停顿与转向词第三声（`zhuǎn`）发音指令加固 + 替换 GitHub Release `v1.0.0-beta` 为 M14 正式 Release 包 | 【单测 + Release 校验 + 真机确认（复合车道单分支高亮，其余待复测）】 |
| M15 | `6a4e487`（Tag `v1.0.0`） | 2026-12-17 | 正式版定调：版本升级至 `1.0.0 / 42`、确立 `D-14` 正式版与语义化版本规范（Bug 修复 PATCH / 小功能 MINOR / 不兼容 MAJOR）；按 `D-13` 发布独立 Tag `v1.0.0` 与独立 GitHub Release `v1.0.0`（历史 `v1.0.0-beta` 永久保留） | 【代码 + 单测 + Release 校验确认】（真机/实路【未验证】） |
| M16 | `251b83c` | 2026-12-18 | 搜索排序优化：标点无关匹配、公交站/编号出入口降权、地铁↔公交模式错配降权；有定位的分类词（「地铁站」等）打字联想改用单次附近 `PoiSearchV2` + `distanceSort`（替换 Inputtips，不增加请求数） | 【单测 + 真机联网确认（`AMAP-SEARCH-01`，2026-12-18）】 |
| M17 | `fa38b27`（Tag `v1.0.1`） | 2026-12-18 | 发布 `1.0.1 / 43` 修复版本（含 M16 搜索排序/分类附近召回）；构建校验 Release APK 并按 `D-13` 发布独立 Tag 与独立 GitHub Release `v1.0.1`（历史 `v1.0.0` 永久保留；`v1.0.0-beta` Release 已由用户删除，Tag 保留） | 【单测 + Release 校验 + 真机联网确认（`AMAP-SEARCH-01`）】 |
| M18 | `676799b` | 2026-12-18 | 修正到达目的地播报语料：`NavManeuver.ARRIVE` 指令固定输出「前方X米，到达目的地」，不再拼接「进入+目的地」；新增 `NavVoiceTextTest` 用例 | 【单测 + 真机确认（`AMAP-NAV-05`，2026-12-18）】 |
| M19 | `a66329d` | 2026-12-18 | 到达后自动返回主大底图：到达态保持 4 秒（`NAV_ARRIVAL_AUTO_EXIT_DELAY_MS = 4000L`，留出到达横幅与 TTS 时间）后自动调用 `navSource.stop()` 结束导航；期间手动退出仍可立即返回 | 【构建 + 单测回归确认】（真机【未验证】） |
| M20 | `697eda8` | 2026-12-18 | 到达自动退出触发从 `CruiseScreen` 的 `LaunchedEffect` 迁入 `AmapNavSource` 主线程 `Handler` 延迟任务（脱离 Compose 生命周期，锁屏/后台到达仍可触发 `stop()`）；`stop()`/`startGuide()` 取消挂起任务；新增 `shouldAutoExitAfterArrival` 单测 | 【单测 + 构建确认】（真机锁屏/后台到达【未验证】） |
| M21 | `f58c1a5`（Tag `v1.1.0`） | 2026-12-18 | 发布 `1.1.0 / 44` 正式版本（含 M18 到达播报修正、M19/M20 到达后 4 秒自动返回主大底图与触发点迁出 Compose 生命周期）；构建校验 Release APK 并按 `D-13` 发布独立 Tag 与独立 GitHub Release `v1.1.0`（历史 `v1.0.0` / `v1.0.1` 永久保留） | 【单测 + Release 校验 + 真机确认（`AMAP-NAV-05`；`AMAP-NAV-06` 待测）】 |
| M22 | `a236f45`（Tag `v1.1.1`） | 2026-12-20 | 独立代码复核修复并发布 `1.1.1 / 45`：分类词附近 `PoiSearchV2` 半径放宽至 50 km 防高速/郊区搜空；`SearchRanking` 前置模式错配降权、地铁分类出入口降权（不误伤地库充电站）、尾括号出入口识别；到达自动退出收口主线程加代数令牌并等待 MiMo 到达 TTS 播完再留 1.5s 缓冲（最短 4s / 上限 10s）；脱敏 `TAKEOVER_LOG.md` 本机路径并统一文档口径 | 【单测 + Release 校验确认】（真机【未验证】） |
| M23 | `819e136`（Tag `v1.2.0`） | 2026-12-21 | 产品更名 `Velora AMap → Vela AMap` 与「D · 仪表弧 2.0」新图标落地并发布 `1.2.0 / 46`：固定纯白底 `#FFFFFF` + 青蓝渐变 `#0A95B8 → #22C1D6`（单色图标 + 状态栏图标同步更新），同步应用名/通知标题/设置页链接/脚本产物名/热文档，远端切换至 `Vela-AMap`，保留包名/签名/内部标识符与历史 Release 不动 | 【单测 + Release 校验确认】（真机【未验证】） |
| M24 | `2115faf`（Tag `v1.3.0`） | 2026-12-22 | 导航道路限速接入与电子眼脱敏诊断增强并发布 `1.3.0 / 47`：`AmapNavSource` 升级实现 `AMapNaviDriveListener.onUpdateNaviSpeedLimitSection` 驱动左下角静态限速牌、`AmapSdk` 补齐 `NaviSetting` 隐私合规、`startNavi` 前后加固电子眼开关、补齐脱敏 `[AMAP_ROUTE]/[AMAP_SPD_LIMIT]/[AMAP_CAM]/[AMAP_ICAM]` 诊断日志并修正 `AMAP-BND-03` 口径 | 【字节码 + 单测 + Release 校验确认】（实车【未验证】） |
| M25 | `5b3e64c`（Tag `v1.3.1`） | 2026-12-23 | 发布 `1.3.1 / 48` 修复版本（含 `dcbf394` / `df5ff1b`）：`BroadcastMode` 防静默抑制加固、三处零坐标脱敏诊断探针（`[AMAP_STRUCT]` / `[AMAP_CRUISE_PROBE]` / 原始 `[AMAP_CRUISE]`）、`CE-011` 离布局后台动画/定时器停转与根部低频导航投影订阅修复、`CE-013` 巡航主页下方空间分档优化与车道尺寸/箭头占比调整，以及注释/诊断头/文档事实校准 | 【字节码 + 双端单测 + Release 校验确认】（真机/实车【未验证】） |
| M26 | `7d18024`（Tag `v1.3.2`） | 2026-12-24 | 发布 `1.3.2 / 49` 修复版本：修复 `CE-014`（精简播报 `1000/500/200/50 m` 四档实距取整、`CompactTtsDispatcher` 防打断与到达自动退出闭环、`MimoTtsPrompt` 生僻地名整词引导并保留「转入」第三声提示、原生 `(pinyin)` 声调提取透传）与 `CE-015`（`NavWakeLockGuard` 导航态有限时长 `PARTIAL_WAKE_LOCK` 且到达窗不提前释放、巡航绝不持锁，`TtsPlayer` `prepare()` 前设导航 `AudioAttributes`、`TRANSIENT_MAY_DUCK` 焦点 `finally` 归还、`IOException` 250ms 快重试） | 【字节码 + 双端单测 + Release 校验确认】（实车听感与真机锁屏【未验证】） |
| M27 | `75aeec4`（Tag `v1.3.3`） | 2026-12-25 | 发布 `1.3.3 / 50` 实车深查修复版：基于 2026-12-25 实车日志与高德 SDK `11.3.100` 字节码/`.so` 反汇编独立复核，修复巡航 `AimlessFacilitySource` 双回调枚举空间碰撞并支持区间起终点 `25/26` 接近胶囊、修复导航 `SinkRouteObserver` 算路成功/失败双回调重复解析并在重算时对齐引擎 `naviPath`、补齐零坐标限流绑路/平行路/通知观测日志（`[AMAP_MATCH]/[AMAP_PARALLEL]/[AMAP_NOTIFY]`）并校准全量能力边界文档 | 【字节码 + `.so` 反汇编 + 双端单测 + Release 校验确认】（实车深度路测【未验证】） |
| M28 | `00d523d`（Tag `v1.3.4`） | 2026-12-26 | 发布 `1.3.4 / 51` 正式修复版：原样移植百度 `2a0b40d` 定稿的 `CE-017` 导航顶部一体化引导卡扁平紧凑化方案（转向层单行横向恒定 `56dp` + `REGULAR`/`COMPACT` 两档自适应、车道托盘 `56dp`、测速提醒条 `48dp`、三层全开 `161dp`、外圆角 `20dp` 与三层退场内容缓存防闪塌），保留高德全量业务数据源与警示逻辑，补齐高德提醒组合单测并经用户真机装包确认满意 | 【双端单测 + Release 校验 + 真机确认（2026-12-26 用户确认）】 |
| M29 | `0598c7c`（Tag `v1.3.5`） | 2026-12-28 | 发布 `1.3.5 / 52` 正式版：基于高德 SDK `11.3.100` 近景 3D 车道能力深查（实锤标准 SD 底图无公开 3D 车道级绘制），落地阶段 A 导航视角与丝滑度全面升级——正式默认倾角升至 `58°` + 车标落点下移至距底约 `21%–22%`（附小屏/横屏防压底保护）、导航车标与罗盘改屏幕朝向 `.setFlat(false)` 正圆抗畸变、以 VSync 帧锁插值替换 1 Hz `320ms animateCamera` 消除顿挫与车标抖动、修复长生命周期 VSync 循环捕获过期倾角/视角高度参数问题，并新增脱敏 `[AMAP_CROSS]` 路口图探针（真机证实个人 Key 可稳定接收 `500×320` 实景图与 `3KB` 3D 路口数据） | 【字节码 + 双端单测 + Release 校验 + 模拟导航真机确认（2026-12-28 用户确认）】 |
| M30 | `fc184ee`（Tag `v1.3.6`） | 2026-12-29 | 发布 `1.3.6 / 53` 正式修复版（跨端核验 `CE-019`–`CE-024`，确认 `CE-023`/`CE-024` 本端不适用，全量修复适用 4 项）：`CE-022` 在线 MiMo TTS `4.5s` 总超时 / `≤1.5s` 非超时单次快重试 / 合成后 `>6s` 过期丢弃 / 离线系统 `TextToSpeech` 并行预热兜底与共享导航音频焦点 / `AndroidManifest.xml` `<queries>` `TTS_SERVICE` / `CruiseScreen` `tts.release()` / 脱敏 OkHttp 分阶段耗时观测；`CE-020` 搜索结果 `LazyColumn` 发布与清空自动回顶；`CE-021` `SearchRanking` Bucket 2 短子串占比门控；`CE-019` 巡航/浏览态蓝点纯显示层 `withFrameNanos` 线性补间（首页小地图限 `60fps` 节电、到点回落 `WHEN_DIRTY`、零回流数据与相机） | 【双端单测 + Release 校验确认】（真机/实车【未验证】） |
| M31 | `a1aeb7e`（Tag `v1.3.7`） | 2027-01-01 | 发布 `1.3.7 / 54` 正式修复版（独立核查并修复 `CE-025`）：新增纯显示层 `BrowseMapCameraFollower` 接入 `MapScreen` 与 `CE-019` 共用 `withFrameNanos` 帧循环，消除巡航小地图与展开大地图 `20 m+` 周期性硬回中跳动；行驶或室外 `accuracyM <= 25 m` 零死区锁中、静止低精度保留室内防抖、`420 ms` 三次缓出残余收敛、展开态单指拖图脱离/双指缩放旋转保留与回中/收起/退导航恢复、首页小地图稳锁 `60 fps` 且 `MapEdgeBlur` 跟车期抑制重复回读并在停稳/收起/切页/切后台恢复；严格保持导航态、预览态与数据层零改动 | 【双端单测 + Release 校验确认】（真机与实车【未验证】） |

---

## 2. 详细实施记录

### 2.1 M0–M1：独立仓库切出与全高德 `11.3.100` 迁移（`cc67f66` → `be61a49`，2026-12-11）
- **背景**：正式版百度超视距与红绿灯试用均已过期，且 `libapp_BaiduNaviApplib.so` 为 4 KB 页对齐；经前期调研（已归档 `archive/AMAP_SDK_RESEARCH.md`）拍板物理隔离独立仓库并采用「全高德方案 A」。
- **实际改动**：
  - 独立 `applicationId = com.zouhu.speedlimit.amap` 与应用名 `Velora AMap`，移除全部百度 SDK、RxJava 1.3.8、Glide 4.16.0，接入 `com.amap.api:navi-3dmap-location-search:11.3.100_3dmap11.3.100_loc11.3.101_sea9.8.1`；
  - 实现 `AmapSdk`（三端隐私合规 + Key 注入）与 `AmapNaviCoordinator`（`startAimlessMode(3)` ↔ `startNavi` 主线程序列化互斥 + 关闭内置 TTS）；
  - 实现 `AmapCruiseProvider` + `AmapMappers`、`AmapNavSource`、高德 `TextureMapView`（`MapScreen.kt`）、高德搜索 V2（`NavSearchScreen.kt`）及设置页精简。
- **验证状态**：
  - 【单测确认】338 / 336 passed；16 KB 对齐 9/9 OK；
  - 【真机确认（室内）】双开共存安装、底图出图、搜索与进入导航冒烟通过；
  - 【未验证】全部真实道路巡航与实车导航项。

### 2.2 M2：120 FPS 地图交互与离线自定义样式（`68dbdc1`，2026-12-12）
- **背景**：高德默认 `RENDERMODE_WHEN_DIRTY` 有 40 fps 手势 / 30 fps 滑行上限，且旧 `Offscreen + DstOut` 羽化与展开缩放动画在 120 Hz 屏幕上易掉帧。
- **实际改动**：
  - 首页小地图与大地图统一 `MAP_DEFAULT_ZOOM = 16.8f`；`CruiseScreen` 改用纯 GPU 平移 + 零 Offscreen `MapFeatherCurtains` + 离布局常驻 `CruiseLayer`/`MapChrome`；
  - `MapScreen` 引入事件驱动 `shouldUseContinuousMapRender` / `syncRenderMode`（交互/滑行/动画期间切 120 FPS `RENDERMODE_CONTINUOUSLY`，静止回退 `RENDERMODE_WHEN_DIRTY` + `runOnDrawFrame()`）；
  - 打包 GeoHUB 离线样式 `assets/map_styles/{velora_light,velora_dark}` 并实现 `AmapMapStyle`。
- **验证状态**：
  - 【真机确认（室内）】120 FPS 小地图展开/收起与大地图拖动滑行流畅验收通过；【单测确认】通过。

### 2.3 M3–M5：快捷底图切换、Debug 模拟器与自绘无头导航视觉（`078c2d8` → `a422e8a` → `6105383`，2026-12-13）
- **背景**：需要大地图一键切换 3 档底图、室内可用真高德引擎跑模拟导航，以及接近原生导航的路线/转向/车标视觉。
- **实际改动**：
  - `MapChrome` 右下角新增同心圆角 3 档底图快捷菜单（与设置页共用 `mapStyle`）；
  - `app/src/debug/.../diag/` 新增 `AmapEmulatorNavActivity`（真高德 `NaviType.EMULATOR = 2`），调整双演示页仅反映高德真实能力；`.gitignore` 白名单纳入 `diag/` 及 `testDebug/diag/`；
  - 新增 `AmapNavRouteVisuals.kt`：5 档路况纹理色带（朝前白箭头）、`setEraseTexture` + `setShownRange` 已走路线置灰、`NavigateArrow` 路口 3D 转向箭头、3D 车标 + 正北指南针环、3D 建筑开关；预览页打开时暂停底层主地图防双引擎竞争。
- **验证状态**：
  - 【单测确认】新增 `AmapNavRouteVisualsTest`、`AmapEmulatorConfigTest` 等并通过；【未验证】模拟导航与实车视觉细节持续在后续迭代打磨。

### 2.4 M6–M7：语音/车道双回调修复与统一诊断页（`e52e549` → `a2b438f`，2026-12-13）
- **背景**：实查高德 SDK 字节码发现废弃回调会清空推荐车道与双播语音；旧诊断入口拆分为两页操作冗余。
- **实际改动**：
  - `AmapNavSource` 新增 `compactVoiceCueFlow` 先按 `cue?.key` 去重再 `collectLatest`，修复 1 Hz 距离 tick 取消精简 TTS；忽略废弃三参 `showLaneInfo` 与单参 `onGetNavigationText(String)`；
  - 合并重构统一 Compose 诊断页 `AmapDiagActivity` + `AmapDiagLogger`（「日志 / 实时」切换，仅留「清空」+ 一键「分享日志」），开发者选项精简为 4 项。
- **验证状态**：
  - 【字节码 + 单测确认】语音与车道逻辑通过单测锁定；【真机确认（室内）】`AmapDiagActivity` 已真机验证并成功导出多份诊断报告；【未验证】模拟导航全程语音/车道高亮待复测（`AMAP-NAV-03`）。

### 2.5 M8–M9：夜间导航样式、初始切线方位与指数耦合总览滑行（`30b6e5e` → `51256d0`，2026-12-13）
- **背景**：夜间自定义 `mode=0` 导航出现白楼与刺眼白路；进导航静止时相机朝正北或漂移；`setPointToCenter` 在总览↔跟随切换时造成 22% 锚点硬跳与中途空白；白箭头曾误朝下绘制。
- **实际改动**：
  - `AmapMapStyle` 在 `navActive && darkMap` 下直切内置低眩光 `MAP_TYPE_NAVI_NIGHT`，日间保持 `velora_light` 零切换；
  - `isMapEdgeReady` 恒返回 `true`（冷启动不再阻塞在边缘截图）；
  - `AmapNavSource` + `AmapNavRouteVisuals` + `MapScreen`：静止（`< 3 km/h`）锁定规划路线切线方向；移除 `setPointToCenter`，改为 3D 前瞻中心偏移 + `520ms/440ms` 指数缩放耦合（`2^(-z)`）VSync 总览/回正滑行；修正白箭头朝上（`y = 0` 朝前）。
- **验证状态**：
  - 【真机确认（室内）】夜间导航 `MAP_TYPE_NAVI_NIGHT` 视觉清晰不刺眼已确认；
  - 【单测确认】367 Debug / 353 Release 通过；
  - 【未验证】静止初始朝向、前瞻偏移与总览滑行手感待复测（`AMAP-NAV-01/02`）。

### 2.6 M10：路线预览双确认遮罩、退出夜间导航冻帧两阶段遮罩与文档体系重构（`7fe4efd`，2026-12-13）
- **背景**：实机测试暴露两项体验缺陷——① 路线预览页地图分三批逐块加载（`zoom=13` 裸露 + 320ms 缩放废瓦片 + `WHEN_DIRTY` 脉冲饿死）；② 夜间退出导航时因两阶段 Phase 1 切 `MAP_TYPE_NORMAL` 等待 160ms，明显闪现高德标准底图（且一轮尝试去掉两阶段后真机证实 C++ 异步重载会彻底冲掉自定义样式）。
- **实际改动**：
  - **路线预览**（`NavSearchScreen.kt`、`AmapNavSource.kt`、`MapScreen.kt`）：引入 `resolvePreviewRevealState`（`LOADING/READY/ERROR`）与覆盖地图+方案卡的 `colors.mapBg` 中性遮罩（`graphicsLayer { alpha }` 0 重组淡出 + `.pointerInput(Unit) {}` 防穿透）；`plan()` 清空旧路线；底层以 `moveCamera(bounds)` 直跳 + `previewSettling` 短暂连续渲染 + `awaitPreviewTilesReady` 连续 2 次 `status == 1` 确认（`3.2s` 硬超时兜底 + 超时后 3 次温和脉冲）并落盘 `preview ready` 耗时日志；
  - **退出夜间导航零闪现**（`AmapMapStyle.kt`、`MapScreen.kt`）：保留 `needsTwoPhaseStyleSwitch` 保护，Phase 1 前同步抓取 `TextureView` 半分辨率冻帧覆盖（`snap()` 上屏 + `withFrameNanos` 双帧确认），配合 `styleSwitching` 连续渲染在遮罩背后跑完 `180ms` 模式稳定 + `70ms` 自定义重绘，再以 `FadeOutSpec` 淡出并记录 `AMAP_STYLE twoPhase` 日志；
  - **单测**（`MapExpandPolicyTest.kt`）：补齐 `previewSettling`、`styleSwitching`、`resolvePreviewRevealState` 与两阶段策略测试。
- **验证状态**：
  - 【单测确认】Debug **370 / 368 passed / 2 skipped / 0 failures**，Release **356 / 354 passed / 2 skipped / 0 failures**；`assembleDebug` 通过；16 KB 对齐 **9/9 OK**；
  - 【真机确认（室内，2026-12-13）】4/4 冷缓存跨省长途预览全部 `complete=true`（昆山南 `2012ms` / 徐州站 `1186ms` / 武汉 `2647ms` / 郑州 `1507ms`），一次性完整呈现无分块；4/4 浅色夜间退出导航 `twoPhase velora:6 -> velora:1:map_styles/velora_light ok=true frame=true`，稳定切回且零标准底图闪现；
  - 【未验证】全局深色模式退出导航、快捷菜单跨模式切回与同城短途预览待顺手复测（`AMAP-MAP-01/02`）。

### 2.7 M11：公开仓库整理、首版 `v1.0.0-beta` 发布与 README 精简（`e0804d6` → `c47d7be` → `519e5fd`，2026-12-13 ～ 2026-12-14）
- **背景**：完成 M10 室内验收后，准备将高德实验版推送至独立公开仓库 `https://github.com/zouhhx/Velora-AMap.git` 并发布首个可供公开下载体验的 `v1.0.0-beta` Release。
- **实际改动**：
  - `e0804d6`：移除继承自百度版的历史 `backend/`、`docs/`、`prototype/` 等门面与调研文件（共清理 105 个文件）；重写面向公开仓的根 `README.md` 与 `local.properties.example`；
  - `c47d7be`（Tag `v1.0.0-beta`）：`app/build.gradle` 升级至 `versionName "1.0.0-beta"` / `versionCode 41`；`SettingsScreen.kt`「关于」页仓库外链指向 `Velora-AMap`；以 debug-keystore 签名并临时内置体验用高德 + MiMo Key 发布 GitHub Release `v1.0.0-beta`（Latest）；
  - `519e5fd`：精简根 `README.md` 并补全「百度（Velora） vs 高德（Velora AMap）」全量能力对比表。
- **验证状态**：
  - 【代码确认】`origin/main` 与 `v1.0.0-beta` Tag 已推送同步；工作区无真实密钥入库；
  - 【未验证】`v1.0.0-beta` Release 下载包实机安装复核、及全部室内/实车待验项（见 `BUG_TRACKER.md` §3）。

### 2.8 M12：Release 化安全收口、红队核实缺陷修复与 Release 正式包上线（`c1ab9c4` → `fd18e4b`，2026-12-16）
- **背景**：对照外部红队审查报告逐项核实源码与高德 SDK `11.3.100` 字节码，配合“公开包转正为 `release` 签名包并继续内置高德 + MiMo Key、重点保护 5,000 次/月个人搜索配额”的产品决策，完成 Release 工程化与真实并发/状态/配额隐患修复。
- **实际改动**：
  - **Release 化与安全收口**：新增 `tools/release-apk.ps1`（`testReleaseUnitTest` + `assembleRelease` + `zipalign -P 16` + `apksigner` + `debuggable=false` + Manifest 边界 + 9/9 16 KB ELF 校验）；升级 `NavTrace`（Debug/Release 均支持 2 MB × 2 轮转与 512 KB × 2 崩溃轮转）并调至 `MainActivity` 中先于 `AmapSdk.initialize` 初始化；将 `AmapDiagActivity` + `DiagFileProvider` + `AmapDiagLogger`（新增 1 MB × 2 轮转、2s 定位节流、去除原始经纬度/设施坐标）迁入 `app/src/main/` 并开放 Release 7 连点隐藏入口；`app/src/debug/AndroidManifest.xml` 全量 `exported="false"`；切断 `app/build.gradle` 旧百度凭据读取/注入（保留空常量占位供休眠源码编译）并修正 `SettingsRepository.currentMapAk()` 回退 `BuildConfig.AMAP_API_KEY`。
  - **导航、巡航与搜索隐患修复**：`AmapNavSource` 接入 `PlanRequestOwner` + 目的地核验 + 15s 算路超时兜底，修复停车车速不归零（`resolveNavInfoSpeedKmh`），保留 `onArriveDestination` 停留 `ARRIVED` 态与百度端一致（清 `turn`）；`AmapNaviCoordinator` 进导航即时通知 `AmapCruiseProvider` 清空旧快照，`CruiseScreen` 导航态直传 `navInterval` 消除巡航残留遮蔽；`AmapCruiseProvider` 服务健康不再过早报 `ACTIVE`（实际 `startAimlessMode` 成功才 `ACTIVE`，失败报 `UNAVAILABLE`，导航互斥暂停报 `IDLE`）并同步 `SettingsScreen` 文案；`AmapMappers.selectNearestNavCamera` 与 `NavAlertResolver` 双重隔离区间端点；`NavSearchScreen` 弱网超时/SDK 报错严禁回退 `PoiSearchV2` 且保留迟到有效结果，配额耗尽引导填自有 Key；`SearchRanking` 同步百度端 `Q-30` 门词修复；`CruiseViewModel` 主页区间胶囊对齐 `≤500m` 才显示“区间测速结束”。
  - **文档与字节码核实**：经 `javap` 证实高德 `11.3.100` `NaviInfo` 无常态道路限速字段、`AMapNaviCameraInfo` 无速度覆盖率字段，统一修正 `PRODUCT_REQUIREMENTS.md` / `DECISIONS_AND_BOUNDARIES.md` / `BUG_TRACKER.md` / `OPEN_QUESTIONS.md`。
  - **发布与外链同步**：通过 `.\tools\release-apk.ps1` 构建并校验 `Velora-AMap-v1.0.0-beta-public.apk`（`debuggable=false`，SHA-256 `9742D5BE890CD5F9E3FF8B58BE8A8330805FE5340E78E0AC87C79DDB1CE99577`），上传替换 GitHub Release `v1.0.0-beta` 并删除原旧 Debug 附件；`fd18e4b` 将根 `README.md` 中百度版仓库外链更新为 `https://github.com/zouhhx/Velora-Baidu`。
- **验证状态**：
  - 【单测确认】`testDebugUnitTest` **381 / 379 passed / 2 skipped / 0 failures**；`testReleaseUnitTest` **371 / 369 passed / 2 skipped / 0 failures**；
  - 【构建与校验确认】`assembleDebug`、`tools/release-apk.ps1`（`debuggable=false`、零调试 Activity、含 `AmapDiagActivity`/`DiagFileProvider`）与 `check_16kb_alignment.py`（Debug & Release 均 9/9 OK）全部通过；
  - 【未验证】Release 签名包真机安装交互、弱网搜索实测及全部真实道路/实车项。

### 2.9 M13：路线预览页交互失效修复、高速过路费展示与 3+ 路线横滑适配（`b051ad1`，2026-12-17）
- **背景**：真机复测 `v1.0.0-beta` 正式 Release 包（SM-S9210 / Android 16）时发现路线预览页地图无法拖动/缩放且底部备选路线卡片点击无响应（仅「开始导航」正常）；同时长途高速方案缺少过路费展示，且需评估 3 条路线下的窄屏布局。
- **实际改动**：
  - **修复遮罩永不卸载**（`NavSearchScreen.kt`）：定位根因为无 key `remember { derivedStateOf { previewRevealState != READY || ... } }` 永久捕获普通局部变量初始值 `LOADING`，导致透明遮罩 `Box`（含 `.pointerInput(Unit) {}`）淡出至 `alpha = 0f` 后仍常驻拦截触摸；改为 `rememberUpdatedState(previewRevealState)` + 纯函数 `shouldShowPreviewCover`，淡出归零后彻底卸载遮罩；
  - **按需极简过路费 & 避堵多路线策略**（`AmapNavSource.kt`、`NavSearchScreen.kt`）：经 `javap` 确认 `AMapNaviPath.getTollCost()` 后在 `RouteTab` 新增 `tollCostYuan`，`RouteTabCard` 保持 3 行结构并在首行右侧仅于 `tollCostYuan > 0` 时展示 `¥XX`（免费留白）；算路策略切换为高德官推 `PathPlanningStrategy.DRIVING_MULTIPLE_ROUTES_AVOID_CONGESTION`；
  - **3+ 路线单屏 2 卡横滑**（`NavSearchScreen.kt`）：实算 360dp 屏宽 3 卡均分单卡净宽仅 `84dp` 会截断 `2 小时 37 分钟` / `238.7 公里 · 11灯`，因此 `≤ 2` 条保持等宽满铺，`≥ 3` 条走 `BoxWithConstraints` + `horizontalScroll` 单屏 2 张全卡（`resolveScrollableRouteCardWidthDp` 约 `148dp`，右侧留约 `16dp` 探头暗示）；
  - **单测**（`NavSearchQuotaPolicyTest.kt`、`AmapNavSourcePolicyTest.kt`）：补齐遮罩卸载、过路费格式化、360dp 横滑卡宽与多路线策略单测；
  - **发布同步**：通过 `.\tools\release-apk.ps1` 构建并校验 `Velora-AMap-v1.0.0-beta-public.apk`（`debuggable=false`，SHA-256 `AB91C4A09AB52B012A9103FDD8057EE3BA530B3202366B7009EE78806034A52E`），上传覆盖 GitHub Release `v1.0.0-beta` 并更新 Release 说明。
- **验证状态**：
  - 【单测确认】`testDebugUnitTest` **385 / 383 passed / 2 skipped / 0 failures**；`testReleaseUnitTest` **375 / 373 passed / 2 skipped / 0 failures**；
  - 【构建与校验确认】`assembleDebug`、`tools/release-apk.ps1`（`debuggable=false`、零调试 Activity、含 `AmapDiagActivity`/`DiagFileProvider`）与 `check_16kb_alignment.py`（Debug & Release 均 9/9 OK）全部通过；
  - 【真机确认（室内，2026-12-17）】正式 Release 包（`v1.0.0-beta` / `b051ad1`）装机实测通过：预览地图手势、切换备选路线、高速过路费与多路线横滑效果良好。

### 2.10 M14：复合车道 `frontLane` 单分支高亮、三向箭头优化与 MiMo TTS 多音字加固（`eba344e`，2026-12-17）
- **背景**：实机导航反馈三项优化机会——① 高德 `AMapLaneInfo` 原生下发 `frontLane` 推荐分支（如 `bg=6 左+右, fg=3 右` 或 `bg=4 直+右, fg=0 直`），但旧 `NavLane` 仅保留整格布尔值，复合车道整格全白不够直观；② 同步 `Velora-Baidu` 的 `FORK_BOTH`（左+直+右）宽画布与防翼片碰撞重绘；③ 小米 `mimo-v2.5-tts` 精简播报 `"前方300米左转..."` 存在 `米(3声)+左(3声)+转(3声)` 无停顿粘连，偶发将「转」读作第四声 `zhuàn`。
- **实际改动**：
  - **复合车道单分支高亮与日志**（`NavUiState.kt`、`AmapMappers.kt`、`LaneGuide.kt`、`AmapNavSource.kt`）：`NavLane` 扩展向后兼容字段 `recommendedDirections: List<LaneDirection> = emptyList()`；`AmapMappers.mapAmapLanes` 取 `laneActionToDirections(fg)` 与 `bg` 的交集填充；`LaneGuide.kt` 新增 `resolveHighlightedLaneBranches` 与 5 类复合路径按分支叠绘（底层半透明淡色画全图、顶层纯白叠画推荐分支与共用主干，全部匹配或无匹配时安全回退整格统一高亮）；`AmapNavSource.hideLaneInfo()` 补记 `NavTrace.log("AMAP_LANE", "hide")`；
  - **三向车道箭头几何同步**（`LaneGuide.kt`）：同步百度端 `drawForkBothPath` 重绘（`armY = 0.57f`）、仅 `FORK_BOTH` 放宽 `1.28:1` 画布与单格最小宽 `maxOf(baseMinWidth, iconWidth + 14.dp)`、描边宽锚定高度 `h * LANE_STROKE_RATIO`（`0.105f`）；
  - **MiMo TTS 多音字加固**（`NavVoiceText.kt`、`TtsPlayer.kt`）：精简文案在 `米` 后插入逗号停顿（`"前方${spokenM}米，..."`）；`TtsPlayer` 新增纯函数 `MimoTtsPrompt`（幂等补齐 `米` 与转向词间逗号，并在 `role="user"` 指令中遇 `左转/右转/转弯/转向/转入` 时追加第三声 `zhuǎn` 发音提示），并补齐 TTS 失败 `NavTrace.log`；
  - **单测与发布**：补齐 `AmapMappersTest`、`LaneGlyphTest`、`TtsCacheCleanerTest`、`NavVoiceTextTest`、`AmapNavSourcePolicyTest`；通过 `.\tools\release-apk.ps1` 构建并校验 `Velora-AMap-v1.0.0-beta-public.apk`（`debuggable=false`，SHA-256 `B10C3BAACCE945229B697CDF897882E4C506BFA1273519BB2A6AFB3057079A85`），上传覆盖 GitHub Release `v1.0.0-beta`。
- **验证状态**：
  - 【单测确认】`testDebugUnitTest` **392 / 390 passed / 2 skipped / 0 failures**；`testReleaseUnitTest` **382 / 380 passed / 2 skipped / 0 failures**；
  - 【构建与校验确认】`assembleDebug`、`tools/release-apk.ps1`（`debuggable=false`、零调试 Activity、含 `AmapDiagActivity`/`DiagFileProvider`）与 `check_16kb_alignment.py`（Debug & Release 均 9/9 OK）全部通过；
  - 【真机确认（2026-12-20 用户确认）】复合车道 `frontLane` 单分支高亮（`CE-002`）真机实测通过、效果良好；三向箭头真机观感与 MiMo TTS「左转」实路听感待复测（`AMAP-NAV-03`）。

### 2.11 M15：正式版定调 `1.0.0` 与独立 Release 发布（`6a4e487` / Tag `v1.0.0`，2026-12-17）
- **背景**：高德版功能与 Release 工程化已稳定，正式定调为 `1.0.0` 正式版（不再使用 Beta / 实验版称谓）；同时按 `D-13` 不可变版本发布制发布独立 Tag 与独立 GitHub Release，保留历史 `v1.0.0-beta` 不动。
- **实际改动**：
  - **版本与策略**：`app/build.gradle` 升级至 `versionName "1.0.0"` / `versionCode 42`；新增 `D-14`（正式版定调 + 语义化版本 SemVer）；同步更新 `HANDOFF.md`、`DECISIONS_AND_BOUNDARIES.md`、`README.md`、`BUG_TRACKER.md`、`OPEN_QUESTIONS.md`、`PRODUCT_REQUIREMENTS.md`、`ARCHITECTURE.md`、`IMPLEMENTATION_STATUS.md`、`DESIGN_SYSTEM.md` 与根 `README.md` 的版本基线与称谓；`AQ-04` 明确为可选、非必须（版本迭代沿用既有 keystore 与同一 SHA-1，无需补录）；
  - **发布同步**：通过 `.\tools\release-apk.ps1` 构建并校验 `Velora-AMap-v1.0.0-public.apk`（`debuggable=false`，SHA-256 `882442F80D336AA4B8C1E1F0E51F69F897180E27AEB60B590F2CC39A81D7A581`），发版提交 `6a4e487` 打独立 Tag `v1.0.0` 并推送 `origin/main` + Tag，新建独立 GitHub Release `v1.0.0`（Latest）并上传附件（远端 digest 与 SHA-256 一致）；历史 `v1.0.0-beta` Release/附件与 Tag `c47d7be` 保留不动。
- **验证状态**：
  - 【单测确认】`testDebugUnitTest` **392 / 390 passed / 2 skipped / 0 failures**；`testReleaseUnitTest` **382 / 380 passed / 2 skipped / 0 failures**；
  - 【构建与校验确认】`assembleDebug`、`tools/release-apk.ps1`（`debuggable=false`、零调试 Activity、含 `AmapDiagActivity`/`DiagFileProvider`）与 `check_16kb_alignment.py`（Debug & Release 均 9/9 OK）全部通过；
  - 【未验证】`v1.0.0` Release 包真机安装复核与全部室内/实路待验项（见 `BUG_TRACKER.md` §3）。

### 2.12 M16：搜索排序优化与分类附近召回（`251b83c`，2026-12-18）
- **背景**：真机实测反馈高德版搜「地铁站」靠前结果多为 9–24 km 外的车站，搜「羊山公园地铁站」时公交站、停运线路、编号出入口与公园排在主站之前（截图对比百度端）。
- **实际改动**：
  - **排序规则**（`SearchRanking.kt`）：新增 `compact()` 标点无关匹配（去空格、括号、中点、连字符等），`specificBucket`/`tightnessGroup`/`categoryTier` 改用 compact 比较；`isAuxiliarySubPlace` 识别编号/字母出入口后缀（`1号口`、`2口`、`A口`、`1号出入口`）与公交站名称/标签，并在查询明确包含对应意图词时豁免；新增 `isTransitModeMismatch`（查询含「地铁」而候选为公交站，或反向）并加入 `specificBucket` 第 5 档与分类排序；`CATEGORY_EXACT_TERMS` 补充「地铁」；
  - **分类附近召回**（`NavSearchScreen.kt`）：`runSuggest` 在有定位且查询为分类词时直接调用 `runPoiV2(nearby = true)`（5 km `SearchBound`），替换 Inputtips 而不叠加，单次防抖仍只发 1 次请求；`runPoiV2` 在 `nearby=true` 时调用 `setDistanceSort(true)`；
  - **单测**（`SearchRankingTest.kt`）：新增 4 个单测覆盖地铁站主站优先、出入口/公交站意图豁免、标点差异匹配、地铁分类按距离并降权公交站，并补充「地铁」「地铁站」分类词断言。
- **验证状态**：
  - 【单测确认】`testDebugUnitTest` **396 / 394 passed / 2 skipped / 0 failures**；`testReleaseUnitTest` **386 / 384 passed / 2 skipped / 0 failures**；
  - 【构建与校验确认】`assembleDebug` 通过；`check_16kb_alignment.py` Debug 9/9 OK（exit 0）；
  - 【真机联网确认（2026-12-18 用户反馈）】输入「地铁站」「羊山公园地铁站」的实际高德返回排序（`AMAP-SEARCH-01`）。

### 2.13 M17：`1.0.1` 搜索修复正式版发布（`fa38b27` / Tag `v1.0.1`，2026-12-18）
- **背景**：将 M16 搜索排序与分类附近召回修复按 `D-13`/`D-14` 作为 `1.0.1` PATCH 版本发布。
- **实际改动**：
  - **版本**：`app/build.gradle` 升级至 `versionName "1.0.1"` / `versionCode 43`；各 `project-docs/` 热文档基线同步为 `1.0.1 / 43`；
  - **发布同步**：通过 `.\tools\release-apk.ps1` 构建并校验 `Velora-AMap-v1.0.1-public.apk`（`debuggable=false`，SHA-256 `64ABF9AC507773001AB78D5B1EBFE7B909B630CC059D061F20EEF41BCBF5F965`），发版提交 `fa38b27` 打独立 Tag `v1.0.1` 并推送 `origin/main` + Tag，新建独立 GitHub Release `v1.0.1`（Latest）并上传附件（远端 digest 与 SHA-256 一致）；历史 `v1.0.0` Release 与 Tag 保留不动；`v1.0.0-beta` Release 已由用户删除（Tag `c47d7be` 保留）。
- **验证状态**：
  - 【单测确认】`testDebugUnitTest` **396 / 394 passed / 2 skipped / 0 failures**；`testReleaseUnitTest` **386 / 384 passed / 2 skipped / 0 failures**；
  - 【构建与校验确认】`assembleDebug` 通过；`check_16kb_alignment.py` Debug 9/9 OK（exit 0）；`release-apk.ps1`（`debuggable=false`、16 KB zipalign & ELF 9/9 OK、Manifest 边界通过）；
  - 【真机联网确认（2026-12-18 用户反馈）】搜索排序效果（`AMAP-SEARCH-01`）；真机安装复核未见单独反馈。

### 2.14 M18：修正到达目的地播报语料（`676799b`，2026-12-18）
- **背景**：实机接近终点时播报出现「到达进入目的地」；`NavVoiceText.navVoiceCue` 把 `NavManeuver.ARRIVE` 与普通转向共用「`maneuverText` + 进入 + roadName」模板，而终点路段 `roadName` 为「目的地」。
- **实际改动**：
  - `NavVoiceText.kt`：`NavManeuver.ARRIVE` 单独输出固定文案「前方${spokenM}米，到达目的地」，去重键的 road 固定为「目的地」（不再读取终点 roadName）；
  - `NavVoiceTextTest.kt`：新增 `arrival maneuver says destination without enter` 用例（覆盖有/无 roadName 与去重键）。
- **验证状态**：
  - 【单测确认】`testDebugUnitTest` **397 / 395 passed / 2 skipped / 0 failures**；`testReleaseUnitTest` **387 / 385 passed / 2 skipped / 0 failures**；
  - 【构建与校验确认】`assembleDebug` 通过；`check_16kb_alignment.py` Debug 9/9 OK（exit 0）；
  - 【真机确认（2026-12-18 用户反馈）】到达目的地播报语料修正实测通过（`AMAP-NAV-05`）。

### 2.15 M19：到达后自动返回主大底图（`a66329d`，2026-12-18）
- **背景**：用户确认到达目的地后应自动回到主大底图，避免停留在无引导价值的导航界面；同时需留出时间让「已到达目的地」横幅与 TTS 播报完成。
- **实际改动**：
  - `CruiseScreen.kt`：新增 `NAV_ARRIVAL_AUTO_EXIT_DELAY_MS = 4_000L`；在 `LaunchedEffect(navActive, realNav.arrived)` 中于到达态延迟 4 秒后，若 `navSource.active` 与 `state.arrived` 仍为真则记录 `NAV arrival auto exit` 并调用 `navSource.stop()`（与手动退出同一路径，恢复巡航/大底图）；期间用户手动退出或重新进入导航会因 key 变化取消该协程，不会重复 stop。
- **验证状态**：
  - 【单测回归确认】`testDebugUnitTest` **397 / 395 passed / 2 skipped / 0 failures**；`testReleaseUnitTest` **387 / 385 passed / 2 skipped / 0 failures**；
  - 【构建与校验确认】`assembleDebug` 通过；`check_16kb_alignment.py` Debug 9/9 OK（exit 0）；
  - 【未验证】真机/模拟导航到达后 4 秒自动回主大底图与 TTS 完成度（`AMAP-NAV-06`）。

### 2.16 M20：到达自动退出触发迁出 Compose 生命周期（`697eda8`，2026-12-18）
- **背景**：复核发现 M19 把到达自动退出放在 `CruiseScreen.kt` 的 `LaunchedEffect(navActive, realNav.arrived)` 中，绑定了 Compose 生命周期，与语音路径特意脱离 Compose（VA-F03）的原则不一致；锁屏/切后台到达场景下依赖 Compose 存活存在不稳定风险。
- **实际改动**：
  - `AmapNavSource.kt`：新增 `arrivalAutoExitRunnable`、`scheduleArrivalAutoExit()` / `cancelArrivalAutoExit()`、`ARRIVAL_AUTO_EXIT_DELAY_MS = 4_000L`、`shouldAutoExitAfterArrival(guideActive, active, arrived)`；在 `onArriveDestination()` 与 debug `onEndEmulatorNavi()` 设置到达态后通过 `mainHandler.postDelayed` 调度；4 秒后满足条件记录 `AMAP_NAV arrival auto exit after 4000ms` 并调用 `stop()`；`stop()` 与 `startGuide()` 取消挂起任务。
  - `CruiseScreen.kt`：移除 `LaunchedEffect` 自动退出逻辑与常量。
  - `AmapNavSourcePolicyTest.kt`：新增 `arrival auto exit requires active guided arrived session` 单测（覆盖延迟常量与触发守卫）。
- **验证状态**：
  - 【单测确认】`testDebugUnitTest` **398 / 396 passed / 2 skipped / 0 failures**；`testReleaseUnitTest` **388 / 386 passed / 2 skipped / 0 failures**；
  - 【构建与校验确认】`assembleDebug` 通过；`check_16kb_alignment.py` Debug 9/9 OK（exit 0）；
  - 【未验证】真机锁屏/切后台到达目的地后 4 秒自动退出与状态一致性（`AMAP-NAV-06`）。

### 2.17 M21：`1.1.0` 到达体验改进正式版发布（`f58c1a5` / Tag `v1.1.0`，2026-12-18）
- **背景**：将 M18 到达播报修正与 M19/M20 到达后自动返回主大底图（含触发点迁出 Compose 生命周期）按 `D-13`/`D-14` 作为 `1.1.0` MINOR 版本发布。
- **实际改动**：
  - **版本**：`app/build.gradle` 升级至 `versionName "1.1.0"` / `versionCode 44`；各 `project-docs/` 热文档基线同步为 `1.1.0 / 44`；
  - **发布同步**：通过 `.\tools\release-apk.ps1` 构建并校验 `Velora-AMap-v1.1.0-public.apk`（`debuggable=false`，SHA-256 `E13AC60A7850A72C8BA7938D88493D8E449AD8F39A7061A40B1D9BB265695D30`），发版提交 `f58c1a5` 打独立 Tag `v1.1.0` 并推送 `origin/main` + Tag，新建独立 GitHub Release `v1.1.0`（Latest）并上传附件；历史 `v1.0.0` / `v1.0.1` Release 与 Tag 保留不动。
- **验证状态**：
  - 【单测确认】`testDebugUnitTest` **398 / 396 passed / 2 skipped / 0 failures**；`testReleaseUnitTest` **388 / 386 passed / 2 skipped / 0 failures**；
  - 【构建与校验确认】`assembleDebug` 通过；`check_16kb_alignment.py` Debug 9/9 OK（exit 0）；`release-apk.ps1`（`debuggable=false`、16 KB zipalign & ELF 9/9 OK、Manifest 边界通过）；
  - 【真机确认（2026-12-18 用户反馈）】到达播报语料修正 `AMAP-NAV-05` 已验证通过；`v1.1.0` 真机安装复核与 `AMAP-NAV-06` 到达自动退出未单独反馈。

### 2.18 M22：`1.1.1` 独立代码复核修复（搜索半径/排序 + 到达 TTS 协同退出）与文档收口（`a236f45` / Tag `v1.1.1`，2026-12-20）
- **背景**：对交接期 `7580edd..0ac08a4` 做主开发独立复核，查出 6 处真实代码隐患（分类词 5 km 硬半径导致高速服务区/郊区搜空、`specificBucket` 错配降权死代码、地铁分类未降权出入口、带尾括号出入口漏匹配、到达 4 秒硬计时易在弱网掐断 MiMo TTS、`arrivalAutoExitRunnable` 缺少主线程收口）以及 `TAKEOVER_LOG.md` 本机路径与多处文档验收口径不一致。
- **实际改动**：
  - **搜索召回与排序**（`NavSearchScreen.kt`、`SearchRanking.kt`）：`NEARBY_CATEGORY_RADIUS_M` 放宽至 `50_000` m（配合 `setDistanceSort(true)`，仍是单次请求、0 额外配额）；`specificBucket` 将 `isTransitModeMismatch` 移至 `auxiliary` 判定之前修复死代码；分类搜索剥离「附近/最近」前缀做相关性匹配，地铁分类降权编号出入口/停车场且不误伤地库充电站；`NUMBERED_EXIT_SUFFIX` 同步检查去尾括号后的 `compactStripped`；
  - **到达自动退出与 TTS 协同**（`AmapNavSource.kt`）：`onArriveDestination()` / `onEndEmulatorNavi()` 统一收口至主线程并引入 `arrivalAutoExitToken` 防并发竞态；精简播报到达 `arrive` 走 `speakAndWait` 播完后再留 `1.5s` 缓冲（最短 `4s` 横幅停留，上限 `10s` 硬兜底防离线/弱网卡死）；高德原生播报态在到期时若仍在播放则顺延至播完或上限；
  - **单测、版本与发布同步**：`SearchRankingTest`、`NavSearchQuotaPolicyTest`、`AmapNavSourcePolicyTest` 新增 5 组用例；`app/build.gradle` 升至 `1.1.1 / 45`；脱敏 `TAKEOVER_LOG.md` 第 77 行本机绝对路径，统一各 `project-docs/` 验收口径（含 `CE-002` 复合车道单分支高亮真机确认通过）；通过 `.\tools\release-apk.ps1` 构建并校验 `Velora-AMap-v1.1.1-public.apk`（`debuggable=false`，SHA-256 `AB5AB0ABD41781753F30242D73CEF4EC7F8F86878F2D7C5587271AFF6157F497`），对 `a236f45` 打独立 Tag `v1.1.1` 并推送 `origin/main` + Tag，新建独立 GitHub Release `v1.1.1`（Latest，远端 digest 一致），保留历史 `v1.0.0` / `v1.0.1` / `v1.1.0` 不动。
- **验证状态**：
  - 【单测确认】`testDebugUnitTest` **403 / 401 passed / 2 skipped / 0 failures**；`testReleaseUnitTest` **393 / 391 passed / 2 skipped / 0 failures**；
  - 【构建与校验确认】`assembleDebug`、`check_16kb_alignment.py`（Debug & Release 均 9/9 OK）与 `tools/release-apk.ps1` 全部通过；
  - 【未验证】高速/郊区 50 km 分类召回与到达 TTS 播完协同自动退出真机复测（`AMAP-NAV-06`）。

### 2.19 M23：`1.2.0` 产品更名 Vela AMap 与「D · 仪表弧 2.0」新图标发布（`819e136` / Tag `v1.2.0`，2026-12-21）
- **背景**：将全高德正式版产品更名为 **Vela AMap**（GitHub 仓库同步更名为 `zouhhx/Vela-AMap`），并启用全新「D · 仪表弧 2.0」青蓝配色图标以与百度端电光蓝形成明确视觉区分；同时严格保持包名 `com.zouhu.speedlimit.amap`、签名 SHA-1 与内部配置/样式标识符兼容，保障覆盖升级无缝衔接。
- **实际改动**：
  - **新图标与配色**（`ic_launcher_foreground.xml`、`ic_launcher_background.xml`、`ic_launcher_monochrome.xml`、`ic_stat_velora.xml`、`values/colors.xml`、`values-night/colors.xml`）：108×108 仪表弧前景采用 `aapt:attr` 原生线性渐变（`#0A95B8 → #22C1D6`，淡轨 `#E5F2F5` + 激活弧 + 圆心点），浅/深色下固定纯白底 `#FFFFFF`；同步更新 Android 13+ 单色主题图标与 24×24 纯白状态栏小图标（保留文件名 `ic_stat_velora.xml`）；
  - **展示层、脚本与热文档**（`strings.xml`、`CruiseService.kt`、`SettingsScreen.kt`、`tools/release-apk.ps1`、`build.ps1`、`README.md`、`project-docs/*`）：`app_name` 改为 `Vela AMap`、巡航通知标题改为 `Vela AMap · 巡航中`、设置页关于名称/剪贴板标签与 GitHub 外链同步为 `Vela AMap` / `github.com/zouhhx/Vela-AMap`，构建/发版脚本产物名同步为 `Vela-AMap-v<versionName>-public.apk` 与 `Vela-AMap-preview-debug.apk`；`app/build.gradle` 升至 `1.2.0 / 46`；
  - **发布同步**：通过 `.\tools\release-apk.ps1` 构建并校验 `Vela-AMap-v1.2.0-public.apk`（`debuggable=false`，SHA-256 `5C7437E3C50EA8BD3836CBFF667CA2D61DADBF55EDA2EABD044F97174448F7C2`），本地 `origin` 切至 `https://github.com/zouhhx/Vela-AMap.git`，对 `819e136` 打独立 Tag `v1.2.0` 并推送 `origin/main` + Tag，新建独立 GitHub Release `v1.2.0`（Latest，远端 digest 一致），历史 `v1.0.0` / `v1.0.1` / `v1.1.0` / `v1.1.1` 永久保留。
- **验证状态**：
  - 【单测确认】`testDebugUnitTest` **403 / 401 passed / 2 skipped / 0 failures**；`testReleaseUnitTest` **393 / 391 passed / 2 skipped / 0 failures**；
  - 【构建与校验确认】`assembleDebug`、`check_16kb_alignment.py`（Debug & Release 均 9/9 OK）与 `tools/release-apk.ps1` 全部通过；
  - 【未验证】`v1.2.0` 真机覆盖安装后桌面图标、单色主题图标与通知栏小图标视觉复核。

### 2.20 M24：`1.3.0` 导航道路限速接入与电子眼脱敏诊断增强发布（`2115faf` / Tag `v1.3.0`，2026-12-22）
- **背景**：实路 3–5 km 导航反馈全程未见限速提示而顶部车道正常；对照诊断报告与高德 SDK `11.3.100` 字节码查明两大事实：① `AmapNavSource` 仅实现了父接口 `AMapNaviListener`，未实现子接口 `AMapNaviDriveListener`，被 SDK `core.s` 的 `instanceof AMapNaviDriveListener` 直接跳过，导致 `onUpdateNaviSpeedLimitSection(int)` 道路限速永远收不到；② `updateCameraInfo` / `updateIntervalCameraInfo` 与算路 `allCameras` 无诊断日志落盘，形成实路电子眼排查黑盒。
- **实际改动**：
  - **接入路段限速回调**（`AmapNavSource.kt`）：`naviListener` 升级实现 `AMapNaviDriveListener`，消费 `onUpdateNaviSpeedLimitSection(speed)`：`> 0` 仅写 `NavUiState.speedLimit` 驱动左下角静态限速牌，`<= 0` 置 `null`（未知即隐藏），在 `startGuide()` / `onArriveDestination()` / `onEndEmulatorNavi()` / `stop()` 清零；严守四条产品铁律（绝不填充电子眼/区间限速、绝不触发标红/红闪/提示音）；
  - **补齐脱敏诊断日志**（`AmapNavSource.kt`）：无坐标落盘 `[AMAP_ROUTE]` 首路线 `allCameras` 计数、`[AMAP_SPD_LIMIT]` 路段限速变化、`[AMAP_CAM]` 原始 `type:dist:spd` 与筛选结果（50m 节流）、`[AMAP_ICAM]` 区间状态与距离（50m 节流）；保留 `AmapMappers.selectNearestNavCamera` 现有过滤条件不动，待实车日志样本后再评估；
  - **隐私与开关加固**（`AmapSdk.kt`、`AmapNavSource.kt`）：与地图/搜索/定位同步补齐 `NaviSetting.updatePrivacyShow/Agree`；在 `obtain` / `attachListener` 及 `startNavi` 前后均确保 `setCameraInfoUpdateEnabled(true)` 与 `naviSetting?.setMonitorCameraEnabled(true)`；
  - **单测、文档与发布同步**：`AmapNavSourcePolicyTest` 新增 4 组用例；修正 `AMAP-BND-03` / `D-10` / `README.md` / `PRODUCT_REQUIREMENTS.md` / `ARCHITECTURE.md` / `OPEN_QUESTIONS.md` 旧口径；`app/build.gradle` 升至 `1.3.0 / 47`；通过 `.\tools\release-apk.ps1` 构建并校验 `Vela-AMap-v1.3.0-public.apk`（`debuggable=false`，SHA-256 `E74108ACB4C7A3FCF674B45DEDE9F2D9BF7FC4A9FB75FE5203E41B67D14AD6D7`），对 `2115faf` 打独立 Tag `v1.3.0` 并推送 `origin/main` + Tag，新建独立 GitHub Release `v1.3.0`（Latest，远端 digest 一致），历史 `v1.0.0` / `v1.0.1` / `v1.1.0` / `v1.1.1` / `v1.2.0` 永久保留。
- **验证状态**：
  - 【字节码 + 单测确认】`testDebugUnitTest` **407 / 405 passed / 2 skipped / 0 failures**；`testReleaseUnitTest` **397 / 395 passed / 2 skipped / 0 failures**；
  - 【构建与校验确认】`assembleDebug`、`check_16kb_alignment.py`（Debug & Release 均 9/9 OK）与 `tools/release-apk.ps1` 全部通过；
  - 【未验证】真实道路下 `onUpdateNaviSpeedLimitSection` 回调表现与 `[AMAP_ROUTE]/[AMAP_SPD_LIMIT]/[AMAP_CAM]/[AMAP_ICAM]` 实车日志样本（`AMAP-NAV-04`）。

### 2.21 M25：`1.3.1` 修复版发布（`BroadcastMode` 防抑制加固、脱敏诊断探针、`CE-011` / `CE-013` 修复与文档校准，2026-12-23）
- **背景**：全量复核高德 SDK `11.3.100` 字节码与 `v1.3.0` 实路诊断日志发现：① 默认精简播报下 `AmapNavSource` 将底层设为 `BroadcastMode.MUTE` 且退回巡航未重置，存在抑制限速路段/电子眼事件的嫌疑（实则 `setUseInnerVoice(false, true)` 已摘除内置播报器）；② 公开免费的 `getStructuredInfoInRoute/Navi()` 与巡航态 `AMapNaviDriveListener` 回调缺少脱敏探针；③ 核查跨端台账确认 `CE-011` 命中（`CruiseLayer` 离布局常驻后台无限动画/250ms ticker 空转 + 根部订阅 1 Hz 全量 `NavUiState`），`CE-012` 不适用（单 `TextureMapView` 共用唯一 `markerHolder` 原地换图标）。
- **实际改动**：
  - **`BroadcastMode` 与三处脱敏探针**（`AmapSdk.kt`、`AmapNavSource.kt`、`AmapCruiseProvider.kt`）：新增 `resolveSdkBroadcastMode`（精简/静音均保持 `BroadcastMode.DETAIL`，仅原生简洁/警示走 `CONCISE`）并在 `startAimlessLocked()` 显式恢复 `DETAIL` + `setCameraInfoUpdateEnabled(true)`；新增零坐标脱敏 `[AMAP_STRUCT]`（`summarizeStructuredInfoJson`）、巡航态只读 `[AMAP_CRUISE_PROBE]`、及 `AmapCruiseProvider` 原始 `[AMAP_CRUISE]` `type:dist:spd` 节流日志；
  - **修复 `CE-011`**（`CruiseScreen.kt`、`SpeedGauge.kt`、`IntervalAvgCircle.kt`、`TrafficLightCapsule.kt`、`MapScreen.kt`）：将 `visible`/`active` 透传至 `SpeedGauge`/`IntervalAvgCircle`/`TrafficLightCapsule` 停转隐藏态无限动画与 250ms ticker（不清空行防收回首帧闪烁）；根部 `CruiseScreen` 改为低频投影 `CruiseShellNavState(route, fullView)`，全量 `navSource.state` 下沉至 `NavHud` 所在 `AnimatedVisibility(visible = navActive)` 内按需订阅；
  - **修复 `CE-013`**（`CruiseScreen.kt`、`LaneGuide.kt`、`CruiseLayoutMetricsTest.kt`）：重构 `resolveCruiseLowerMetrics` 去除 `< 225.dp` 一刀切（仅 `< 170.dp`、`totalSlots >= 3`、`pairAvgAndLight` 或 `showAvg && totalSlots >= 2 && < 210.dp` 进 `COMPACT`），360×780dp 常见直屏单/双非均速组件正常进 `SPACIOUS`；巡航车道卡片三档提升至 `68×58 / 58×50 / 48×42 dp`（极限并发+均速守底 `44×40` / `40×36 dp` 防裁切），非嵌入车道箭头占比提升至 `0.64f`（保留导航嵌入 `0.62f` 与竖屏主速度计固定居中锚定）；
  - **注释、诊断头与文档校准**（`NavAlertResolver.kt`、`CruiseViewModel.kt`、`AmapDiagLogger.kt`、`README.md`、`project-docs/*`）：清理旧百度注释、诊断报告头更名 `Vela AMap Diagnostic Report`、修正 `AMAP-BND-02/03`、`NaviSetting.setMonitorCameraEnabled` 与过时背景描述；
  - **单测、版本与发布同步**：`AmapNavSourcePolicyTest`、`MapExpandPolicyTest`、`CruiseLayoutMetricsTest`、`AmapDiagLoggerTest` 新增/更新 5 组用例；`app/build.gradle` 升至 `1.3.1 / 48`；通过 `.\tools\release-apk.ps1` 构建并校验 `Vela-AMap-v1.3.1-public.apk`（`debuggable=false`，SHA-256 `0145532568125147605CF8108DC589D6965AF8DE3BA5729F3642575F66B0910E`），对 `5b3e64c` 打独立 Tag `v1.3.1` 并推送 `origin/main` + Tag，新建独立 GitHub Release `v1.3.1`（Latest，远端 digest 一致），历史 `v1.0.0` / `v1.0.1` / `v1.1.0` / `v1.1.1` / `v1.2.0` / `v1.3.0` 永久保留。
- **验证状态**：
  - 【字节码 + 单测确认】`testDebugUnitTest` **412 / 410 passed / 2 skipped / 0 failures**；`testReleaseUnitTest` **402 / 400 passed / 2 skipped / 0 failures**；
  - 【构建与校验确认】`assembleDebug`、`check_16kb_alignment.py`（Debug & Release 均 9/9 OK）与 `tools/release-apk.ps1` 全部通过；
  - 【未验证】真机/实车下 `BroadcastMode.DETAIL` 对限速/电子眼回调表现、`[AMAP_STRUCT]`/`[AMAP_CRUISE_PROBE]`/`[AMAP_CRUISE]` 实路样本及 `CE-011`/`CE-013` 真机验证。

### 2.22 M26：`1.3.2` 修复版发布（`CE-014` 精简播报实距/防打断/地名读音 + `CE-015` 导航态唤醒锁与音频焦点加固，`7d18024` / Tag `v1.3.2`，2026-12-24）
- **背景**：对照跨端台账新增 `CE-014` 与 `CE-015` 完成高德端源码与 SDK `11.3.100` 字节码独立排查，确认两项根因均命中：① `NavVoiceText` 在 `0–500 m` 直接报节点上限且 `100→50 m` 过窄、`AmapNavSource.attachVoice` 走 `collectLatest + stop() + speak()` 无条件硬打断易掐断路名、`MimoTtsPrompt` 缺生僻地名引导且 `BaiduTtsTextSanitizer` 剥离 `(pinyin)` 后丢弃；② 导航激活期未持续持有 `PARTIAL_WAKE_LOCK`（与 12-21 实路日志锁屏到达后 `358s` 才触发自动退出线索吻合；字节码确认高德 SDK 无公开 `onBackground`/`onForeground` 接口且内部不持锁），且 `TtsPlayer` 未设导航 `AudioAttributes` / `TRANSIENT_MAY_DUCK` 焦点、对网络瞬断 `IOException` 无重试。
- **实际改动**：
  - **修复 `CE-014`**（`NavVoiceText.kt`、`CompactTtsDispatcher.kt`、`AmapNavSource.kt`、`TtsPlayer.kt`、`VoiceConfig.kt`、`NativeTtsDispatcher.kt`、`NavSpeaker.kt`）：`resolveVoiceDistance` 改为 `1000 / 500 / 200 / 50 m` 四档宽间距并按实距取整；新增 `CompactTtsDispatcher` 走 `speakAndWait` + 单待播槽覆盖 + 同转向防连报冷却（`<6s` 或 `<80m` 抑制，收口 `50m` `<5s` 抑制）+ `6s` 过期丢弃 + 仅到达/偏航或 `≤100 m` 不同转向抢占，并确保到达（`CRITICAL`）无论成功、失败还是取消均触发 `onArrivalSpeechSettled()`；`MimoTtsPrompt` 保留「转入」第三声提示并新增精确整词生僻地名读音表（不改 `assistant` 正文汉字）；`BaiduTtsTextSanitizer` 剥离 `(pinyin)` 前提取声调提示透传至 `user` 指令；
  - **修复 `CE-015`**（`NavWakeLockGuard.kt`、`AmapNavSource.kt`、`TtsPlayer.kt`）：新增 `NavWakeLockGuard`，仅在 `startGuide()` 成功后持 15 分钟有限时长 `PARTIAL_WAKE_LOCK`（Tag `Velora:amap-nav`）并每 5 分钟节流续期；`scheduleArrivalAutoExit()` 强制续期绝不提前释放，直至真正 `stop()` / 启动失败 / `release()` 才严格释放，巡航态绝不持锁且不调用 `pauseNavi()`；`TtsPlayer` 在 `MediaPlayer.prepare()` 前设 `USAGE_ASSISTANCE_NAVIGATION_GUIDANCE` + `CONTENT_TYPE_SPEECH`，按 `focusOwner` 归属令牌在 `finally`/完成/错误/取消/`stop()` 严格释放 `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`，并对瞬断 `IOException` 做 1 次 `250ms` 协程快重试；
  - **单测、版本与发布同步**：新增 `CompactTtsDispatcherTest` 并扩展 `NavVoiceTextTest`、`TtsCacheCleanerTest`、`VoiceConfigTest`、`NativeTtsDispatcherTest`、`AmapNavSourcePolicyTest`（双端单测均 +8 项）；`app/build.gradle` 升至 `1.3.2 / 49`；通过 `.\tools\release-apk.ps1` 构建并校验 `Vela-AMap-v1.3.2-public.apk`（`debuggable=false`，SHA-256 `585B3C9A3B2AB72BB3F10B6D723A78849BCE105B91C272146C29EC271C1FBC29`），按 `D-13`/`D-14` 打独立 Tag `v1.3.2` 并新建独立 GitHub Release `v1.3.2`（Latest），历史 `v1.0.0` ～ `v1.3.1` 永久保留。
- **验证状态**：
  - 【字节码 + 单测确认】`testDebugUnitTest` **420 / 418 passed / 2 skipped / 0 failures**；`testReleaseUnitTest` **410 / 408 passed / 2 skipped / 0 failures**；
  - 【构建与校验确认】`assembleDebug`、`check_16kb_alignment.py`（Debug & Release 均 9/9 OK）与 `tools/release-apk.ps1` 全部通过；
  - 【未验证】实车听感（四档实距报数、不截断路名、生僻地名读音、蓝牙/音乐 ducking）及真机锁屏持续导航定位/播报与到达自动退出表现（三星机型配合电池“不受限制”实测确认）。

### 2.23 M27：`1.3.3` 实车能力深查修复版发布（巡航双枚举空间隔离、算路双回调去重与重算主路线对齐、脱敏偏航/平行路观测日志，Tag `v1.3.3`，2026-12-25）
- **背景**：结合 2026-12-25 实车诊断报告对高德 SDK `11.3.100` Java 字节码与 `libAMapSDK_NAVI_v11_3_100.so` ARM64 原生指令做独立闭环复核，证实：① 巡航无车道系 C++ `NaviCruiseScene::bindObserver`（`0x1ab38dc`）仅向 JNI 桥接 4 类巡航消息、未转发内部 `LBSNaviCruiseLaneInfoEvent` 所致（真硬边界）；② `AimlessModeListener` 两回调共用 `AMapNaviTrafficFacilityInfo` 但 `broadcastType` 分属两套枚举空间——`onUpdateTrafficFacility` 用 `NaviLimitType`（`4=测速`），而 `onUpdateAimlessModeElecCameraInfo`（`0x1ab3580` / `0x211505c`）直接写入首子摄像头 `SubCameraExtType`（`7=单点限速拍照`、`25=区间测速起点`、`26=区间测速终点`，该空间内 `4` 非测速，12-25 实车亦捕获 `13/14/17` 非测速子类型）；③ `SinkRouteObserver` / `Ae8Control` 每次算路/偏航重算均背靠背连发 `(int[])`/`(int)` 与 `(AMapCalcRouteResult)` 双重载，导致重算双倍解析折线与双刷图层，且激活导航期重算多路线时盲调算路前 `selectRouteId(orderedIds[0])`；④ 导航 `onUpdateNaviSpeedLimitSection` 实为云端限速路段服务 `/cloudsection`（`getStructuredInfoInRoute/Navi` 经反汇编与实车日志双重证伪无隐藏限速/车道字段），且偏航绑路/高架主辅路平行路状态此前缺少脱敏观测日志。
- **实际改动**：
  - **巡航双枚举空间隔离与区间起终点接近提示**（`AmapMappers.kt`、`AmapCruiseProvider.kt`、`CruiseViewModel.kt`）：新增 `AimlessFacilitySource`（`TRAFFIC_FACILITY` vs `ELEC_CAMERA`）与 `ELEC_SUBCAM_SPEED = 7`、`ELEC_SUBCAM_INTERVAL_START = 25`、`ELEC_SUBCAM_INTERVAL_END = 26`，消除 `ELEC_CAMERA` 下 `type=4, limit=0` 误判风险，将 `25` 映射为「进入区间测速」接近胶囊、`26` 映射为「区间测速结束」接近胶囊（不伪造中段均速，保持 `RoadData.speedLimit = null`），并确保空数组与 `18s` 超时同步清理；
  - **算路双回调去重、重算主路线对齐与脱敏偏航观测**（`AmapNavSource.kt`）：屏蔽旧版 `onCalculateRouteSuccess(IntArray?)` / `onCalculateRouteFailure(Int)`，单通道消费 `AMapCalcRouteResult` 并记录 `calcType`；新增 `resolveActiveRouteIndex` 在导航激活期重算优先对齐引擎 `naviPath` 且不盲调算路前 `selectRouteId`；补齐零坐标、零路名、状态跃迁/10s 限流的 `[AMAP_MATCH]`（`isMatchNaviPath`）、`[AMAP_PARALLEL]`（只读 `ParallelRoadListener` 主辅路/高架状态，不改 UI）、`[AMAP_NOTIFY]` 与 `yawRerouteTriggered`/`tmcRerouteTriggered`/`gpsWeak` 日志；
  - **单测、文档与发布同步**：`AmapMappersTest`、`AmapNavSourcePolicyTest`、`CruiseAlertLogicTest` 新增 3 组用例；校准 `DECISIONS_AND_BOUNDARIES.md`、`BUG_TRACKER.md`、`OPEN_QUESTIONS.md`、`PRODUCT_REQUIREMENTS.md`、`ARCHITECTURE.md`、`HANDOFF.md`、`README.md`；`app/build.gradle` 升至 `1.3.3 / 50`；通过 `.\tools\release-apk.ps1` 构建并校验 `Vela-AMap-v1.3.3-public.apk`（`debuggable=false`，SHA-256 `5CF4CED6F584F520A478CAC8C74E332D35CF324FCEF44E8DEC39F2547D472617`），按 `D-13`/`D-14` 打独立 Tag `v1.3.3` 并新建独立 GitHub Release `v1.3.3`（Latest），历史 `v1.0.0` ～ `v1.3.2` 永久保留。
- **验证状态**：
  - 【字节码 + `.so` 反汇编 + 单测确认】`testDebugUnitTest` **423 / 421 passed / 2 skipped / 0 failures**；`testReleaseUnitTest` **413 / 411 passed / 2 skipped / 0 failures**；
  - 【构建与校验确认】`assembleDebug`、`check_16kb_alignment.py`（Debug & Release 均 9/9 OK）与 `tools/release-apk.ps1` 全部通过；
  - 【未验证】`v1.3.3` 实车深度验证：自由巡航经过真实测速眼（`7`）/ 区间起终点（`25/26`）及过点清空表现、城市快速路/高速导航 `onUpdateNaviSpeedLimitSection` / 测速眼 / 区间均速表现、故意偏航与主辅路/高架平行路下重算表现及锁屏持续播报与到达自动退出。

### 2.24 M28：`1.3.4` 正式修复版发布（`CE-017` 导航顶部一体化引导卡扁平紧凑化移植与三层退场防闪塌，Tag `v1.3.4`，2026-12-26）
- **背景**：将已在百度端实机验收定稿的 `CE-017`（`2a0b40d`）顶部一体化引导卡扁平紧凑化方案原样移植至高德端，压缩纵向占位（三层全开由 `205–225dp` 降至 `161dp`）并消除车道/转向退场动画瞬塌。
- **实际改动**：
  - **导航顶部卡 UI 原样移植**（`ui/nav/NavHud.kt`）：引入 `NavTurnRowDensity`、`NavTurnRowMetrics`、`NavTopCardSpec`、`resolveNavTurnRowMetrics`、`estimateNavTopCardHeightDp` 与 `NavCompactTurnRow`；转向层改为单行横向恒定 `56dp`（`REGULAR`/`COMPACT` 两档自适应，距离与单位基线对齐不可省略，路名 `weight(1f)` 单行省略），外圆角改 `SlmShapes.lg`（`20dp`），车道托盘收紧上下内边距至 `5dp`（总高 `56dp`、保持单格 `46dp` 与高德 `frontLane` 单分支高亮/`FORK_BOTH` 比例不动），测速/区间提醒条保持内部元素不变收紧至 `48dp`（水平 `14dp`/垂直 `6dp`），三层 `AnimatedVisibility` 退场均缓存最后非空内容（`renderedTurn`/`renderedLanes`/`renderedBanner`）；高德业务数据源、左下角限速牌、TTS 与警示逻辑零改动；
  - **单测、版本与发布同步**（`NavHudFormatTest.kt`、`app/build.gradle`、`project-docs/*`、`CROSS_END_REGISTRY.md`）：完整移植百度 4 组尺寸/密度/高度组合单测，并新增 3 组高德特有提醒组合测试（云端道路限速不撑高顶卡、高德单点固定/流动/孤立区间端点+复合车道组合、高德区间接近/区间内均速组合）；`app/build.gradle` 升至 `1.3.4 / 51`；同步更新热文档与 `CROSS_END_REGISTRY.md` 中 `CE-017` AMap 列；通过 `.\tools\release-apk.ps1` 构建并校验 `Vela-AMap-v1.3.4-public.apk`（`debuggable=false`，`142,703,901` 字节 / `136.09 MiB`，SHA-256 `89FD22DFEC9974BA866A797C312BE68D81B85EB4C32AFBF2576D14DA9CD92BCD`），按 `D-13`/`D-14` 打独立 Tag `v1.3.4` 并新建独立 GitHub Release `v1.3.4`（Latest），历史 `v1.0.0` ～ `v1.3.3` 永久保留。
- **验证状态**：
  - 【单测确认】`testDebugUnitTest` **430 / 428 passed / 2 skipped / 0 failures**；`testReleaseUnitTest` **420 / 418 passed / 2 skipped / 0 failures**；
  - 【构建与校验确认】`assembleDebug`、`check_16kb_alignment.py`（Debug & Release 均 9/9 OK）与 `tools/release-apk.ps1`（`debuggable=false`、SHA-1 `bb2723230a06555df9512fd4f2fe0726cc9fd15e`、Manifest 边界通过）全部通过；
  - 【真机确认（2026-12-26 用户确认）】装包实机验证顶部紧凑引导卡排布、比例与退场动画效果满意。

### 2.25 M29：`1.3.5` 正式版发布（阶段 A：默认 `58°` 3D 视角、车标距底约 `21%–22%` 落点、正圆车标/罗盘、VSync 帧锁行进插值与路口图探针，Tag `v1.3.5`，2026-12-28）
- **背景**：对标近景 3D 车道视觉做独立 SDK `11.3.100` 字节码/`.so` 核查，确认标准公开 SD 底图无法开启高德封闭车企级 3D 车道级导航（`lane_navi` / `LNDS` / `sdplus`），转而执行阶段 A：实测更强立体感的 `58°` 倾角、下移车标释放前方视野，并实锤个人免费 Key 是否下发 `showCross`/`showModeCross` 路口放大图回调。过程中经用户真机模拟导航反馈，额外定位并修复了两处影响真实 GPS 导航的根因缺陷：① 贴地车标/罗盘（`.setFlat(true)`）在 `58°` 下纵向压缩至 `0.53×` 椭圆变形；② 1 Hz `0ms` 车标瞬移与 `320ms` 缓入缓出 `animateCamera` 相位撕裂外加 `680ms` 秒末停顿，导致每秒顿挫与车标高频抖动；随后复测又精准定位并修复了长生命周期 VSync 循环捕获过期 `navDrivingTiltDeg`/`navCameraHeight` 导致的切换 `440ms` 后弹回与进出交替 Bug。
- **实际改动**：
  - **正式默认 `58°` 倾角与距底约 `21%–22%` 车标落点**（`AmapNavRouteVisuals.kt`、`MapScreen.kt`、`AmapEmulatorConfig.kt`）：`DEFAULT_DRIVING_TILT_DEG` 与 `NAV_DRIVING_TILT_DEG` 升至 `58f`（模拟导航默认同步对齐 `58`），新增 `drivingLookaheadScaleForTilt(tiltDeg)`（保留 `45° = 1.32`、`0° = 1.0` 基准并按正割平滑扩展至 `68°`）与 `drivingLookaheadOffsetDp(viewportHeightDp)`（标准 `840–940dp` 竖屏使车标落于屏幕从上往下 `~78%–79%` / 距底 `~21%–22%`，罗盘下缘距底部 ETA 条留约 `18–29dp` 净空；紧凑屏与横屏按 `height * 0.5 - 185` 与 `48dp` 下限自动防压底）；
  - **屏幕朝向正圆车标/罗盘抗倾角畸变**（`AmapNavRouteVisuals.kt`、`MapScreen.kt`）：导航态 `markerHolder` 与 `compassMarkerHolder` 改 `.setFlat(false)`，按高德 `MovingPointOverlay` 字节码公式封装 `toAmapScreenMarkerAngle(worldBearing, cameraBearing)`，在 VSync 行进帧、过场滑行与手动旋转回调实时同步方向，在 `45°/58°/62°` 下均保持 100% 正圆且指北方位不变；
  - **VSync 帧锁行进插值与参数实时更新**（`AmapNavRouteVisuals.kt`、`MapScreen.kt`）：新增 `DrivingPoseSample`、`interpolateDrivingPose`（位置线性 + 航向最短弧）、`resolveDrivingInterpDurationMs`（实测 1 Hz 间隔加 `80ms` 缓冲平滑衔接，偏航/瞬移 `>180m` 或 `reducedMotion` 立即贴齐）；用单循环 `withFrameNanos` 同帧推进相机 `moveCamera`、车标/罗盘与已走置灰 `setShownRange`，并由 `shouldUseContinuousMapRender(..., drivingInterpolating)` 仅在行进插值期维持 120 FPS，停车/暂停即回 `WHEN_DIRTY`；为 `navDrivingTiltDeg` 与 `navCameraHeight` 补齐 `rememberUpdatedState`，并将 `glideCameraTo` 升级为 `endPoseProvider` 动态跟踪移动车标；
  - **脱敏路口图探针与 Debug 倾角对照面板**（`AmapNavSource.kt`、`AmapEmulatorNavActivity.kt`、`AmapEmulatorConfig.kt`）：接入 `showCross`/`hideCross`/`showModeCross`/`hideModeCross` 零坐标 `[AMAP_CROSS]` 脱敏探针与 `crossProbe: StateFlow<CrossProbeSnapshot>`，Debug 模拟面板新增 `45°/58°/62°` 倾角与视角高度即时切换及实时路口图计数行（为后续可选阶段 B 实景路口浮卡完成前置验证）；
  - **单测、版本与发布同步**：扩展 `AmapNavRouteVisualsTest`、`AmapNavSourcePolicyTest`、`MapExpandPolicyTest`、`AmapEmulatorConfigTest`；`app/build.gradle` 升至 `1.3.5 / 52`；通过 `.\tools\release-apk.ps1` 构建并校验 `Vela-AMap-v1.3.5-public.apk`（`debuggable=false`，`142,720,285` 字节 / `136.11 MiB`，SHA-256 `8F833C14912C323315E4D9DB7DCEE8D9EF276EF9FC9ABE75C210B96CB08D12F3`），按 `D-13`/`D-14` 打独立 Tag `v1.3.5` 并新建独立 GitHub Release `v1.3.5`（Latest），历史 `v1.0.0` ～ `v1.3.4` 永久保留。
- **验证状态**：
  - 【字节码 + 单测确认】`testDebugUnitTest` **437 / 435 passed / 2 skipped / 0 failures**；`testReleaseUnitTest` **426 / 424 passed / 2 skipped / 0 failures**；
  - 【构建与校验确认】`assembleDebug`、`check_16kb_alignment.py`（Debug & Release 均 9/9 OK）与 `tools/release-apk.ps1` 全部通过；
  - 【真机确认（模拟导航，2026-12-28 用户确认）】装包实机验证 `58°` 正圆车标/罗盘、车标距底约 `21%–22%` 视野、VSync 行进丝滑度、连续进出与 `45°↔58°` 切换稳定保持均满意，并实锤个人 Key 触发 `路口图: 3D×1(3KB) / 实景×3(500×320)`；真实道路 GPS 实车跟车体验仍待实车验证（`AMAP-NAV-04`）。

### 2.26 M30：`1.3.6` 正式修复版发布（跨端核验并落地 `CE-022` / `CE-020` / `CE-021` / `CE-019`，Tag `v1.3.6`，2026-12-29）
- **背景**：对照 `CROSS_END_REGISTRY.md` 新增 `CE-019`–`CE-024` 逐项结合高德端真实源码与运行机制独立核验——确认 `CE-023`（巡航 HTTP 车道 `CruiseLaneTracker`）与 `CE-024`（巡航 HTTP 轮询配额）在高德端不适用（高德生产巡航唯一绑定 `AmapCruiseProvider` / SDK `AimlessMode`），并全量修复适用的 4 项问题。
- **实际改动**：
  - **修复 `CE-022`（在线 MiMo TTS 超时、过期丢弃、离线兜底与分阶段耗时观测）**（`TtsPlaybackPolicy.kt`、`LocalTtsFallback.kt`、`TtsHttpTimingListener.kt`、`TtsPlayer.kt`、`AndroidManifest.xml`、`CruiseScreen.kt`）：OkHttp 收敛 `callTimeout = 4.5s`（`connect/write = 4s`、`read = 4.5s`）；`TtsRetryPolicy` 仅对 `≤ 1.5s` 非超时瞬断做单次快重试；合成或失败总耗时 `> 6s` 静默丢弃防过路口补播；新增 `LocalTtsFallback` 封装 Android 系统离线 `TextToSpeech` 并行预热、共享导航 `AudioAttributes` + `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK` 令牌归还，超时/失败/空 Key 在有效期内自动兜底（被 `stop()` 抢占/取消时严禁兜底）；`AndroidManifest.xml` 补齐 Android 11+ `<queries>` `TTS_SERVICE`；`CruiseScreen` `onDispose` 改为 `tts.release()`；新增 `TtsHttpTimingListener` 记录脱敏 `dns/tcp/tls/ttfb/body/total/reused/connects/reqId` 日志；
  - **修复 `CE-020`（搜索追加关键词后自动回顶）**（`NavSearchScreen.kt`）：提升 `rememberLazyListState()` 传入搜索结果 `LazyColumn`，在 `publish()` 与清空查询时同步调用 `requestScrollToItem(0)`，消除稳定 `key` 首项锚定藏匿顶部新命中项的问题；
  - **修复 `CE-021`（搜索排序 Bucket 2 短子串占比门控）**（`SearchRanking.kt`）：新增 `isSubstantialQuerySubmatch(compactName, compactQuery)`（要求 `compactName.length >= 3 && compactName.length * 2 >= compactQuery.length`），避免远距离极短泛品牌词抢占 Bucket 2 反超上游别名/更名精准匹配；
  - **修复 `CE-019`（巡航/浏览态蓝点显示层平滑）**（`BrowseCarMarkerSmoother.kt`、`MapScreen.kt`）：新增纯显示层线性插值器，仅在 `0.8–200 m` 且 GPS 间隔 `≤ 5s` 时按实测节拍自适应 `350–1500 ms` 平滑，微抖动/超距/切后台/减弱动态/进出导航或预览即时归位；适配高德 `RENDERMODE_WHEN_DIRTY`（`resolveContinuousRenderFps` 在仅首页小地图蓝点滑行时限 `60 fps` 节电，展开/交互/导航维持 `120 fps`，到点或暂停立即回落 `WHEN_DIRTY`），不扰动 `MapEdgeBlur` 快照且插值坐标零回流；
  - **单测、版本与发布同步**：新增 `TtsPlaybackPolicyTest`、`BrowseCarMarkerSmootherTest` 并扩展 `SearchRankingTest`、`MapExpandPolicyTest`（双端均 +11 条单测）；`app/build.gradle` 升至 `1.3.6 / 53`；通过 `.\tools\release-apk.ps1` 构建并校验 `Vela-AMap-v1.3.6-public.apk`（`debuggable=false`，`142,736,669` 字节 / `136.12 MiB`，SHA-256 `BADC689BCC1E1B787D80943ED56A7F91A55900FE88364BB8607DCD5F5CE94974`），按 `D-13`/`D-14` 打独立 Tag `v1.3.6` 并新建独立 GitHub Release `v1.3.6`（Latest），历史 `v1.0.0` ～ `v1.3.5` 永久保留。
- **验证状态**：
  - 【单测确认】`testDebugUnitTest` **448 / 446 passed / 2 skipped / 0 failures**；`testReleaseUnitTest` **437 / 435 passed / 2 skipped / 0 failures**；
  - 【构建与校验确认】`assembleDebug`、`check_16kb_alignment.py`（Debug & Release 均 9/9 OK）与 `tools/release-apk.ps1`（`debuggable=false`、SHA-1 `bb2723230a06555df9512fd4f2fe0726cc9fd15e`、Manifest 边界通过）全部通过；
  - 【未验证】真机与实车表现（离线系统 TTS 兜底听感、搜索追加关键词回顶与短子串排序、巡航/浏览态蓝点平滑观感与功耗）。

### 2.27 M31：`1.3.7` 正式修复版发布（独立核查并修复 `CE-025` 巡航/浏览态背景地图平滑跟随，代码 `a1aeb7e` / Tag `v1.3.7`，2027-01-01）
- **背景**：对照 `CROSS_END_REGISTRY.md` `CE-025` 对高德端独立源码核查，确认 `MapScreen.kt` 巡航/浏览态在 `CE-019` 车标平滑后仍沿用 `maxOf(20.0, accuracyM * 0.8)` 死区与原生 `450 ms` `animateCamera(newLatLng)` 硬拉回中，叠加首页未提频与展开大地图无浏览拖离机制，造成小地图与展开大地图均出现周期性跳动。
- **实际改动**：
  - **新增纯显示层相机跟随状态机**（`ui/screen/BrowseMapCameraFollower.kt`）：行驶中（由 `CruiseScreen.kt` `MapTarget` 透传粗粒度 `isMoving = showSpeed && speedKmh >= 3`）或室外良好定位（`0 < accuracyM <= 25 m`）下零死区；仅静止且低精度/未知精度保留 `max(20 m, 0.8 * accuracyM)` 室内防抖；残余偏移采用 `420 ms` 三次缓出相对偏移衰减叠加于实时车标显示坐标，超距（`> 200 m`）或减弱动态直接归位，不按单帧位移误判高速掉帧；插值与收敛坐标严格停留在 `ui/screen/`，绝不回流限速、电子眼、区间测速或路线数据判断；
  - **共享 VSync 循环、手势仲裁与高德专属帧率/快照门控**（`ui/screen/MapScreen.kt`）：移除旧 `20 m+` 死区 `animateCamera` 逻辑，与 `CE-019` `BrowseCarMarkerSmoother` 共用同一个 `withFrameNanos` 循环同帧更新蓝点与 `aMap.moveCamera(CameraUpdateFactory.newLatLng(...))`（保留用户缩放与旋转）；补齐展开浏览态单指拖图脱离、双指捏合/旋转暂停与手势惯性结算恢复，并与 `recenterKey`/收起小地图 `detail`/退导航 `resetKey` 显式相机动画严格让权协同；`resolveContinuousRenderFps` 保证首页小地图程序化跟车稳锁 `60 fps`（不因 `cameraMoving = true` 震荡至 `120 fps`），收敛/隐藏/切后台即时回落 `RENDERMODE_WHEN_DIRTY` + `runOnDrawFrame()`；新增 `shouldScheduleHomeEdgeSnapshot` 在跟车期抑制 `MapEdgeBlur` 重复 GL 回读，并在停稳、展开收起、切页与切后台返回后干净恢复无旧边缘重影；导航态、预览态、阶段 B 与数据层零改动；
  - **单测、版本与发布同步**：新增 `BrowseMapCameraFollowerTest`（7 项）并扩展 `MapExpandPolicyTest`（17 项，含首页 60 fps 锁定与 `shouldScheduleHomeEdgeSnapshot` 门控）；`app/build.gradle` 升至 `1.3.7 / 54`（代码提交 `a1aeb7e`）；通过 `.\tools\release-apk.ps1` 构建并校验 `Vela-AMap-v1.3.7-public.apk`（`debuggable=false`，`142,753,053` 字节 / `136.14 MiB`，SHA-256 `4ECC8A0F37479FDFA351C24FEE7569D3CE55736EDF78BB5880066267741F1BB6`，SHA-1 `bb2723230a06555df9512fd4f2fe0726cc9fd15e`），按 `D-13`/`D-14` 打独立 Tag `v1.3.7` 并新建独立 GitHub Release `v1.3.7`（Latest），历史 `v1.0.0` ～ `v1.3.6` 永久保留。
- **验证状态**：
  - 【单测确认】`testDebugUnitTest` **456 total / 454 passed / 2 skipped / 0 failures / 0 errors**；`testReleaseUnitTest` **445 total / 443 passed / 2 skipped / 0 failures / 0 errors**；
  - 【构建与校验确认】`assembleDebug`、`check_16kb_alignment.py`（Debug & Release 均 9/9 OK）与 `tools/release-apk.ps1`（`debuggable=false`、无 `ProbeActivity`/Debug 组件、SHA-1 一致）全部通过；
  - 【未验证】`CE-025` 真机与实车表现（小地图与展开大地图行驶跟车丝滑度、展开态拖图脱离/双指缩放旋转保留与回中/收起/退导航恢复、室内防抖及 Android 12+ `MapEdgeBlur` 边缘恢复观感）。
