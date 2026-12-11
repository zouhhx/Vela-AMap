# CROSS_REVIEW_REPORT.md — Velora 导航地图五类问题最终独立审查报告

- 审查者：独立技术审查 Agent（非主开发 Agent，不参与修复）
- 报告日期：2026-11-16
- 审查过程：第一阶段独立分析（不接触主开发 Agent 报告）→ 第二阶段交叉验证（审查 `SpeedLimitMeter/docs/NAV_MAP_ISSUES_REPORT_2026-11-16.md`）→ 本最终整合报告
- 审查边界：全程只读。未修改任何项目代码/配置/依赖/构建文件，未改变 Git 工作区状态，未运行构建/单测/设备。本报告文件保存在仓库外（`<workspace>\CROSS_REVIEW_REPORT.md`），以避免向项目仓库引入未跟踪文件。
- 结论分级口径（全文统一）：
  - **【充分】** 已有充分证据支持（代码/字节码/截图可直接证明）
  - **【较可能】** 较有可能，但仍需真机验证
  - **【不足】** 证据不足，暂时无法定性
  - **【误判】** 判断存在明显问题，需要重新分析

---

## 0. 基线、材料与证据边界

### 0.1 代码基线（已核实）

| 项 | 状态 | 核实方式 |
|---|---|---|
| main HEAD | `0469507` = 2.3.9 / versionCode 22 | `git log` |
| 工作区 | 2.5.0 / versionCode 25，**未提交**；26 个改动（21 modified + 5 untracked） | `git status` 逐项核对，与 HANDOFF 一致 |
| 被测 APK | `dist/Velora-preview-debug.apk`，构建 2026-11-15 22:15 | 文件 mtime |
| **被测包 = 当前工作区代码** | 成立 | APK 全部 15 个 dex 分片检索到 2.5.0 独有字符串：`reset after nav applied=`、`navi dayNight mode=`、`begin navi scene 2d=false`、`restore cruise scene 2d=true mapDay=`；源码 mtime 22:11–22:15；截图时间 22:54–22:55 晚于构建 |

因此本报告所有代码结论对应真机表现所在的构建。2.4.0/2.4.1/2.5.0 均无 commit，不能表述为"main 已修"。

### 0.2 材料

- 六份核心文档：HANDOFF / BUG_TRACKER / PRODUCT_REQUIREMENTS / DECISIONS_AND_BOUNDARIES / DEVELOPMENT_HISTORY / OPEN_QUESTIONS（2026-11-16 对账版）。
- 专项记录：`docs/NAV_MAP_SCENE_2026-11-15.md`（2.5.0 三现象）、`docs/PHASE0_G0.md`、`docs/NAV_CRASH_INVESTIGATION.md`。
- 主开发 Agent 报告：`docs/NAV_MAP_ISSUES_REPORT_2026-11-16.md`（下称"对方报告"）。
- 本轮真机截图 5 张（22:54–22:55，夜间）。
- 百度 Map-Navi 9.0.2 字节码（javap，JBR）与 res 资源名清单；地图 SDK 同包字节码。
- 当前工作区源码（重点：MapScreen / NavSearchScreen / CruiseScreen / BaiduNavSource / MapSceneController / LaneDrawableMapper / NavHud / SettingsScreen / SettingsRepository / CruiseViewModel / Color）。

### 0.3 本轮缺失证据（贯穿全文的限制）

- 无本轮 `nav-trace.log`（`[FIT]`/`[SCENE]`/`[GUIDE]`/`[HOST]`/`[MAP]`）。
- 无车道原始 `resName` + action 日志（现有代码不打印）。
- 无 view hierarchy dump / logcat / 相机写入时序记录。
- 凡依赖运行时的归因一律标【较可能】或【不足】，并给出补证路径（§9）。

### 0.4 截图观察事实（证据附录摘要）

| 截图 | 时间 | 观察 |
|---|---|---|
| 1 | 22:54 | 路线预览页（未进导航）。**白底地图**；蓝色单色路线（我方 Polyline，mint=#007AFF）顶满并裁切于地图视口上下边缘，无 28dp 留白；3 张路线卡片已出现；status="算路成功 461点 · 3条" |
| 2 | 22:55 | 导航中（NavHud 在屏：转向卡+车道行+ETA+退出）。深色导航底图；SDK 车标（白圆蓝箭头）；带白色箭头的导航路线；**SDK 自绘"更近/更远 慢8分钟"路线气泡**；转向卡左转箭头蓝色细小；车道行=[左转黑][直行蓝+蓝框][直右蓝+蓝框]；目视北向上 2D |
| 3 | 22:55 | **MapChrome 在屏（返回/演示/搜索目的地/设置），无 NavHud/ETA** → navActive=false；深色底图+绿色路线+SDK 车标；zoom 约 12–13；目视 2D |
| 4 | 22:55 | 同 3 的 chrome；zoom 约 16–17 街道级；SDK 车标 + **我方 Marker 样式圆点同屏共存**（与车标有偏移，符合 raw GPS vs 绑路位置差）；目视 2D |
| 5 | 22:55 | 退出后首页：左侧白底速度计，右侧地图仍**深色导航底图 + 绿色路线层 + SDK 车标**；目视 2D、街道级 zoom（与我方 resetKey 写入 16.604/overlook 0 相符） |

关键点：截图 1 证明**夜间未进导航时我方地图为白底**；截图 3/4/5 证明**导航结束后引擎导航场景（配色/路线层/车标层）残留**；截图 2 的 SDK 气泡与截图 4 的我方 Marker 同屏，是裁决"可见地图归属"争议（§2）的核心视觉证据。五张截图均**未见 3D 倾斜**。

---

## 1. 总体审查结论

### 1.1 五类问题最终定性速览

| # | 问题 | 是否真实缺陷 | 最终主归因 | 分级 | 修复就绪度 |
|---|---|---|---|---|---|
| 1 | 首次算路比例尺异常 | 是，2.5.0 后仍存在 | fit 在 update 内用布局前旧视口 + 同帧视口收缩 + 一次性门控 | 【充分】（静态可证，真机 [FIT] 可闭环） | 可修复（方案微调） |
| 2 | 退出后导航样式/路线残留 | 是，此前处理未解决 | 引擎场景未有效复位 + 路线/车标图层零清理 + 存在不销毁退出路径 | 缺陷存在【充分】；复位失败具体机制【较可能】 | 需调整后修复 |
| 3 | 日夜设置不生效 | 是，设置链路完整但不权威 | SDK 自动日夜（AUTO）未禁 + 一次性 comapi 样式被覆盖/或被拒 + 无纠正钩子 | 【较可能】 | 需调整后修复 |
| 4 | 转向/车道视觉与方向表达 | 视觉缺陷是；数据逻辑待定性 | 文本字形实现 + 组合顺序反直觉 + 推荐语义/路口归属未验证 | 视觉【充分】；数据逻辑【不足】 | 视觉可修复；高亮规则需调整 |
| 5 | 导航中地图自动往复 | 是（新发现，文档未跟踪） | 我方 GPS 跟随与 SDK 车锁双相机所有者竞争 | 【较可能】 | 方案需重设计 |

