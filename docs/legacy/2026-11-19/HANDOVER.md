# HANDOVER.md — 前端 UI 重建与性能优化 · 正式交接记录

- 项目：SpeedLimitMeter（品牌 Velora），包名 `com.zouhu.speedlimit`
- 项目根：`<workspace>`
- 本轮范围：**仅前端主页 UI 重建 + 过渡性能优化**。`backend/`、定位/前台服务/权限/Provider 逻辑**一律未改动**。
- 交接方向：本轮前端工作结束，交还给原开发 Agent 继续后端与新功能迭代。
- 文档日期：2026-11-12

> **证据 basis（重要）**：本目录**不是 git 仓库**（`git rev-parse` 返回 not a repository），因此无 git diff 可用。
> 本文所有结论依据：① 文件修改时间（mtime）；② 最终源码逐行阅读；③ `build/build.log`、`build/test.log`、
> `app/build/test-results/testDebugUnitTest/*.xml` 的可验证运行结果；④ 浏览器 canvas 像素回读（几何验证）；
> ⑤ 用户真机截图/反馈。凡未实机验证之处均明确标注，不做臆测。

---

## 1. 本轮工作概述

接手时主页存在三类缺陷：地图缩略图沉浸式模糊错误（硬边矩形、焦点被糊）、主页⇄地图过渡帧率不足（~60fps）、
以及设计师无法复现原型效果。本轮按"只改前端、保护已认可设计"的边界完成：

1. 产出设计师可双击运行的完整参考实现 `prototype/velora-ui-handoff.html`（含正确过渡/模糊技法与 Compose 映射）。
2. 修复地图沉浸式模糊的蒙版几何（单对角 → 双蒙版并集）。
3. 修复地图缩略图"硬边矩形"：最终方案为**地图层内 DstOut 边缘擦除**（叠加式融入层在实机失效，已废弃删除）。
4. 请求屏幕最高刷新率（`preferredRefreshRate`），支撑 120fps 过渡。
5. 过渡性能优化：模糊克隆降分辨率渲染 + settled 后跳过，消除静态图加载后的掉帧。

用户真机确认：主页沉浸式融入"确实好了"；120fps 稳态达成（首帧有一次预热掉帧，用户已接受）。
**最后一项 1/4 分辨率模糊性能修复已构建+单测通过，尚待用户真机复测帧率。**

---

## 2. 已完成的修改清单（仅本轮归属）

mtime 界定：本轮代码改动集中在 **2026-11-11 22:09 → 2026-11-12 08:30**。
此前 11-11 09:09–17:42 的一批 mtime（BeepPlayer/CameraCapsule/LimitSign/StatusBadge/CruiseService/MapImageCache/
BaiduHorizon*/AppGraph/MergedBaiduProvider/CruiseViewModel/SettingsButton/SettingsRepository/SettingsScreen/
Color.kt/SpeedGauge.kt/各测试 等）属**先前开发者**，本轮**只读未改**，不计入本轮成果。

| 文件 | mtime | 修改内容 | 解决的问题 / 效果 |
|---|---|---|---|
| `app/src/main/java/com/zouhu/speedlimit/ui/MainActivity.kt` | 11-11 22:09 | 新增 `requestHighRefreshRate()`（L83）并在 `onCreate` 调用（L76）：`preferredRefreshRate = 面板最高刷新率(>60)` | 过渡不再被锁 60Hz；纯窗口/UI hint，服务/权限逻辑未动 |
| `app/src/main/java/com/zouhu/speedlimit/ui/screen/CruiseScreen.kt` | 11-12 08:19 | `MapTransitionLayer`（L146）：单一缩放盒 + `CompositingStrategy.Offscreen` + `drawWithContent` 内 **DstOut 擦除左/下边缘 alpha**（L166–191，强度随 `1-p`）；删除 `MapFade` 叠加层调用与 import | 硬边矩形根除；擦除与地图同层，不可能错序/错位 |
| `app/src/main/java/com/zouhu/speedlimit/ui/component/MapBackdrop.kt` | 11-12 08:20 | **删除 `MapFade` composable** 及无用 import；装饰地图 `MapBackdrop`（L29）保持不变 | 移除实机失效的叠加融入层，避免误用 |
| `app/src/main/java/com/zouhu/speedlimit/ui/screen/MapScreen.kt` | 11-12 08:30 | `MapLayer`（L68）：模糊克隆=双蒙版并集（to-top-right ∪ to-right）；**`fillMaxSize(0.25f)` + `graphicsLayer scale×4` + `blur(1.75dp)`**（≡7dp 观感）；**`if (!showStatic)` 门控**（L124） | 修正焦点被糊/左上不糊；RenderEffect 开销约降 16×；settled 后不跑模糊 → 静态图加载后不再掉帧 |

