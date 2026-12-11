# CROSS_REVIEW_REPORT_2026-11-17.md — Velora 本轮八类问题独立交叉审查结论（供主 Harness 最终定性与修改）

- 审查者：独立第二审查 Agent（只读审查，不实施修复）
- 日期：2026-11-17
- 审查对象：`SpeedLimitMeter/docs/ISSUES_2026-11-17_ANALYSIS.md`（主 Harness 首版分析）
- 代码基线：`798816b` = 2.8.0 / versionCode 31，工作区干净（仅主报告未跟踪）；被测 APK 构建 2026-11-16 22:20，与本轮截图（23:01、12:26、12:37）时间吻合 → **当前代码即被测代码**
- 边界：本审查未修改任何代码/配置/依赖/项目文件，未改变 Git 工作区，未运行构建/单测/设备。本文件保存在仓库外（`<workspace>\`），如需入库由用户决定。
- 分级口径：【确认】= 代码/字节码/截图/git 历史可直接证明；【较可能】= 多条证据支持但未运行时闭环；【待验证】= 证据不足，不得当作结论或修复前提。
- 使用方式：本文件是**审查结论与修改约束**，不是修复实现。主 Harness 据此做最终定性；凡标【待验证】者必须先补证再动行为；凡"需调整"者不得按首版原样实施。

---

## 0. 结论总览

| # | 问题 | 最终定性 | 对主报告态度 | 修复就绪度 |
|---|---|---|---|---|
| 1 | 退出后路线残留 + 单指不能拖 | 真实缺陷【确认】； pan 锁机制【较可能】 | 认可核心，补充图层 id 与统一机制 | 可修复（按 §1 调整） |
| 2 | 导航中单指不能拖 | 真实缺陷；A/B 机制【待验证】 | 认可框架与 SDK 核实 | 先日志门控，再分支 |
| 3 | 缺一键归中 + 首页小地图停留 | 纯功能缺口【确认】 | 完全认可 | 可修复（保持 zoom） |
| 4 | 驾驶态 UI 可读性 | 真实缺陷【确认】 | 认可测量与方向 | 可修复（补巡航胶囊/动态布局） |
| 5 | 车道组合方向糊连 | 真实缺陷【确认】 | 认可诊断方向 | **先修组合映射（安全级），再放大** |
| 6 | 导航中仍显备选路线 | 项目未配置【确认】 | 完全认可 | 可修复（真机验证副作用） |
| 7 | 原生导航红绿灯无灯态/倒计时 | 接口存在【确认】；数据交付【待验证】 | **部分认可**（见分歧 D1） | 先补交付证据，再开开关 |
| 8 | 跨城搜索回归 | 真实回归【确认】；失败点【较可能】 | **部分认可**（见分歧 D2/D3） | 按 §8 调整方向后修复 |

上一轮已落地且本轮核实有效的修复（不得回退）：stop() 主线程 marshal + `stopping` 重入守卫；`onNaviGuideEnd → stop()`；`onDayNightChanged` 纠正钩子；导航期停用我方相机写入（follow effect 含 `navActive` 门控）；fit 改为尺寸键控独立 effect。

---

## 1. 问题 1：退出后路线残留 + 单指不能拖

**定性**：真实缺陷【确认】。

**证据**：
- `BaiduNavSource.stop()`（:542-596）已含 pre-destroy / post-destroy / 600ms verify 三次 `restoreCruiseScene`，但 `MapSceneController.restoreCruiseScene`（:86-102）只做 `setCarLogoVisible(false)` / `showCarResultLayer(false)` / `setMap2DLook(true)` / `setDayNightMode(MAP_DAY=2)`。**无路线层清理、无图层模式复位**。
- 我方 Polyline 在 route 清空时 `remove()`（MapScreen.kt:786-789）→ 截图 1 的线与对比气泡必为**引擎层残留**。
- 字节码：`BNMapController.getLayerMode()/setLayerMode(int)/clearLayer(int)/showLayer(int,boolean)` 存在；`MapParams.Const.LayerMode{BROWSE_MAP=0, ROUTE_GUIDE=3}`；`LayerType{ROUTE=10, ROUTE_SPEC=13, POPUP=11}`。
- 截图 1：MapChrome 在屏（navActive=false）、底图已浅色（调色板复位本次生效）、路线残段+气泡仍在、单指不能拖。

**对主报告的补充/修正**：
1. 气泡未必在 ROUTE=10 层；`ROUTE_SPEC=13` / `POPUP=11` 是候选。**只 `showLayer(10,false)` 可能留下气泡**。应 `setLayerMode(MAP_LAYER_MODE_BROWSE_MAP=0)` 为主（整体退出引导叠层），辅以 `showLayer(10,false)`（可逆），并以 `getLayerMode()` 日志验收"退出后=0"。
2. **统一机制假设【较可能】**：退出后与导航中（问题 2）的 pan 锁可能同因——引擎停在 ROUTE_GUIDE 模式忽略平移（与我方 UiSettings 无关）。若成立，本项修复会同时恢复退出后拖动；请用一次真机同时验收两现象。
3. `MapSceneController` 注释"the route itself is dropped by onDestroy"与截图直接矛盾，**属误导注释，必须更正**，避免后续 Agent 再信。

**修改约束**：清理调用包 runCatching + 打点；pre-destroy（引擎存活时）与 post-destroy 各试一次（onDestroy 后 controller 可能失效）；不动 UI 与导航启动链路。
**验收**：退出后 1 秒内路线/气泡/车标消失、`getLayerMode()=0`、单指可拖；首页角落同步；连续进出 3 次二次进入仍正常。

## 2. 问题 2：导航中单指滑动

**定性**：真实缺陷；机制【待验证】（A 开关被置回 / B 引擎忽略平移）。

**证据**：
- 我方导航期 `interactive=true`（=mapSettled），且 DOWN 双重强开 scroll/zoom/rotate（父容器 `dispatchTouchEvent` + `setOnMapTouchListener`，MapScreen.kt:656-676,703-709），`[GESTURE] down scrollWas=?` 日志已存在（2s 节流）但**从未真机导出**。
- 字节码核实：navi api+runtime jar 对 `ScrollGestures` **0 引用**；`BNMapController.handleSingleTouch(Object)/handleDoubleTouch(Object)` 存在；**未发现公开"允许平移"开关**。→ 主报告 SDK 能力判断成立。
- 补充候选：`BNMapController.setNaviMapMode(int)` 存在但语义未文档化（无 NaviMapMode 常量类）→ 列**探测候选**，不得断言"无开关"或擅自调用。

**修改约束**：先取一条 `[GESTURE]` 日志再选分支。A → MOVE 也断言；B → 程序化平移（DOWN 记起点、MOVE 用 Projection 换算 setMapStatus），**仅导航态启用**、挂 AndroidView 触摸回调（INV-4：不加 Compose 消费触摸的遮罩）、并需"引擎自平移即退让"判定（该判定本身依赖 `[CAM]`/手势日志，成本勿低估）。若问题 1 的 setLayerMode(0) 假设成立，导航期 pan 锁是否为 GUIDE 模式固有行为仍需单独日志确认，不得顺带宣告已修。
**验收**：导航中单指可拖且可保持（或按产品规则自动回正）；双指缩放不受影响；巡航手势不变。

## 3. 问题 3：一键归中 + 首页小地图归中

**定性**：纯功能缺口【确认】，与 SDK 无关。

**证据**：MapChrome 仅 收起/演示/搜索/设置（MapScreen.kt:828-868）；首页与地图页同一 TextureMapView（MapTransitionLayer 仅缩放/位移）；follow effect 仅在经纬度变化且 `follow && !navActive && !fitRoute && !preview` 触发（MapScreen.kt:530-545）→ 手动拖走后位置不变不回来；收起（mapExpanded=false）无相机动作（CruiseScreen.kt:140-147,197）。

**修改约束**：recenterKey 贯通 MapLayer；按钮点击 +1、收起时 +1；**必须 `newLatLngZoom(当前位置, 当前zoom)` 保持 zoom**（保护已冻结的 zoom 连续项）；归中为一次性动作，不引入持续跟随（follow 死区逻辑会在下次 GPS 移动自然恢复）。
**验收**：浏览后点归中回到车；收起后首页小地图在车位置且 zoom 连续不跳；导航态不受影响。

## 4. 问题 4：驾驶态 UI 可读性

**定性**：真实缺陷【确认】（设计+实现参数）。

**证据（核实主报告测量全部属实）**：转向图标 46dp/描边0.155、距离 34sp/路名 13sp、车道盒 38×44/图标 26dp/描边0.16、速度 26sp+"KM/H" 8sp、ETA 15/11sp、总览/退出 12sp+内边距12×6（<48dp 点击区）、顶栏 42dp（NavHud.kt:146-180,220-262,290-323,411-412）。

**修改约束**：分级放大方向认可（转向 56dp/40sp/15sp；速度 34sp/10sp；ETA 19/13sp；按钮 14sp+≥44dp 高/≥72dp 宽；对比度提升）。**补充**：
1. 历史反馈点名的**巡航主页红绿灯胶囊**（非紧凑灯点 12dp、倒计时 14sp，TrafficLightCapsule.kt:168,195）未入主报告表 → 一并纳入尺寸评审。
2. 车道行固定 `top=126dp`（NavHud:365）在转向卡放大后需改动态布局或同行右置；>5 车道横向滚动备选保留。
3. 放大后顶部占用约 160dp，需在 1080×2340 验收地图剩余面积与遮挡。
**验收**：驾驶模拟距离下 2 秒内可辨转向/距离/速度/ETA；按钮点击区≥44dp；不遮挡关键地图区域。

## 5. 问题 5：车道组合方向糊连（含安全级遗漏）

**定性**：真实缺陷【确认】。

**证据与机理修正**：`forkPath`（NavHud.kt:117-143）主干恒为**带上箭头的直行杆**（trunk=0.36/0.64），分支自 `(trunk,0.74)` 出发 → **junction 处间隙≈0**，向上才拉开至 ~0.34w；描边 0.16w≈4.2dp（26dp 盒）→ 下半段两条粗线黏连。主报告"间距约10dp"描述的是最大间隙，**黏连主因是 junction 附近间隙小于描边宽**。其"加盒 46×54 + 图标 32dp + 描边降 0.125 + 拉间距 + 45° 分叉 + 最小间隙≥6dp"方向正确，非单纯放大/加粗。

**安全级遗漏（主报告未提，必须先修）**：
- NavHud.kt:174 `left && right && !straight -> forkPath(toRight=true)`：把**左转+右转车道画成"直行+右转"**（错误方向）。
- NavHud.kt:175 `else -> maneuverPath(STRAIGHT)`：把其余组合（左+右+直、掉头+左、掉头+直等）**一律画成直行**（丢方向）。
- 约束：**先修组合映射，再做尺寸/描边调整**。否则放大后更清晰地显示错误方向，误导驾驶。映射方向：左+右=无直行主干的双分叉；含直行三向=主干+左右双分支；含掉头组合需独立图形或降级为明确多 glyph（不得静默丢方向）；单方向维持现矢量。
**验收**：各组合方向与 `LaneDrawableMapper` 解析集合一一对应（单测覆盖映射表）；26→32dp 下组合图形最小间隙≥6dp、2 秒可辨；推荐高亮规则沿用上一轮裁决（_bright 为真值、plain 中性、_gray 置灰、转向仅交叉校验）。

## 6. 问题 6：导航中仍显备选路线

**定性**：项目未配置【确认】，非 SDK 限制。

**证据**：字节码 `BNRouteGuider.setIsOnlyDisplayMainRoute(boolean):boolean` 存在；全仓 0 调用；init `setMultiRouteEnable(true)`（BaiduNavSource:191）；原生引导默认展示备选+对比气泡（截图 2/3 实证）。

**修改约束**：onStart 成功后调用 `setIsOnlyDisplayMainRoute(true)` + 打点返回值；stop 时置回 false。**必须真机验证**：不显示备选后，绕行/更优路线推荐气泡与偏航重规划是否仍可达（该开关可能一并抑制）；若抑制且产品需要推荐，则改用仅隐藏备选线/气泡的更细粒度开关（如有）或产品裁决。
**验收**：正式导航仅主路线+主气泡策略符合产品裁决；偏航重规划正常。

## 7. 问题 7：原生导航红绿灯灯态/倒计时（重点）

**两条数据链严格区分（不得互证）**：
- **百度原生导航**：`IBNRouteGuideManager.TrafficLightListener.onTrafficLightUpdate(ArrayList<BNTrafficLight>)`（navi 会话/AK）。字段核实：`BNTrafficLight{getX,getY,getDetailList}`；`BNLightData{getColor,getCountdownTime,getDirection,isMainFlow,getBlinkPeriod,isBlinkShowCountDown,getBlinkText}`。
- **Velora 独立红绿灯服务**：`LampDynamicClient`（static_lamp_search + dynamic_lamp_search，horizon AK）驱动**巡航**胶囊。与导航地图渲染无关。

**定性分层**：
- 接口与字段存在【确认】（字节码）。
- `IBNProfessionalNaviSetting.setMapTrafficLightEnable(boolean)` 存在、全仓 0 调用【确认】。
- listener 已接线（BaiduNavSource:717-735，取 first light 的 mainFlow detail，countdown>0 才用）【确认】。
- **"数据已经拿到"不成立为【确认】**（分歧 D1）：接线≠交付。截图 2 在路口前 ~289m 引擎已画红绿灯标记而**我方导航胶囊未出现** → 该距离下 listener 交付无证据；G0 记录模拟导航不给逐灯；真机交付从未有日志。→ 数据交付【待验证】，可能受**路段覆盖/服务授权/距离**限制（主报告未讨论，类比巡航 lamp provisioning 教训）。
- "地图不画灯态/倒计时因开关未开"【较可能】；"开了开关是否自绘倒计时"【待验证】（开关可能只控灯组图标）。
- 引擎自绘红绿灯标记 ≠ 数据接口已交付（用户点名风险，主报告表述踩线）。

**修改约束（证据先行）**：
1. 先补 `[NAVI] onTrafficLightUpdate n=? color=? countdown=? dir=?` 日志，真机一轮确认交付与覆盖/授权；若交付为空 → 先查授权/覆盖，**开开关也变不出数据**。
2. 交付确认后 onStart 后 `setMapTrafficLightEnable(true)` + 打点，真机看渲染范围（图标/灯态/倒计时）。
3. 若 SDK 只画灯不画倒计时：保留我方胶囊（现状）或地图贴片（`getX/getY` 投影可行，但遮挡/成本单独评审）——二选一由产品裁决。
**验收**：设白天/夜间不影响本项；导航近路口时地图或胶囊至少一处显示灯态+倒计时，且数据来源日志可追溯（原生 vs 独立服务不混淆）。

## 8. 问题 8：跨城搜索回归（重点）

**定性**：真实回归【确认】；具体失败点【较可能】。

**证据**：
- 现链路（NavSearchScreen.kt:207-291）：`searchNearby`(center=当前, 5km 软半径未开 radiusLimit, 距离升序, 20/页) → **非空即 publish 终止** → `searchInCity`(当前城市, cityLimit(false), 20/页) → 非空即终止 → `requestSuggestion`(city=当前 ifBlank 全国, **citylimit(false)**)。seq 令牌防竞态✔。
- **关键反证（git 历史直证）**：`git show 0469507:.../NavSearchScreen.kt` 旧版**主检索** suggestion 参数与现第 3 段**完全相同**（`.city(requestedCity.ifBlank{"全国"}).citylimit(false)`），且用户历史确认该形态跨城可用 → **全国能力仍在 fallback 参数中，并未从结构上丢失**。
- 因此回归机制 = **可达性**：首段 nearby 对跨城关键词返回**本地模糊噪声**（"北京西站"→南京"北京西路"沿线 POI；"上海外滩"→"上海路"相关）即终止，永远到不了具备全国能力的后段；次段本地噪声同理。主报告只列次段噪声，**漏首段这一更可能终止点**。
- 三输入推演：本地"新街口"✔；"上海外滩"→首段本地噪声终止→只见本地列表；裸"外滩"→更差。与"外地一个都搜不到"吻合。

**对主报告修复方向的否决/调整（分歧 D2/D3）**：
- fix#1"第 3 段 city 改全国"**单独无效**：不改变"1/2 段非空即终止"，全国段仍不可达。
- fix#2/#4 城市识别只覆盖**带城市前缀**输入（"上海外滩"），裸外地名（"外滩"/"西站"）仍坏；可作增强，不可作唯一路径。
- fix#3 附近/全国 chip 可接受但把负担交给用户，非默认修复。
- **推荐方向（同时保留两种能力，不回退旧逻辑）**：
  - 方案 A（首选）：**并发始终发起 suggestion（citylimit(false)）**，与 nearby/city 结果**合并去重**（uid 键），排序=相关度优先+距离次之；seq 守卫防旧覆盖；首屏仍可距离升序展示附近命中（保留小地点体验）。
  - 方案 B：对 1/2 段结果加**相关性门控**（结果名称含 query 核心词 / 城市意图匹配才允许终止），不相关则继续后段；门控规则需单测。
  - 城市识别（query 含异地城市名 → 直接 searchInCity(该城市)）作为增强分支叠加。
- 闭环证据：一次 `[SEARCH] nearby/city/suggestion n=` 日志（搜"上海外滩"与裸"外滩"）区分噪声终止 vs 补全被带偏；打点已存在。
**验收**：南京定位下"新街口"附近小地点首屏距离升序✔；"上海外滩"/"外滩"/"北京西站"均能命中异地目标✔；快速输入无旧结果覆盖✔；无 GPS 时仍可全国搜✔。

---

## 9. 双方分歧清单（保留，待证据裁决）

| # | 主报告 | 本审查 | 依据 | 裁决手段 |
|---|---|---|---|---|
| D1 | #7"数据是有的，而且我们已经拿到"【确认】 | 接口存在【确认】；交付【待验证】 | 接线≠交付；截图 2 引擎有标记而我方胶囊缺席；G0 模拟不给逐灯 | [NAVI] TL 交付日志 + 授权/覆盖核对 |
| D2 | #8"结构上丢了全国路径"【确认】 | 全国能力仍在 fallback 参数；回归=本地噪声提前终止【较可能】 | git show 0469507 旧参数=现第 3 段且历史跨城可用；非空即终止代码直证 | [SEARCH] 日志 |
| D3 | #8 最小修复=第 3 段 city 改全国 | 单独无效；需合并或相关性门控 | 终止条件代码直证 | 方案 A/B 真机对照 |
| D4 | #5 糊连因"间距约10dp" | junction 处间隙≈0 才是黏连主因 | forkPath 几何 :117-143 | 图形单测/真机目视 |
| D5 | #1 优先 showLayer(10,false) | 10 可能不含气泡；setLayerMode(0) 为主+日志验收 | LayerType 13/11 存在 | getLayerMode 日志+真机 |

D4/D5 为精确化补充；D1–D3 为实质分歧。**双方一致处也不等于已验证**（见 §10）。

## 10. 待验证清单（不得当作修复前提）

1. 引擎图层模式 ↔ 平移锁因果（问题 1/2 统一假设）：`getLayerMode()` 退出前后值 + 拖动对照。
2. `[GESTURE] down scrollWas=?`：A/B 分支裁决。
3. 原生 TL listener 真机交付、覆盖/授权/距离限制。
4. `setMapTrafficLightEnable(true)` 的渲染范围（图标 vs 灯态+倒计时）。
5. `setIsOnlyDisplayMainRoute(true)` 对绕行/更优推荐气泡与偏航重规划的副作用。
6. 搜索噪声终止点（首段 vs 次段 vs 补全被带偏）。
7. `setNaviMapMode(int)` 语义（探测候选，未文档化）。
8. 问题 1 清理后 pan 是否恢复（验证统一假设）。

## 11. 遗漏与副作用风险（主报告未覆盖）

1. **车道组合方向语义错误（NavHud:174/175）——安全级，先修再放大**。
2. 巡航主页红绿灯胶囊可读性（历史反馈点名）未入尺寸表。
3. 气泡图层 id（13/11）可能漏清。
4. #7 覆盖/授权限制未讨论；"引擎画了图标≠数据已交付"。
5. #8 首段噪声终止漏列；fix#1 单独无效。
6. 程序化平移双倍位移与"退让"判定成本；INV-4 触摸敏感区。
7. 归中改 zoom 会破坏 zoom 连续保护项；车道行固定 126dp 重叠风险。
8. 合并搜索需 seq 守卫；相关性门控需单测防误杀本地结果。
9. MapSceneController 误导注释（"route dropped by onDestroy"）需更正。
10. only-main-route 可能抑制推荐气泡（主报告已自注，保留为验收项）。

## 12. 建议执行顺序与保护项

顺序：P0 日志补强（[GESTURE]/[SEARCH]/[NAVI]-TL/getLayerMode）→ 问题 1 清理（含图层模式）→ 问题 6/7 开关批（7 以交付证据为前提）→ 问题 3 归中 → 问题 4/5（**映射先行**）→ 问题 8 合并搜索。各项独立可回滚、逐项真机验收。

保护项（不得破坏）：巡航红绿灯 static+dynamic 链路与多方向 UI；电子眼/区间/限速与 800m 门控、无电子眼不标红；导航启动链路（RxJava 依赖、崩溃捕获、stop 线程/重入守卫）；巡航主页视觉与 120fps 过渡、zoom 连续、已确认的小地图持续跟随口径；上一轮已落地修复（§0 列表）。

产品裁决项：车道高亮口径（沿用上一轮：_bright 真值/plain 中性/_gray 置灰/转向仅交叉校验）；导航期手动拖动后是否自动回正及延时；红绿灯倒计时呈现位置（胶囊 vs 地图贴片）；附近/全国 chip 是否需要。

---

## 附录：关键证据索引

- 代码：MapSceneController.kt:86-102（restore 内容）、:21-23（误导注释）；BaiduNavSource.kt:542-596（stop）、:699-706（onNaviGuideEnd→stop）、:708-714（onDayNightChanged）、:717-735（TL listener）、:191（multiRouteEnable）；MapScreen.kt:530-545（follow 门控）、:656-676/:703-709（手势强开+日志）、:786-789（Polyline 移除）、:828-868（MapChrome 控件）；CruiseScreen.kt:140-147/:197（收起无相机动作）；NavHud.kt:117-143（forkPath）、:170-176（组合映射）、:146-180/:220-262/:290-323/:411-412（尺寸）、:365（车道行 126dp）；TrafficLightCapsule.kt:168/:195（巡航胶囊尺寸）；NavSearchScreen.kt:207-291（三段式+终止条件+参数）。
- 字节码（9.0.2 api jar，javap 核实）：BNMapController layer/touch API；LayerMode/LayerType 常量；BNRouteGuider.setIsOnlyDisplayMainRoute；IBNProfessionalNaviSetting.setMapTrafficLightEnable；BNTrafficLight/BNLightData 字段；navi jar 0 处 ScrollGestures 引用；setNaviMapMode 存在但无常量类。
- git 历史：`git show 0469507:app/src/main/java/com/zouhu/speedlimit/ui/nav/NavSearchScreen.kt`（旧主检索参数=现第 3 段）。
- 截图：1=退出后残留+浅色+不能拖；2/3=导航中引擎备选气泡/红绿灯标记/车标、我方 TL 胶囊缺席。

**报告结束。** 本文件仅含审查结论与修改约束；未实施任何修复。主 Harness 请就 D1–D3 给出回应或补证，再进入最终定性与修改。