### 1.2 对主开发 Agent 报告的整体评价

质量**中上**：证据分级口径清晰、P0 先补证再动行为、保护项清单与验收标准齐全；发现了我第一阶段遗漏的真实缺陷（`onNaviGuideEnd` 不销毁退出路径），并补全了我未覆盖的地图 SDK 日夜接口层（字节码核实存在）。

但存在**一处贯穿性过度定性**与**多处关键推理错误**，直接误导修复方向：
1. 将"屏幕上渲染的是 SDK 自己的地图、不是我们的 TextureMapView"标为「已确认」（对方 §2.2），而其证据链中至少两条推理不成立、且与 Compose 视图层级矛盾；其自身 §0 又标"有依据待闭环"，前后口径不一。→【误判】（应降级为假设）
2. 由该结论推出"#2/#3/#5 必须在 SDK 层修、我方地图侧修复无效"（对方 §6.3），排除了我方相机写入与共享引擎竞争这一有代码直证的可能 → P5 不完整。→【误判】
3. §2.2 表格"我方地图全程 2D（因 `isOverlookingGesturesEnabled=false`）"与"截图明显 3D"两条均不成立（开关只禁手势；截图均 2D）。→【误判】
4. §4.2 将"高亮错车道"归因为"文件名启发式猜错"并标"原因明确/已确认"，属把假设当结论；其"只高亮与当前转向相关车道"的修复有误导驾驶风险。→【误判】（方案需调整）
5. §3.2 引用的偏好接口名 `setNaviDayAndNightMode` 不存在（字节码核实）。→【误判】（名字需更正）

其余现象描述、#1/#4 实现层定位、#2 退出路径缺陷、P0/P2/P4 视觉项方向**可信**。

---

## 2. 贯穿性争议：导航期间/退出后可见地图的归属（分歧 D1）

此争议决定 #2/#3/#5 的修复层选择，是两份报告最大的分歧，**双方均未运行时闭环**。

### 2.1 双方模型

- **我方模型（共享引擎）**：地图 SDK 与导航 SDK 共用进程级 native 引擎；`add_map=false` 下导航引擎把导航场景（配色/路线层/车标层/相机）渲染进**我方 TextureMapView**；我方 Marker/Polyline 叠加在同一表面。与 2.5.0 专项文档模型一致。
- **对方模型（双地图）**：`ADD_MAP=false` 未阻止 SDK 自建地图；导航期间与退出后屏幕上可见的是 **SDK 自己的地图 surface**，我方地图被盖住或无关。

### 2.2 证据权衡

支持我方模型 / 反对对方模型：
1. **视图层级（z-order）**：`CruiseScreen.kt:155-170` 中 NaviGuideHost 先组合、MapTransitionLayer 后组合 → guide 宿主位于我方地图**之下**；导航中 mapAlpha=1、progress=1 无 DstOut 擦除 → 我方地图不透明全屏覆盖。宿主内任何 SDK 地图都**不可见**。对方模型要成立，必须另有高于 Activity content 的 window/surface，对方无层级证据。
2. **我方 Marker 与 SDK 车标同屏**（截图 4）：我方 Overlay 属于我方 BaiduMap 实例；若可见表面是 SDK 独立地图视图，不应渲染我方 Marker。同屏共存支持共享引擎。（保留余地：该圆点亦可能是 SDK 自绘 raw-GPS 指示，需 hierarchy/日志裁决。）
3. **退出后相机符合我方写入**（截图 4/5 街道级 zoom、2D）：与我方 resetKey effect（zoom 16.604/overlook 0/rotate 0）相符；若可见表面是残留 SDK surface，不应反映我方相机写入。
4. **对方两条视觉证据推理不成立**：`isOverlookingGesturesEnabled=false` 只禁**手势**，不禁引擎/程序设置 overlook；共享引擎下我方视图同样能渲染车标/带箭头路线。且五张截图目视均 2D，"明显 3D"不成立。
5. **对方 §2.3 自相矛盾**：若可见地图真是 SDK 导航地图，则 `BNMapController.setDayNightMode(2)` 作用的正是它，调色板**应变浅**；"调样式完全没变化"不能用"层错"解释，只能用"被拒 / AUTO 覆盖 / 图层未清"解释——与我的归因汇合。

支持对方模型的合理内核：
- `add_map=false` 的实际语义确实不等于"SDK 不画任何东西"；SDK 引擎在我方地图上主动渲染导航层与气泡（截图 2）是事实，**B 方案"自有地图+只听回调"的产品假设在渲染层面不成立**——这一点双方一致，且应写入交接文档。
- 共享引擎模型同样缺少运行时直接证据（hierarchy dump / 引擎归属日志）。

### 2.3 最终判断

- 对方"已确认双地图"：【误判】（过度定性；证据与层级矛盾）。应降级为假设。
- 我方"共享引擎"：【较可能】（更 parsimonious、与 z-order/同屏 Marker/退出后相机一致），** likewise 未运行时闭环**，本报告不将其当作事实。
- 双方共识且【充分】的部分：导航期间 SDK 引擎在可见地图上主动渲染导航路线/车标/气泡并控制相机；退出后这些层残留。
- **裁决手段**：view hierarchy dump（确认 guide 宿主内是否含地图 surface、是否有额外 window）+ `[HOST]` parent/children 日志 + 退出后对我方 BaiduMap 做标识性写入（如临时改 mapType）观察可见表面是否响应。P0 出口条件必须包含 D1 裁决，否则 P1/P3/P5 的层选择仍建立在假设上。

---

## 3. 五类问题逐项最终审查

### 3.1 问题 1：第一次进入路线规划时地图比例尺异常

**用户反馈细节**：首次进入路线规划显示范围不合适、比例尺异常；切换其他路线后恢复；预期完整路线起终点同屏。不能因切换后正常而认定首次正常。