新增产物（非代码）：

| 产物 | mtime | 说明 |
|---|---|---|
| `prototype/velora-ui-handoff.html` | 11-11 16:39 | 设计师参考实现：认可视觉 + 正确共享元素过渡 + 三层蒙版模糊 + 效果滑杆 + Compose 映射 |
| `dist/Velora-preview-debug.apk` | 11-12 08:30 | 含全部本轮修复的 debug 包（9.92 MB） |
| `dist/Velora-frontend-fix.zip` | 11-12 08:31 | APK + 上述 4 个源文件（按工程相对路径），**不含 backend/.env/AK**（9.43 MB） |
| `HANDOVER.md` | 本文 | 正式交接记录 |

**已废弃的中间方案（勿复活）**：① 单条对角 DstIn 蒙版（焦点全糊、左上不糊）；② 缩放盒内/屏幕空间 `MapFade` 颜色叠加层（实机留硬边，已删除）。

---

## 3. 关键文件及其作用

- `ui/screen/CruiseScreen.kt` — 主页编排：`mapExpanded/mapSettled/showSettings` 状态、单一 `Animatable progress`、
  `MapTransitionLayer`（缩放+边缘擦除）、`CruiseLayer`（仪表/车道/电子眼 + 点地图进入）、`MapChromeHost`、`SettingsHost`。
- `ui/screen/MapScreen.kt` — `MapLayer`（清晰 Crossfade + 静态图预取/缓存 + 双蒙版降分辨率模糊克隆）、`MapChrome`（展开态 UI）。
- `ui/component/MapBackdrop.kt` — 装饰矢量地图（400×800 slice 坐标），无 AK/无定位时的底图。
- `ui/MainActivity.kt` — 宿主 Activity；权限/前台服务启动（未改）+ 本轮新增高刷请求。
- `ui/component/SpeedGauge.kt`、`ui/theme/Color.kt` — **先前开发者成果，本轮保留未改**：表盘弧 45°/270°（缺口朝右）、Apple 系统色随主题。
- `prototype/velora-ui-handoff.html` — 视觉/技法权威参考。**`prototype/cruise-ui.html` 与根 `HANDOFF.md` 已过期**（指向旧设计），勿用。

---

## 4. 当前项目运行状态（可验证）

- 构建：`build.ps1` → `assembleDebug` **BUILD SUCCESSFUL**；`compileDebugKotlin`、`packageDebug` 均实际执行（非 UP-TO-DATE），APK 确含本轮代码（`build/build.log` L39/L46/L58）。
- 单测：`test.ps1` → `testDebugUnitTest` **BUILD SUCCESSFUL**；汇总 **tests=49, skipped=2, failures=0, errors=0**。
  2 个 skipped 为联网_live 测试：`BaiduHorizonLiveTest`、`BaiduHorizonProviderLiveTest`（需网络/AK，非回归）。
- 几何验证（浏览器 canvas 像素回读，复刻同一渐变/DstOut 数学）：左/左下/下中/右下边缘合成后 = 页面背景 `[242,242,247]`、
  边缘 alpha≈0；焦点与地图内部 alpha=255 保持清晰。旧对角方案右下 `[233,233,238]`≠背景（即原硬边）。
- 真机（用户反馈）：主页融入已认可；120fps 稳态达成（首帧预热掉帧已接受）。**1/4 分辨率模糊修复后的帧率待真机复测。**
- 环境矩阵（`app/build.gradle`）：compileSdk 34 / minSdk 26 / targetSdk 34 / Compose BOM 2024.06.00。
  JDK17 `<workspace>\.tools\jdk17\...`；SDK `<home>\AppData\Local\Android\Sdk`。

---

## 5. 前端架构与关键实现说明（保护重点）

1. **共享元素过渡**：同一个地图盒经 `graphicsLayer{ scaleX/scaleY; transformOrigin }` 在角落缩略图(0.38)⇄全屏(1) 间缩放；
   横屏用 `translationX`。所有逐帧读取都在 `graphicsLayer`/draw lambda 内（draw-phase），**不触发逐帧重组**。单一 `Animatable progress` 为唯一帧时钟。
2. **边缘融入（硬边修复的最终方案）**：在地图**自身离屏层**内（`compositingStrategy = CompositingStrategy.Offscreen`）用
   `BlendMode.DstOut` 把左边缘+整条下边缘 alpha 擦透明，页面背景透出。强度 = `1-p`，展开后自动消失。
   ** invariant：不得改回叠加层、不得把 Offscreen 改 Auto、不得删除该 drawWithContent。**
