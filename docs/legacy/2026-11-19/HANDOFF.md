# HANDOFF.md — Velora (SpeedLimitMeter) 总交接报告

> **2026-11-16 08:27 对账版**。证据来源：`git log`（main，25 commits，HEAD `0469507`）、`git status`（对本轮文档对账后共 26 个文件改动：21 modified + 5 untracked；其中 6 份是本轮文档，20 份是 2.5.0 代码/图标/专项文档）、当前源码、`docs/`、2.3.8/2.3.9 真机日志与 2.4.x/2.5.0 专项记录。
> 原则：**改过代码 ≠ 已验证；工作区有改动 ≠ 已进入主分支；未提交的 2.5.0 不当作 main 已完成。**
> 配套：`BUG_TRACKER.md` / `PRODUCT_REQUIREMENTS.md` / `DECISIONS_AND_BOUNDARIES.md` / `DEVELOPMENT_HISTORY.md` / `OPEN_QUESTIONS.md`。

## 0. 一句话现状

Velora 是独立 Android GPS 限速巡航测速仪（Kotlin + Compose，`com.zouhu.speedlimit`，品牌占位名 Velora）。巡航主页视觉已冻结；**红绿灯在 2.3.8 已能显示三色和倒计时（用户真机确认）**；2.3.9 修了倒计时时间基准和胶囊出现时机，但**未真机复验**；导航闪退根因已在 2.4.1 定位并修复（缺 RxJava 1.x），2.4.1 真机已能进入导航；2.5.0 又修了路线 fit、退出导航后的地图场景、导航日夜，但**2.5.0 代码全部未提交、三项地图修复均未真机验证**。巡航车道仍等百度车信工单；区间测速代码已接、未真机；个性化地图只做了调研，未改样式。

## 1. Git / 工程基线（以 2026-11-16 08:27 为准）

| 项 | 实际状态 |
|---|---|
| 主仓库 | `<workspace>`，唯一开发位置 |
| 分支 | `main` |
| HEAD | `0469507`（2026-11-15 13:19，docs: clarify personalized map pricing/compliance wording） |
| 提交数 | **25** |
| HEAD 版本 | **2.3.9 / versionCode 22** |
| 工作区版本 | **2.5.0 / versionCode 25**（`app/build.gradle` 未提交） |
| 工作区 | **26 个文件改动 = 21 modified + 5 untracked**；其中 20 个是 2.4.x/2.5.0 相关工作区改动（代码/图标/专项文档），6 个是本轮文档 |
| 当前 APK | `dist/Velora-preview-debug.apk`，2.5.0/25，约 121MB，构建于 2026-11-15 22:15（工作区构建，不是 main HEAD 构建） |
| 当前单测 | **90 / 0 失败 / 2 live skipped**（2.5.0 工作区）；2.3.9 时为 89 |
| remote | 无；只有本机仓库 |
| 其他目录 | `SpeedLimitMeter-navi` 是历史 worktree（冗余）；`SpeedMeter` 是旧独立项目，不复用 |

### 1.1 工作区未提交的 2.5.0 主要内容

- `app/build.gradle`：2.3.9/22 → 2.5.0/25；新增 `io.reactivex:rxjava:1.3.8`。
- 导航：`BaiduNavSource`、`NavTrace`、`MapScreen`、`MainActivity`、`NavDiagActivity`、`LaneDrawableMapper`、`CruiseScreen`。
- 新文件：`MapSceneController.kt`、`values/colors.xml`、`values-night/colors.xml`、`NaviSdkDependencyTest.kt`。
- 设置：`SettingsRepository` / `SettingsScreen` / `CruiseViewModel` 增加“导航地图日夜”。
- 图标：`ic_launcher_background/foreground/monochrome.xml` 被改成极简弧+点（草图 D）；**`strings.xml` 仍是 Velora，应用名称没有改**。
- 文档：`docs/NAV_CRASH_INVESTIGATION.md` 被补充 2.4.0/2.4.1 根因；`docs/NAV_MAP_SCENE_2026-11-15.md` 是未跟踪的 2.5.0 记录。

> **重要**：2.4.0 / 2.4.1 / 2.5.0 **没有任何 git commit**；不能把它们写成“main 已完成/已合并”。需要先由用户确认提交策略，再作为第二模型交叉验证的稳定基线。

## 2. 版本与验收状态