**确认事实【充分】**：
- 缺陷仍在（截图 1 路线裁切于视口上下边缘、无留白）。当前症状（铺满视口两端裁切）与 2.4.1 时期（省域尺度、路线缩成点）**是不同失效形态**：2.5.0 的重载修复改变了失败模式但未治愈。
- 2.5.0 已修掉 `(bounds,120,120)` 重载误用（该层确实有效）；现 fit 用 `view.width/height - 28dp`（`MapScreen.kt:627-631`）。
- fit 位于 `AndroidView.update` 副作用（`MapScreen.kt:612-646`），update 先于本帧布局执行，读取的是**上一帧布局尺寸**；`fittedRoute = route`（641 行）一次性门控，布局稳定后不重算。
- 触发 fit 的同一次 recomposition 同时改变视口：`NavSearchScreen.kt:207-210` status 行在算路成功时消失、`257-283` 路线卡片行从空变为 3 张卡片，地图 Box 为 `weight(1f)`（241 行）→ 本帧布局后视口变矮。
- 机制链：旧（偏大）fitH → 适配 zoom 偏高 → 视口收缩后同一 zoom 溢出 → 两端裁切；切换路线时视口已稳定 → 重算正确。精确解释"首次坏、切换好"。

**双方判断比较**：
- 对方机制 A 与我一致（表述为"容器比最终更高、卡片尚未参与测量"，方向对但未点明 update 先于布局的确切时序与 status 行变化）。
- 对方机制 B（SUCCESS 时点子集 → bbox 偏小 → zoom 偏高）：**存在内部逻辑漏洞**。fit 门控与 Polyline 使用同一个 `route` 列表：若首 fit 用子集 R1、TO_NAVI 更新为全集 R2，则 `route != fittedRoute` 成立会触发重 fit（尺寸已稳定）→ 不残留裁切；"后续点集与首次相等则不重算"情形下绘制的也是子集（应完整可见）→ 也不裁切。B 要成立必须假设"画面路线是 SDK 引擎层全集、我方 fit/polyline 是子集"，依赖未证实的引擎层前提。→ B 降级【不足】。
- 对方机制 C（矩形锚点偏左上）：与截图水平居中不完全吻合，保留低概率【不足】。
- 我第一阶段另提的备选（SDK 引擎在 plan success 自设相机异步覆盖我方 fit）：保留【不足】，用 `[FIT]` 判别（若 view 尺寸=最终视口且 zoom 合理但画面仍溢出则支持）。

**最终定性**：主因 = 布局时序竞争 + 一次性门控，【充分】（静态可证）；真机闭环只需对照 `[FIT] view=WxH` 与最终地图视口尺寸。

**修复方案审查**（对方 P2 / §1.6）：
- "尺寸稳定后再适配 + 尺寸变化允许重算一次"：正确针对主因，覆盖切换/二次进入。✔
- "自校验：bounds 投影 > 视口则降一级 zoom 重试"：保底思路可取，但盲降一级可能过度缩小；应优先用正确尺寸重算，降级仅作最后保底。需微调。
- 需同时覆盖 status 行消失引起的高度变化；验收留白与代码 28dp 对齐（对方写 ≥24dp，可接受但建议统一 28dp）。
- 保留 `[FIT] view/fit/applied/zoom` 作为验收。✔
- 结论：**微调后可进入修复**。

**预期结果**：冷启动首次算路即整条路线含起终点在视口内且四周留白；连续切换 1→2→3 zoom 只随实际范围小幅变化；`[FIT] applied=true` 且 view 尺寸=最终视口。

### 3.2 问题 2：退出导航后地图仍保持导航样式

**用户反馈细节**：点右下角退出后路线与黑色导航样式仍在；退出地图界面回首页仍保持；此前已处理过但真机未恢复。

**确认事实【充分】**：
- 缺陷仍在：截图 5 首页地图深色导航底图 + **绿色路线层 + SDK 车标**。我方 Polyline 为 mint 蓝且会在 route 清空时移除（`MapScreen.kt:665-668`），故绿色路线与车标必为**引擎层残留**，非我方 Overlay。
- 用户退出路径完整：NavHud「退出」→ `CruiseScreen.kt:503` → `BaiduNavSource.stop()`（`BaiduNavSource.kt:489-517`）；BackHandler:114、DisposableEffect:129 同路径。stop 内 `onPause→onStop→onDestroy(false)` → 移除 guideView → `MapSceneController.restoreCruiseScene()`（`MapSceneController.kt:76-90`：`setMap2DLook(true)` + `setDayNightMode(MAP_DAY=2)`）→ `_sceneRevision += 1`（511 行）→ MapScreen resetKey effect（513-535 行）重应用 MAP_TYPE_NORMAL/buildings false/overlook 0/rotate 0/zoom。**链路存在 ≠ 生效**。
- **路线层/车标层零清理**：全 app/src 检索 `removeRoute|RouteGuider|clearRoute|showCarResultLayer|setCarLogoVisible` 均 0 命中。BUG_TRACKER C12 风险成真，且**车标层残留为文档未覆盖的新事实**。
- **不销毁退出路径（对方发现、我第一阶段遗漏，采纳）**：`onNaviGuideEnd`（`BaiduNavSource.kt:601-604`）只置 `_active=false`，不 stop、不复位引擎。SDK 主动结束引导时 HUD 消失回 MapChrome，但 guide 存活、引擎导航场景保留；且 BackHandler 因 navActive=false 不再拦截导航。截图 3/4（MapChrome 在屏、无 ETA）与该状态或"退出后引擎残留"状态均吻合，需日志区分。
- resetKey effect 只改我方 BaiduMap 对象的 mapType/相机，**改不到引擎级导航配色与图层**；即使该层 applied=true，深底图与路线/车标仍可保留。

**较有可能的原因【较可能】**（复位失败的具体机制，三选或多选，需日志）：
1. `setDayNightMode(2)` 被拒（返回 false）或 onDestroy 后 controller 失效；
2. restore 一次性、与 onDestroy 同步紧邻执行，SDK 异步 teardown 或自动日夜定时器随后重写样式，无重试/纠正；
3. professional setting 的 AUTO 通道未复位（见问题 3），自动逻辑回切夜间。

**对方判断审查**：
- "残留是 SDK 地图 surface 未移除"：与 z-order 矛盾（§2），【误判】作为已确认结论；作为假设保留【不足】。
- "上一轮修错了层"：部分合理（调色板-only 确实不够），但机制表述错误——comapi 作用于共享引擎（即渲染可见表面的引擎），是调色板的**正确对象**；失败原因在被拒/覆盖/图层未清，而非对象错。且其模型自相矛盾（§2.2 第 5 点）。【误判】（推论需重新分析）
- `onNaviGuideEnd` 路径：【充分】，采纳。
- 其 §2.5 诚实列出未确认项、§2.6 给四行判别日志：合理。✔