3. **沉浸式模糊**：清晰层 + 两个"同一张地图"的模糊克隆，蒙版并集 = `to-top-right`(底左糊→右上清) ∪ `to-right`(左缘糊→右清)，
   用 `DstIn` 各自裁剪后叠加。**不得合并为单对角蒙版**（会糊焦点、左上不糊）。
4. **模糊性能**：克隆以 `fillMaxSize(0.25f)` 布局 + `scale×4`(origin 左上) 放大，`blur(1.75dp)`≡7dp 观感；`if (!showStatic)` 门控。
5. **静态图**：展开时预取（`loadStatic`），settled 后才显示（`showStatic=mapSettled`），`Crossfade 280ms`，`MapImageCache` 缓存；需 directAk+GPS fix，否则装饰底图。
6. **高刷**：`MainActivity.requestHighRefreshRate()` 设 `preferredRefreshRate`。

**设计红线（已认可，不得改）**：无"限速未知"文案；地图入口=点地图区域（非按钮）；区间平均不得缩小/移动表盘；
表盘弧 45°/270° 缺口朝右；车道仅方向；只给当前限速；Apple 系统色随主题；无框无阴影；文字极克制。

---

## 6. FPS 性能优化说明

- 症状：开/关过渡 ~60fps；百度 1024² 静态图进树后更差。
- 根因：两层模糊克隆每帧在**全分辨率**(1080×2340)跑 `RenderEffect` 高斯模糊；叠加大位图超出 120Hz GPU 预算。
- 修复：① 克隆降为 ¼ 分辨率渲染再 ×4 放大（模糊低频，观感不变，RenderEffect ≈16× cheaper）；② `!showStatic` 门控，settled 后完全不跑模糊。
- 配套：高刷请求（§5.6）；过渡仅 graphicsLayer（无逐帧重组/relayout）。
- 状态：构建+单测通过；**真机帧率复测待用户确认**。若仍掉帧，下一处可压的是离屏擦除缓冲（当前全屏幕 Offscreen）。

---

## 7. 已知问题与注意事项

1. **无 git**：建议接手后先 `git init` + 提交/打 tag 固化当前前端基线，再开发（本轮未做，属建议）。
2. **API<31 无模糊**：`Modifier.blur` 在 Android 12 以下为 no-op（minSdk 26）；边缘擦除仍生效，仅缺模糊雾感。属已知限制。
3. **高刷为 hint**：`preferredRefreshRate` 需设备开启高刷/平滑显示才生效；首帧有一次 RenderEffect 预热掉帧（用户已接受）。
4. **1/4 分辨率模糊修复未实机复测**；横屏过渡逻辑已核但未实机验证。
5. **过期参考**：`prototype/cruise-ui.html`、根 `HANDOFF.md` 指向旧设计；权威参考为 `prototype/velora-ui-handoff.html`。
6. **静态图依赖** directAk+GPS fix；无则装饰底图（正常降级，非 bug）。
7. **2 个 live 单测 skipped**（联网/AK），非回归。
8. **密钥安全**：`backend/.env`(BAIDU_AK/GATEWAY_TOKEN) 不得提交/上传/发布；本轮 APK/zip 不含 AK；建议轮换 AK 并收紧服务器 IP 白名单。

---

## 8. 下一位 Agent 的开发约束与建议

**保护本轮前端成果（强制）**
- 以**当前代码为基线**继续开发；**不得随意重构、覆盖、回退或修改**已完成的前端实现（§2 四文件 + §5  invariant + 设计红线）。
- 后端/新功能优先通过**新增接口、服务层、必要数据适配**实现，避免触碰现有 UI/交互/性能路径。
- 确需改前端：**先分析影响范围，修改前说明原因与方案**（并获确认），不得擅自改变现有设计。
- 勿复活已废弃方案（单对角蒙版、`MapFade` 叠加层）；勿破坏 Offscreen/DstOut、¼ 分辨率模糊、`!showStatic` 门控、高刷请求。
- 视觉/技法以 `prototype/velora-ui-handoff.html` 为准；忽略 `cruise-ui.html`。
- 改动后跑 `build.ps1` + `test.ps1`，保持 49 项单测绿（2 live skipped 除外）。
- 不提交/发布 `backend/.env` 或任何 AK；不分发含密钥的包。
- 建议先 git 基线化（§7.1），便于后续 diff 与回滚保护。

**交接方式（给用户）**
- 将项目根 `<workspace>` 连同本 `HANDOVER.md` 交给原开发 Agent；便携基线可用 `dist/Velora-frontend-fix.zip`（APK+4 源文件，无密钥）。
- 让接手者先读 §5（架构/invariant）、§7（已知问题）、§8（约束），再动后端。