| 版本 | 内容 | 代码状态 | 真机状态 |
|---|---|---|---|
| 2.3.8 / 21 | 红绿灯 B 方案（static + dynamic）、多方向、电子眼 800m、区间状态机 | 已提交 `2c373f1` | **红绿灯三色+倒计时用户确认**；多方向 UI/800m/区间未逐项确认 |
| 2.3.9 / 22 | 倒计时改用服务端 timestamp、胶囊前向轨迹、单手机导航诊断 | 已提交 `d7f3d5f` | **未真机** |
| 2.4.0 / 23 | NavTrace 抢回 handler、回调 guarded、add_map 诊断开关 | **未提交** | 用于定位导航崩溃；不是正式修复 |
| 2.4.1 / 24 | 增加 RxJava 1.3.8，修 `NoClassDefFoundError: rx/subjects/BehaviorSubject` | **未提交** | 记录称真机已能进入导航；未提交 |
| 2.5.0 / 25 | 路线 fit 修复、退出导航场景复位、导航日夜 | **未提交** | 代码+构建通过；**三项均未真机验证** |

## 3. 已验证 / 代码完成未验证 / 阻塞

### 3.1 用户或真机已确认

- 巡航主页视觉、限速持续显示、小地图跟随（2026-11-14 用户确认）。
- 红绿灯三色 + 倒计时在 2.3.8 已显示；无电子眼超速“仅显示限速、不标红”已由用户确认。
- 2.4.1 导航已能进入（依据 `docs/NAV_CRASH_INVESTIGATION.md` §7 的真机记录；该版本未提交）。

### 3.2 代码完成但未真机复验（不得称已修复）

- 2.3.9 倒计时平滑（服务端 timestamp）与胶囊出现时机（前向轨迹）。
- 2.3.8 多方向红绿灯 UI 第一版、800m 电子眼、区间测速状态机。
- 2.5.0 三项：路线 fit、退出导航场景复位、导航日夜；以及 `comapi` 接口在 9.0.2 上的实际效果。
- 导航 2.5.0 的二次进入、退出残留路线、首页角落地图快照一致性。

### 3.3 阻塞 / 未解决

- **巡航车道**：百度车信 `lane_arrow` 工单已提交、未回复；HTTP `lane_info=0`、WS 无 `lane_arrow`。不标记已修复。
- **后端网关**：用户决定废弃、全部直连；backend 代码保留但不部署（`fb7ebaf`）。
- **个性化地图**：仅调研；主页静态图 API 无样式参数，若重绘必须先解决静态图一致性；公开使用需审核、不能沿用标准审图号。
- **2.5.0 未提交**：没有稳定 commit，无法作为“主分支已完成”的交叉验证基线。
- **旧 directAk**：DataStore 可能仍有旧值，个别设备可能仍无限速。
- **APK 密钥**：BuildConfig 含 HORIZON_AK / MiMo key，不能外发。

## 4. 当前建议顺序

1. 先把 2.5.0 工作区确认/提交（或明确标成实验分支），保证后续验证有稳定基线；
2. 真机验证 2.5.0 三项地图修复（fit / 退出复位 / 日夜），以及二次进入导航；
3. 真机复验 2.3.9 红绿灯倒计时与胶囊时机；
4. 继续等车信工单；车道不要提前标记完成；
5. 个性化地图/应用名称/图标/地图视觉都等用户排期，不在本轮改动。

## 5. 关键文件

- 当前状态：`PROJECT_STATUS.md`（记录到 2.3.9/22；**不含未提交的 2.4.x/2.5.0**，不要把它当 2.5.0 状态）
- Bug：`BUG_TRACKER.md` §J（本轮对账）
- 需求：`PRODUCT_REQUIREMENTS.md` §9
- 决策/边界：`DECISIONS_AND_BOUNDARIES.md` §8
- 历史：`DEVELOPMENT_HISTORY.md` 阶段5
- 开放问题：`OPEN_QUESTIONS.md` §H
- 红绿灯稳定性：`docs/RED_LIGHT_STABILITY_2026-11-15.md`
- 导航崩溃：`docs/NAV_CRASH_INVESTIGATION.md`
- 导航地图三现象：`docs/NAV_MAP_SCENE_2026-11-15.md`（未跟踪）
- 个性化地图：`docs/BAIDU_PERSONALIZED_MAP_RESEARCH.md`

## 6. 历史交接

- 2026-11-14 版 HANDOFF 全文仍可从 git 读取：`git show a8cef2c:HANDOFF.md`。
- 旧版中的 6c9b02b / 83 单测 / lamp status=5 / 导航未修等状态已被本版取代，保留在 git 历史中，不作为当前状态。
- 早期 SpeedMeter 历史见 `DEVELOPMENT_HISTORY.md` 阶段0，和 Velora 无关。