**修复方案审查**（对方 P1 / §2.7）：
- `onNaviGuideEnd` 统一走 stop()：方向正确，**但有重入/线程漏洞**：该回调在 SDK 回调线程触发，stop() 内 `(view?.parent as? ViewGroup)?.removeView(view)` 非主线程会抛 CalledFromWrongThreadException；正常 stop teardown 期间 SDK 可能再发 onNaviGuideEnd → 双 stop。必须主线程 post + `guideActive` 守卫。需调整。
- 固定销毁序 + 宿主校验：合理；"host 置 GONE 再移除"在共享引擎模型下对可见表面无效但无害。
- 兜底 `stopNavi()` / `forceQuitNaviWithoutDialog()`：字节码核实存在于 IBNRouteGuideManager，✔ 可作 surface/图层残留兜底。
- **缺口**：未提引擎路线/车标图层清理（候选 `setCarLogoVisible(false)` / `showCarResultLayer(false)`，需字节码/真机确认）；未提复位后验证与再应用（监听 onDayNightChanged / 延迟复查）。
- 风险自注"过度销毁致下次进入失败 → 连续进出 3 次回归"：合理，✔ 保留并加"二次进入仍 3D/授权 OK"。
- 结论：**调整后进入修复**。

**预期结果**：任何结束路径（用户退出/SDK 主动结束/Back/离页）后 1 秒内回白底 2D、无路线/车标残留、首页角落同步；二次进入导航仍 3D 视角与正常授权。

### 3.3 问题 3：导航地图颜色设置无效

**用户反馈细节**：设置选白色（白天）但进导航仍黑；用户猜测服务端按时间下发夜间样式（明确要求不得直接认定）。

**确认事实【充分】**：
- 设置链路完整：`SettingsScreen.kt:124-137`（白天/夜间/跟随系统）→ `CruiseViewModel.kt:137` → `SettingsRepository.kt:91,107`（默认 day）→ `CruiseScreen.kt:125` → `BaiduNavSource.setDayNightMode:81-86` → `applyNaviDayNight`（onCreate 前:364、onCreate 后:384、导航中改设置:85）。22:55 选白天仍黑 → 设置未体现。
- **日夜控制通道（字节码核实）**：
  - 导航 adapter 公开层：`IBNOuterSettingManager.IBNProfessionalNaviSetting.setDayNightMode(int,int)`；常量 `IBNOuterSettingParams.DayNightMode{AUTO=1, DAY=2, NIGHT=3}`。
  - 导航 comapi 层：`BNMapController.setDayNightMode(int):boolean` + `MapParams.Const.MapStyleMode{SYSTEM=0,DEFAULT=1,MAP_DAY=2,MAP_NIGHT=3,NAV_DAY=4,NAV_NIGHT=5,...}`（2.5.0 只用此层，NAV_DAY=4）。
  - 地图 SDK 全局层（对方补全、我核实存在）：`com.baidu.mapsdkplatform.comapi.commonutils.DayNightModeManager{MODE_DAY=1,MODE_NIGHT=2,MODE_AUTO=3}` + `SunRiseDownTimeHelper`（日出日落自动）+ `registerListener`。
  - 地图 SDK 单图层（同上）：`BaiduMap.setMapThemeMode(BMThemeMode{Default,Satellite,Dark,DarkSatellite})`。
- **App 从未设置 professional setting → SDK 日夜模式保持默认 AUTO（按时钟/日出日落，即 BNAutoDayNightHelper）**；自动逻辑可在 onStart/定时器 tick 覆盖 comapi 一次性样式。
- **未 override `IBNaviListener.onDayNightChanged(DayNightMode)`**（字节码存在；BaiduNavSource naviListener:536-605 未覆盖）→ 被覆盖后无感知无纠正。
- **应用时机缺 onStart 之后一次**（`startWhenLaidOut:463-479` 只 onStart/onResume）。
- `SettingsScreen.kt:139` 文案"导航开始时生效；不按时段自动切换"是**未实现的承诺**。
- 对方 §3.3"不能认定服务端强制下发夜间样式"：与我一致，✔（现有证据只支持本地按时钟自动逻辑）。

**较有可能的主因【较可能】**：用户设置经 comapi 应用后被 SDK AUTO 自动逻辑覆盖（或调用被拒），且无纠正钩子。用户"服务端下发"猜测方向接近但不准确：证据指向**客户端 AUTO**。需 `[SCENE] applied=?` + onDayNightChanged 观测闭环。

**对方判断审查**：
- 三层控制表：接口全部字节码核实存在，覆盖比我第一阶段更全，**采纳补全**。
- 但**截图 1（22:54、未进导航）我方地图白底** → 全局按时钟自动夜化并未作用于我方视图 → 第一套**不是本轮黑图主因**（其 §3.4 夜间对照实验仍值得做，但可预判"仍白底"）。对方未利用此反证。
- §3.2 选项 2 接口名 `setNaviDayAndNightMode` **不存在**（字节码仅 `setDayNightMode(int,int)` 与 `setNaviDayAndNightModeLinkMiniMap(boolean)`）→【误判】（名字更正）；"设偏好而非一次性样式"的方向正确，落点即 professional setting 关 AUTO（与我方案汇合）。
- 未提 onDayNightChanged 作纠正钩子（仅列观测）、未提 onStart 后补应用、未提设置页文案承诺。

**修复方案审查**（对方 P3 / §3.5）：
- 三档保留、跟随系统读 uiMode 不按时钟：✔ 与现实现一致。
- 导航侧设偏好关 AUTO：✔ 但接口名更正为 `IBNProfessionalNaviSetting.setDayNightMode(DAY/NIGHT, …)`；需确认第二参数语义（未文档化，真机验证）。
- 地图侧 `setMapThemeMode(default/dark)` 与全局解耦：接口真实；但与引擎导航场景的优先级未验证，可能无效但无害；需回归"巡航恒浅色"口径（OPEN_QUESTIONS Q28 待用户裁决）。
- 补 onStart 后应用 + onDayNightChanged 纠正 + 全调用记录 applied/getCurrentMode：需补充。
- 结论：**调整后进入修复**。

**预期结果**：选白天任何时刻进导航均浅色且导航中保持；选夜间立即变深；跟随系统随深色开关重进跟随；日志证明无 AUTO 回切。

### 3.4 问题 4：导航路线指引与车道指引的视觉及逻辑问题

**用户反馈细节**：转向文字与箭头太小、箭头尤其细，期望整体放大+加粗（不能只放大文字）；上方左转箭头蓝、下方直行/右转蓝而左转黑，期望视觉规则统一（下方可统一黑、突出推荐也须逻辑一致）；最右车道直行+右转组合图标不直观，需判断数据与显示准确性（不能只看 UI）。

**确认事实【充分】（视觉/实现层）**：
- 转向箭头 = **Unicode 文本字形「←」26sp 默认字重**（`NavHud.kt:100`），非矢量图标；距离 30sp Light（103-109）。细笔画为字体固有，放大字号不改变笔画粗细比 → "放大+加粗"必须矢量重绘或加重字重。
- 车道图标 = 文本字形拼接 15sp、36×40dp 盒（`NavHud.kt:125,135-139`）。
- 颜色规则：recommended→mint 蓝+蓝框、非推荐→colors.text 黑（`NavHud.kt:122,128-132`；`Color.kt:53,56` 浅色 text=#000000、mint=#007AFF）。即"上蓝、下推荐蓝/非推荐黑"是**当前实现的有意规则**，与用户期望属**产品口径分歧**，非偶发 bug。
- **组合车道字形顺序反直觉**：`LaneDrawableMapper.kt:22-27` 先插 RIGHT 后插 STRAIGHT → 直行+右转显示「→↑」（右转箭头在直行左侧），非组合分叉图标亦非「↑→」；截图 2 最右盒正是 →↑。
- `dirs.isEmpty()` 兜底 STRAIGHT 可能凭空加直行箭头（对方指出，✔ 与我一致）。
- `BNavLineItem` 仅 resName+drawable（字节码），无结构化方向/推荐 → C5 限制属实；mapper 对 `around_*`（环岛）等语义有丢失（如 straight_and_around_right → RIGHT+STRAIGHT）。

**数据逻辑：证据不足【不足】，三解释并存**（截图 2：下一转向=左转 287m，但左转车道黑、直行/直右蓝）：
- (a) 车道信息对应**更近一个直行通过路口**（左转在其后）→ SDK 数据正确、视觉误导；
- (b) **车道回调残留**：`onLaneInfoUpdate` 仅 HIDE 清空（`BaiduNavSource.kt:555-561`），`onGuideInfoUpdate` 转向变化不清 lanes（536-545）→ HIDE 缺失时旧路口车道与新转向卡并存；
- (c) **推荐语义假设不完备**：SDK res 存在 plain/_bright/_gray 三变体（资源清单实证），mapper 把非 _gray 全当推荐；G0 仅一条 SHOW 样本（`docs/PHASE0_G0.md:19`），plain 与 bright 语义未验证。
- 代码**无颜色反置**（recommended=!_gray，Mapper:19；UI mint if recommended）。区分 a/b/c 需 **raw resName + action + 转向距离同帧日志**；现有代码不打印 → 证据缺口兼诊断缺陷。

**对方判断审查**：
- §4.1/4.3 与我一致，✔。
- §4.2 把"高亮错车道"归因"文件名启发式猜错"并标"原因明确/已确认"：把假设当结论（其 §4.4 又承认集合准确性未确认，口径前后不一）。→【误判】（过度定性）
- §4.5.2"只高亮与当前转向相关的车道"：**安全相关逻辑风险**——若解释 (a) 成立（SDK 正常行为），该规则会在当前应直行的路口**错误高亮左转车道**，误导驾驶。→【误判】（方案需调整）
- §4.5.4 先加 `[LANE] resName` 日志再定映射：✔ 正确顺序。

**修复方案审查**（对方 P4 / §4.5）：
- 转向矢量图标+放大加粗、距离与箭头视觉重量对齐：✔ 可进入修复。
- 组合方向单一合成图形+固定排序：✔ 可进入修复（需覆盖三态与 around_* 语义）。
- 高亮规则：**调整为"先 P0-1 验证 SDK 推荐语义与路口归属 → 以 SDK 推荐（bright/gray）为真值 → 转向仅作交叉校验/兜底"**；不得默认转向绑定。
- 依据 P0-1 修正映射表：✔。
- 结论：**视觉项可进入修复；高亮规则调整后进入**。

**预期结果**：驾驶中 2 秒内可辨转向与距离；车道方向与数据一致、组合车道单图形表达；高亮与推荐语义一致且有明确产品规则（用户口径：下方默认黑、突出逻辑一致）。

### 3.5 问题 5：进入导航后地图持续自动前后移动（新发现）

**用户反馈细节**：有时进导航后地图持续反复前后移动不停；手动拖动/缩放均无法阻止；触发条件不明、不确定是否每次发生；要求作为独立问题调查，不与问题 1 混淆。

**确认事实【充分】（代码存在性）**：
- 导航期间常驻地图 `fitRoute=false`（`CruiseScreen.kt:167`）、preview=false → **GPS 跟随 effect 在导航中仍然活跃**（`MapScreen.kt:500-508`）：每次 lat/lng 变化（MapLayerHost 500ms 轮询 `CruiseScreen.kt:380-386` + GPS 1Hz）触发 `animateMapStatus(newLatLng, 450ms)`，无滤波无去抖。
- 共享引擎被导航 SDK 车锁视角控制（字节码 `BNMapController.setNaviCarPos/setLevel/zoomToFullView`；professional setting `setAutoScale/isAutoScale/setFixedLevelEnable/setFixedLevel`）。截图 2 SDK 自绘路线气泡证明引擎在可见地图上主动渲染并控制导航场景。
- 该跟随 effect 为 2.5.0 之前既有逻辑（git diff 证实本轮 CruiseScreen 仅新增日夜 effect）→ **非 2.5.0 回归，而是 2.4.1 真导航可用后暴露的设计缺口**。
- **六份文档与 BUG_TRACKER 均无此问题条目** → 文档遗漏（双方报告都应补）。

**较有可能的主因【较可能】**：双相机所有者竞争——我方跟随把车拉回屏幕中心（北向上、保留 zoom），SDK 车锁把车放在导航锚点（heading-up、导航 zoom），交替写相机 → 前后往复；手动拖动在下一 GPS tick（≤0.5s+450ms）被我方覆盖、手动缩放被 SDK 锁/自动缩放覆盖 → "无法阻止"；静止时 GPS 噪声仍触发跟随 → "一直不停"（与截图 0 km/h 吻合）。

**对方判断审查**：
- §5.1 确认 recenter 无去抖存在：✔ 与我一致。
- 但"若屏幕是 SDK 地图则与现象无关"的**条件排除不成立**：在共享引擎模型下（§2 证据支持）我方 recenter 动的正是可见地图；即使按对方双地图模型，P5 也只修了不可见侧或只修 zoom 不修 pan。**两种模型下 P5 都不完整**。→【误判】（条件排除）
- §5.2 autoScale/速度 0↔3 抖动触发自动缩放：可解释"忽远忽近"（zoom），**不解释"前后移动"（pan）**；保留为次级候选【较可能】。
- §5.3 拖动回位时间判别法（~1s 我方 / 3–5s SDK）：可用但判别力弱——双所有者竞争下回位≈0.5–1s 会被判成"我方 recenter"，随后只做去抖仍压不住 SDK 拉回。
- §5.4 诚实标未确认：✔。

**修复方案审查**（对方 P5 / §5.5）：
- **核心缺口：导航期间相机所有权移交 SDK（禁用 app 跟随/zoom 写入），退出后恢复**。对方方案完全没有这一动作。需重设计。
- recenter 去抖+静止锁定（如 8m 阈值）：对巡航静止抖动有益，但**若全局生效会改变用户已确认的巡航小地图持续跟随（B14 ✅V）** → 与保护项冲突；需限定导航态或单独产品裁决。
- 手势免打扰窗口：同上，触及已确认跟随口径，需产品裁决。
- 关 autoScale/固定层级：只治 zoom 不治 pan；可作为导航态可选项。
- `[CAM] source/target/手势后` 日志：✔ 必要，且需能区分 app 写入与 SDK 写入。
- 结论：**需重设计后进入修复**（导航态所有权移交为主，巡航去抖单独裁决）。

**预期结果**：导航中无自动往复；手动拖动/缩放可保持（或有明确自动回正产品规则）；行驶中跟随正常无抖动；静止不自行移动；退出后巡航跟随恢复。

---

## 4. 双方分歧汇总与权衡

| # | 分歧 | 我方判断 | 对方判断 | 证据权衡 | 第三种可能 | 证据是否足够 |
|---|---|---|---|---|---|---|
| D1 | 可见地图归属 | 共享引擎渲染进我方 TextureMapView【较可能】 | SDK 自建地图 surface 在屏（标已确认）【误判】 | 我方：z-order、我方 Marker 与车标同屏、退出后相机符合我方写入、截图均 2D；对方：车标/路线纹理（共享引擎下同样成立）、"手势禁=2D"（错误）、"3D"（截图不支持） | SDK 另加高于 content 的 window surface（无证据） | 双方均未闭环；需 hierarchy dump + [HOST] |
| D2 | #2 调色板不恢复归因 | AUTO 覆盖/一次性无验证/图层未清【较可能】 | "修错层"【误判】 | 对方模型自相矛盾：若可见=SDK 导航地图，comapi 调色板应生效 | onDestroy 后异步 teardown 重写场景 | 不足；需 [SCENE] mapDay=? + onDayNightChanged |
| D3 | #5 我方 recenter 是否相关 | 相关且主因之一【较可能】 | 条件排除（依赖 D1）【误判】 | 代码直证导航期间 effect 活跃；D1 不成立则排除无效 | 仅 SDK follow/autoScale | 不足；需关跟随对照实验 + [CAM] |
| D4 | #4 高亮错车道归因 | 三解释并存【不足】 | 启发式猜错（标已确认）【误判】 | 代码无颜色反置；_gray 有 G0 单样本；三变体资源实证 | 车道信息对应更近路口（SDK 正常） | 不足；需 P0-1 raw resName+action+转向同帧 |
| D5 | #3 控制层数与主因 | 双通道；AUTO 覆盖主因【较可能】 | 三套；三种可能并列 | 对方接口字节码真实、覆盖更全（采纳）；但截图 1 夜间白底排除全局主因 | 单图 theme 被引擎场景覆盖 | 接口存在【充分】；主因归属需对照实验 |
| D6 | #1 机制 B | 不成立（同列表驱动 fit 与 polyline） | 候选之一 | 同列表逻辑反驳；除非引擎层画全集 | — | B【不足】 |
| D7 | #1 主因表述精度 | update 先于布局 + 同帧视口收缩（含 status 行） | "容器尚未参与测量"（方向对、时序不精确） | 双方实质一致 | — | A【充分】 |

### 4.1 我第一阶段判断的修正（采纳对方）

1. **遗漏 `onNaviGuideEnd` 不销毁退出路径**：对方发现，代码直证（BaiduNavSource:601-604），采纳为 #2 的确认缺陷之一，并纳入 P1 修复（加线程/重入守卫）。
2. **未覆盖地图 SDK 全局/单图日夜接口层**：对方补全，字节码核实存在（DayNightModeManager/SunRiseDownTimeHelper/BMThemeMode/setMapThemeMode），采纳补全；但主因归属以截图 1 反证排除全局层。

### 4.2 我保留的判断（不因对方而改变）

1. 共享引擎模型比双地图模型更 parsimonious 且与 z-order/同屏 Marker/退出后相机一致；但**自我降级为【较可能】假设**，与对方模型同待 hierarchy 证据裁决，不作为修复唯一前提。
2. #4 数据逻辑三解释并存、反对"转向绑定高亮"默认实施（安全相关）。
3. #5 双相机所有者竞争为主因候选、P5 必须包含导航态相机所有权移交。
4. #1 机制 B 的内部逻辑漏洞判定。
5. 文档一致性清单（§7）与"问题 5 未入库"遗漏判定。

---

## 5. 修复方案总体审查（对方 P0–P5）

| 阶段 | 评价 | 风险/缺口 | 结论 |
|---|---|---|---|
| P0 证据补强（[LANE]/[CAM]/日夜 applied+getCurrentMode/guide parent） | 合理且必要，与我补证清单高度一致 | 缺：onDayNightChanged 观测、[CAM] 区分 app/SDK 写入、**view hierarchy 快照（裁决 D1 的关键）** | 补充后执行 |
| P1 退出恢复 | 方向正确；stopNavi/forceQuitNaviWithoutDialog 字节码真实 | onNaviGuideEnd→stop 需主线程 post + guideActive 守卫（防回调线程 removeView 崩溃与双 stop）；缺引擎路线/车标图层清理与复位后再验证；"host GONE" 共享引擎下无效但无害 | 调整后执行 |
| P2 首屏适配 | 针对主因正确 | 自校验盲降一级可能过度缩小（优先正确尺寸重算）；覆盖 status 行高度变化；留白口径统一 | 微调后执行 |
| P3 日夜可控 | 方向正确 | 接口名更正（professional setDayNightMode(int,int) 关 AUTO）；补 onStart 后应用 + onDayNightChanged 纠正；setMapThemeMode 与引擎场景优先级未验证；回归巡航恒浅色（Q28 待裁决） | 调整后执行 |
| P4 HUD/车道 | 视觉项正确 | 转向绑定高亮有误导驾驶风险 → 改"SDK 推荐为真值、转向交叉校验"；合成图形覆盖三态与 around_* | 视觉项执行；高亮规则调整 |
| P5 地图稳定性 | 去抖对巡航抖动有益 | **缺导航态相机所有权移交（核心）**；免打扰/静止锁定全局化破坏已确认巡航跟随（保护项冲突）；autoScale 只治 zoom | 需重设计 |

**保护项影响评估**（对方 §9 清单合理，补充）：
- P1/P3 触及导航启动链路与引擎状态 → 回归"连续进出导航 3 次 + 二次进入仍 3D/授权 OK + RxJava 依赖与崩溃捕获不变"。
- P4 高亮规则、P5 跟随改动触及**用户已确认口径**（车道只给方向不给推荐文字、巡航小地图持续跟随 B14 ✅V）→ 需产品裁决，不得默认实施。
- 红绿灯（static+dynamic 多方向）、电子眼/区间/限速链路、800m 门控、无电子眼不标红、巡航主页视觉与 120fps 过渡：与 P0–P5 无直接耦合，风险低，但 P3 若改巡航底图策略需单独裁决（Q28）。

---

## 6. 主开发 Agent 遗漏的问题清单

1. 导航期间**我方 GPS 跟随 effect 活跃**未纳入 #5 归因（引用了代码但条件排除）。
2. 引擎**车标层**残留（截图 5 实证）与图层清理接口缺失（P1 只谈 surface/退出接口）。
3. `onDayNightChanged` 作纠正钩子、onStart 后补应用、`SettingsScreen.kt:139` 未实现承诺。
4. 车道**残留路径**（onGuideInfoUpdate 转向变化不清 lanes）与 **_bright/plain 三变体**语义证据。
5. professional setting **AUTO 从未禁用**的确切代码事实与正确接口名（其"设偏好"方向对但名字错）。
6. 视图层级（z-order）对双地图模型的反证；截图 1 夜间白底对全局日夜主因的反证；截图均 2D 对"3D"证据的反证。
7. 问题 5 在 BUG_TRACKER/HANDOFF/OPEN_QUESTIONS 无条目（文档遗漏）。
8. 被测 APK = 工作区代码的验证（我方已做 dex 字符串核验；对方仅声明基线）。
9. #1 机制 B 的内部逻辑漏洞（同列表驱动 fit 与 polyline）。
10. P1 修复的回调线程/重入崩溃风险。

---

## 7. 交接文档一致性问题清单（第一阶段发现，最终保留）

1. `docs/NAV_MAP_SCENE_2026-11-15.md` §1/§2 标题"已定性，已修"与真机不符；§1 根因只写重载错误，**遗漏视口时序竞争**（问题 1 主因）。
2. 同文 §3 与 `SettingsScreen.kt:139` 承诺"不按时段自动切换"，但代码未禁 AUTO、未监听 onDayNightChanged → 承诺未实现；文档把 BNAutoDayNightHelper 列为根因却未中和它。
3. `DECISIONS_AND_BOUNDARIES.md` §8.2 / NAV_MAP_SCENE §2 的 restore 描述不全：无路线/车标图层清理（C12 只提路线）、无事后验证/再应用、无 AUTO 复位；**车标层残留为文档未覆盖的新事实**。
4. B 方案描述低估 SDK 行为："add_map=false 自有地图保持"未写明 **SDK 引擎向可见地图绘制导航路线/车标/气泡并控制相机**（截图 2/4/5 实证）——问题 2/4/5 的共同根因，应作为已确认事实写入交接（双方报告对此内核一致）。
5. 问题 5 完全未入库跟踪；BUG_TRACKER §J 需新增条目。
6. 车道"_gray=非推荐"被表述为已验证结论（G0 单样本）；_bright/plain 变体语义未验证；C5/J.3 措辞应降级为启发式假设。
7. OPEN_QUESTIONS Q27"21:00 是否还会自动黑"已有真机答案（选白天仍黑）→ 应更新为确认未修；Q28 默认白天与用户当前期望冲突，需重新裁决。
8. HANDOFF §3.2"退出残留路线/首页快照"未验证项可据本轮真机升级为 ❌；PROJECT_STATUS.md 仍停 2.3.9（文档已自注，不构成误导但易误读）。
9. 与代码/git 一致、无需纠正：Git 基线、26 改动、RxJava 根因、红绿灯 B 方案、90 单测记载（本轮未重跑）。
10. 对方报告自身口径不一：§0"有依据待闭环" vs §2.2/§4.2"已确认"；应在其修订版中统一降级。

---

## 8. 最终建议与执行顺序

**可进入修复（证据充分）**：
- P0 补证（补充 hierarchy 快照、onDayNightChanged 观测、[CAM] 来源区分两项后执行）。
- P2 首屏适配（自校验微调）。
- P4 视觉项（矢量转向、合成车道图形、固定排序）。
- P1 中 `onNaviGuideEnd→stop()`（加主线程 post + 重入守卫）。

**需调整后进入**：
- P1 图层清理（路线/车标）与复位后再验证。
- P3 接口名更正 + AUTO 禁用 + onStart 补应用 + 回调纠正。
- P4 高亮规则改"SDK 推荐为真值、转向交叉校验"。
- P5 重设计：导航态相机所有权移交 SDK + 退出恢复；巡航去抖单独产品确认。

**需进一步调查（暂不动行为）**：
- D1 可见地图归属（hierarchy dump + [HOST] + 标识性写入实验）。
- #4 车道数据语境（P0-1 raw resName+action+转向同帧）。
- #5 来源判别（关跟随对照实验 + [CAM]）。
- #3 applied/覆盖点（P0-3 + 夜间不进导航对照）。
- #1 机制 A 真机闭环（[FIT] view= 对照）与备选排除。

**需产品裁决**：车道高亮规则与"下方统一黑"口径、巡航跟随去抖/免打扰、日夜默认值与巡航底图策略（Q28）、应用名称/图标（既有待办，不在本轮）。

**基线建议（沿用 HANDOFF）**：2.5.0 工作区先经用户确认提交或标实验分支，再作为修复与交叉验证的稳定基线；当前无 commit 不利于回归归因。

---

## 9. 验证限制与补证清单

### 9.1 仅静态分析、必须真机闭环的结论

- D1 共享引擎 vs 双地图归属（双方模型同未闭环）。
- #2 复位被拒 / 被覆盖 / 图层残留三者占比；onNaviGuideEnd 与用户退出路径在本轮的实际走向。
- #3 AUTO 覆盖发生点（onStart vs 定时器 tick）、comapi 通道有效性、professional 第二参数语义。
- #4 车道路口归属与 plain/_bright/_gray 语义；组合方向数据准确性。
- #5 双所有者竞争的实际触发条件（是否每次、真实/演示差异）。
- #1 机制 A 的 [FIT] view= 对照与备选排除。
- P1 兜底接口（stopNavi/forceQuitNaviWithoutDialog）与图层清理接口的真机效果；P3 setMapThemeMode 与引擎场景优先级。

### 9.2 补证清单（均可经现有 NavDiagActivity 单手机导出，无需 ADB；部分需 dev 新增日志）

1. `nav-trace.log` 一次完整导出：覆盖"算路首屏 + 切换路线 + 进入导航 + 导航中拖动/缩放 + 退出导航 + 返回首页"，含 [FIT]/[SCENE]/[GUIDE]/[HOST]/[MAP]/[NAVI]。
2. 新增 `[LANE] resName=[...] action=... turn=... distance=...` 同帧日志（P0-1）。
3. 新增 `[CAM] source=app-recenter/app-zoom/sdk/manual target=... zoom=...` 时序日志（P0-2，需区分写入来源）。
4. 日夜日志补 `applied` + `getCurrentMode()` + override `onDayNightChanged` 观测（P0-3）。
5. guide 生命周期日志补 parent 类型/children/移除结果 + **view hierarchy 快照**（P0-4，裁决 D1）。
6. 夜间对照：不进导航查看巡航/展开地图是否变黑（预判白底，截图 1 已支持）。
7. 导航中手动拖动回位时间记录（判别力弱，仅作辅助）。
8. 关跟随对照实验（dev 侧临时分支）：navActive 期间禁用我方跟随 effect，观察往复是否消失（裁决 #5 主因）。

### 9.3 审查过程限制声明

- 本轮无设备、无运行日志；未运行构建/单测（避免写入 build 产物）；90 单测记载未重跑。
- 字节码结论来自 9.0.2 api jar 的 javap/资源清单，属接口存在性与常量证据，**不等于运行时行为证据**。
- 截图目视判断（2D/3D、Marker 归属）存在解释余地，已在 D1 中保留第三种可能。
- 本报告不将任何一方模型当作修复唯一前提；P0 出口条件显式包含 D1 裁决。

---

## 附录 A：关键代码位置索引（当前工作区 = 被测 APK）

| 主题 | 位置 |
|---|---|
| fit 门控/一次性/旧视口 | `app/src/main/java/com/zouhu/speedlimit/ui/screen/MapScreen.kt:612-646`（margin 627-631、fittedRoute 641） |
| GPS 跟随 effect（导航中活跃） | MapScreen.kt:500-508 |
| 初始相机/zoom 过渡/resetKey | MapScreen.kt:461-472 / 477-492 / 513-535 |
| Polyline 移除 | MapScreen.kt:665-668 |
| 预览视口结构（status 行/地图 weight/卡片行） | `ui/nav/NavSearchScreen.kt:207-210 / 241-256 / 257-283` |
| guide 宿主 z-order / 常驻地图 fitRoute=false | `ui/screen/CruiseScreen.kt:155-170`（167 fitRoute=false） |
| MapLayerHost 500ms 轮询 | CruiseScreen.kt:375-386 |
| 退出路径（HUD/Back/onDispose） | CruiseScreen.kt:503 / 111-118 / 126-132 |
| 日夜设置 effect | CruiseScreen.kt:125 |
| stop()/restore/revision | `data/nav/BaiduNavSource.kt:489-517`（510 restore、511 revision） |
| onNaviGuideEnd 不销毁 | BaiduNavSource.kt:601-604 |
| 日夜应用时机（缺 onStart 后） | BaiduNavSource.kt:363-364 / 384 / 447-487 |
| 车道回调（仅 HIDE 清空/无原始日志） | BaiduNavSource.kt:555-561；转向更新不清 lanes 536-545 |
| 场景复位/常量 | `data/nav/MapSceneController.kt:29-31 / 51-55 / 63-70 / 76-90` |
| 车道启发式/方向插入顺序 | `data/nav/LaneDrawableMapper.kt:19 / 22-27` |
| 转向字形/车道字形/颜色规则 | `ui/nav/NavHud.kt:100 / 103-109 / 122 / 125 / 128-132 / 135-139` |
| 颜色值 | `ui/theme/Color.kt:53,56` |
| 设置日夜 UI 与承诺文案 | `ui/screen/SettingsScreen.kt:124-142`（139 承诺） |
| 设置持久化 | `data/settings/SettingsRepository.kt:91,107` |

## 附录 B：关键 SDK API（9.0.2 字节码核实）

| API | 签名/常量 | 核实状态 |
|---|---|---|
| MapStatusUpdateFactory.newLatLngBounds | (LatLngBounds,int,int) = 像素矩形适配，非 padding | 存在 |
| BNMapController.setDayNightMode | (int):boolean；MapStyleMode{0,1,2,3,4,5,...} | 存在 |
| BNMapController.setMap2DLook | (boolean) | 存在 |
| IBNProfessionalNaviSetting.setDayNightMode | (int,int)；DayNightMode{AUTO=1,DAY=2,NIGHT=3} | 存在（**偏好/AUTO 通道，App 未用**） |
| IBNProfessionalNaviSetting.setAutoScale / setFixedLevel(Enable) | (boolean,int)/(boolean)/(float) | 存在 |
| IBNaviListener.onDayNightChanged | (DayNightMode{DAY,NIGHT}) | 存在（**App 未 override**） |
| IBNRouteGuideManager.stopNavi / forceQuitNaviWithoutDialog | () | 存在（P1 兜底候选） |
| BNavLineItem | 仅 getResName()/getDrawable() | 存在（无结构化推荐） |
| BaiduMap.setMapThemeMode | (BMThemeMode{Default,Satellite,Dark,DarkSatellite}) | 存在 |
| DayNightModeManager | {MODE_DAY=1,MODE_NIGHT=2,MODE_AUTO=3}；getInstance/setDayNightMode/getCurrentMode/isDay/registerListener | 存在（全局层） |
| SunRiseDownTimeHelper | 日出日落自动 | 存在 |
| 对方引用 `setNaviDayAndNightMode` | — | **不存在**（仅 setNaviDayAndNightModeLinkMiniMap(boolean)） |
| 车道 res 三变体 | nsdk_ic_lane_* / *_bright / *_gray（含 straight_and_right、2cross_*、turn_left_90、around_* 等） | 资源清单实证 |

## 附录 C：审查过程产出物

- 第一阶段独立分析报告（对话内交付，2026-11-16）：五类问题分级结论 + 文档一致性清单 + 补证清单。
- 第二阶段交叉验证报告（对话内交付，2026-11-16）：D1–D7 分歧权衡、P0–P5 方案审查、对方遗漏清单、我方修正与保留。
- 本最终整合报告：`<workspace>\CROSS_REVIEW_REPORT.md`（仓库外，保持项目 Git 工作区不变）。

**报告结束。** 本报告忠实保留两阶段全部有价值的发现、证据、分歧与未决问题；未为形成统一结论而改变任何原有判断。修复执行权归主开发 Agent，须按 §8 顺序并经用户批准；D1 与 §9 补证闭环前，不得将任一地图归属模型当作修复的唯一前提。