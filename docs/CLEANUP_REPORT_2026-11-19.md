# 清理执行报告（2026-11-19，已执行）

> 范围：`<workspace>`（工作区根）与 `<workspace>`（主项目）。
> 原则：**先备份/归档，再删除；不删源码、备份、设计资产、密钥、`.git`、`.workbuddy`**。
> 当前状态：**已执行。** 2.9.2 已提交为 `main` 基线（`bbdc2a6` / tag `v2.9.2`）；2.10.0 实验源码已脱敏归档；旧文档已归档；旧版本/旧包/旧备份已清理。
> 清理后：`<workspace>` 约从 **4.6G → 0.45G**；`SpeedLimitMeter/dist` 仅保留当前 2.9.2 APK。
> 第 2–7 节是执行前的分类/方案；实际执行结果见 §8。

---

## 1. 总览

`<workspace>` 总大小约 **4.6G**，主要占用：

| 目录/文件 | 大小 | 性质 |
|---|---:|---|
| `SpeedLimitMeter/dist` | **2.7G** | 45 个历史 APK/ZIP；大部分是旧版本 |
| `SpeedLimitMeter/app/build` | **566M** | 可重新生成的构建产物/测试结果 |
| `SpeedLimitMeter-navi` | **764M** | 干净的 Phase0 worktree；文档已判定冗余 |
| `backups` | **205M** | 2.7.0/2.9.2/2.10.0 备份，**保留** |
| `apk-share` | **121M** | 旧 2.3.8 APK + 下载页；**含密钥，不能外发** |
| `SpeedLimitMeter` 其他 | 约 670M | 源码/资源/`.gradle`/根 build 日志等 |
| `.tools` | 302M | JDK 17，构建必需，**保留** |
| `.workbuddy` | 2.9M | 项目记忆/配置，**保留** |
| `brand-name-icon` | 352K | 设计资产，**保留** |
| `research` | 148K | 研究 HTML，**保留** |
| `SpeedMeter` | 7.6M | 旧独立项目，**保留（除非用户明确不要）** |
| `SpeedLimitMeter-before-backend-*.zip` | 41M | 历史备份，**保留** |

---

## 2. A 类：可直接清理（生成物/旧分享包；建议先确认）

### A1. `SpeedLimitMeter/app/build`（566M）

- 性质：Gradle 构建产物、测试结果、`output-metadata.json`、临时 APK。
- 影响：删除后源码不受影响；下次 `build.ps1`/`test.ps1` 重新生成；当前 `dist/Velora-preview-debug.apk` 仍在。
- 建议：保留一份 `test-results`/构建记录到 `backups/` 后再清，或直接 `.\gradlew clean`。
- 预计回收：**约 566M**。

### A2. `SpeedLimitMeter/build`（8.8M）

- 性质：`build.ps1`/`test.ps1` 的日志目录（`build.log`/`test.log`）。
- 影响：无源码影响；可重新生成。
- 建议：保留最近一份日志，其余清掉。
- 预计回收：**约 8.8M**。

### A3. `SpeedLimitMeter-navi/`（764M，干净 worktree）

- 状态：`git status` 干净，分支 `feature/navi-phase0`，HEAD `01a1bb6`。
- 性质：Phase0 探针 worktree；项目文档已多次标注“已并入 main、冗余”。
- 影响：`git worktree remove` 只移除工作区，不删除分支；需要时可重新 checkout。
- 建议：确认后 `git worktree remove <workspace>-navi`。
- 预计回收：**约 764M**。

### A4. `apk-share/`（121M）

- 内容：旧 `Velora-preview-debug.apk`（MD5 `ea6818c8…`，对应 **2.3.8**）+ `index.html`（构建时间 2026-11-14 21:14）。
- 风险：该 APK 内含 HORIZON_AK / MiMo key；**不是当前 2.9.2**，不能继续对外分享。
- 建议：删除/归档到 `backups/cleanup-2026-11-19/apk-share-2.3.8/`，不要留在根目录。
- 预计回收：**约 121M**。

### A5. `dist/Velora-2.9.2.apk`（120.7M，与当前 APK 完全重复）

- `dist/Velora-preview-debug.apk` 与 `dist/Velora-2.9.2.apk` MD5 都是 `7ff14ca1…`。
- 建议：保留 `Velora-preview-debug.apk`（当前构建入口），删除重复的 `Velora-2.9.2.apk`；或反过来保留版本命名文件。
- 预计回收：**约 120.7M**。

**A 类合计（不含 dist 旧版本）：约 1.58G。**

---

## 3. B 类：dist 旧产物（建议归档/按版本保留，不要盲删）

`dist/` 共 45 个文件、2.7G。按版本分组：

| 组 | 大小 | 建议 |
|---|---:|---|
| 当前 2.9.2 APK + zip | 202M | **保留**（`Velora-preview-debug.apk` + `Velora-2.9.2.zip`） |
| 2.7.0 / 2.8.0 稳定基线 | 324M | **保留**（至少保留 APK + 源码 zip） |
| 2.9.3 / 2.10.0 实验（已回退/留档） | 405M | 归档到 `backups/experiments/` 或删除；不建议留在 `dist` 混淆当前版本 |
| 2.9.0 / 2.9.1 / 2.9.2-restored | 约 365M | 归档；`2.9.1` 是白屏问题版本，不要当稳定版 |
| 2.6.x | 487M | 历史；归档或删除 |
| 2.3.x | 564M | 历史；归档或删除 |
| 2.0–2.2 | 88M | 历史；归档或删除 |
| 其他（navi-preview、gateway、v1 等） | 120M | 历史；归档或删除 |

**如果只保留“当前 2.9.2 + 2.7/2.8 稳定 + 2.9.3/2.10 实验留档”，可回收约 1.7–2.0G；具体取决于是否保留 2.6/2.3/2.0 历史包。**
不建议直接删到只剩一个 APK：2.7.0 是文档标注的最后一个稳定基线，2.8.0 是当前 HEAD 对应版本。

---

## 4. C 类：旧文档（不删，建议归档/加导航）

这些不是“垃圾”，但会让新模型读到旧状态。**建议移动到 `docs/legacy/2026-11-14/` 或在文件头加“已过期，以 project-docs 为准”**，不要直接删除（多数被 git 跟踪，历史可追溯）。

### C1. 根目录旧交接文档（2.3.9 前后）

- `HANDOFF.md`
- `BUG_TRACKER.md`
- `PRODUCT_REQUIREMENTS.md`
- `DECISIONS_AND_BOUNDARIES.md`
- `DEVELOPMENT_HISTORY.md`
- `OPEN_QUESTIONS.md`
- `PROJECT_STATUS.md`
- `NEW_AGENT_AUDIT.md`
- `NAVIGATION_RESEARCH.md`
- `HANDOVER.md`
- `HANDOFF_TO_BACKEND.md`
- `CROSS_REVIEW_REPORT.md`
- `CROSS_REVIEW_REPORT_2026-11-17.md`
- `_audit_user_messages.txt`（审计原材料，建议保留/归档，不建议删除）

### C2. `docs/` 中已明显过期的文档（建议归档）

- `AMAP_RESEARCH.md`（高德已弃用）
- `ANDROID_ARCHITECTURE.md`（旧架构）
- `API_ACCESS_AND_COST.md`（旧权限/成本）
- `BACKEND_DELIVERY.md` / `BACKEND_TASK_BRIEF.md`（后端已废弃）
- `FALLBACK_ANALYSIS.md`
- `PROVIDER_COMPARISON.md`
- `RESEARCH_REPORT.md`
- `TASK_BOOK.md`
- `TEST_PLAN.md`（旧版测试计划）
- `OPEN_QUESTIONS.md`（旧副本）
- `NAV_ISSUES_ANALYSIS_2026-11-13.md`（已被后续结论覆盖）
- `NAV_MAP_FINAL_REVIEW_2026-11-16.md` / `NAV_MAP_ISSUES_REPORT_2026-11-16.md`（历史审查，可归档）
- `ISSUES_2026-11-17_ANALYSIS.md` / `ISSUES_2026-11-17_FINAL.md`（历史分析，可归档）
- `TEST_PLAN_2.9.0.md` / `TEST_PLAN_2.9.1.md`（旧测试计划）
- `EXP_OPTION2_2.9.3.md` / `OPTION2_RESULT_2026-11-18.md` / `ARCH_NAV_ACTIVITY_2.10.0.md`（实验留档，可归档）

### C3. 建议保留的当前文档

- `project-docs/` 八份（当前知识库）
- `docs/VELORA_MAP_SPEC_2.9.2.md`（2.9.2 开发日志，虽与代码有冲突，仍是证据）
- `docs/NAV_CRASH_INVESTIGATION.md`（导航崩溃根因）
- `docs/RED_LIGHT_STABILITY_2026-11-15.md`
- `docs/BAIDU_EAGLE_EYE_RESEARCH.md`
- `docs/BAIDU_PERSONALIZED_MAP_RESEARCH.md`
- `docs/BAIDU_LANE_TICKET.md`
- `docs/LOCATION_2_8_0_2026-11-16.md`
- `docs/SEARCH_2_7_0_2026-11-16.md`
- `docs/NAV_FIX_2_6_*.md`（历史实现细节，建议保留）
- `docs/PHASE0_G0.md`（G0 证据）
- `docs/evidence/`（历史证据）
- `docs/handoff-original-2026-11-14/`（已归档副本）

---

## 5. D 类：不要动

- `SpeedLimitMeter/.git`、`.gitignore`、`gradle*`、`settings.gradle`、`app/src/**`、`app/build.gradle`、`local.properties`（密钥，gitignored）。
- `SpeedLimitMeter/project-docs/**`（当前知识库）。
- `backups/**`（2.7.0/2.9.2/2.10.0 备份）。
- `SpeedLimitMeter-before-backend-*.zip` + manifest（历史备份）。
- `SpeedMeter/**`（旧独立项目；除非用户明确说不要）。
- `brand-name-icon/**`、`research/**`、`docs/evidence/**`、`docs/handoff-original-**`。
- `.tools/**`（JDK 17）、`.workbuddy/**`（项目记忆/配置）。

---

## 6. 建议执行顺序（确认后）

1. 先建 `<workspace>\backups\cleanup-2026-11-19\`，把要删的旧 APK/ZIP 的**文件名+大小+SHA256**写成清单；必要时先移动到这里，不直接删。
2. 清理 A 类（app/build、根 build、apk-share、重复 APK、navi worktree）。
3. 按版本整理 `dist`：保留当前 2.9.2 + 2.7/2.8 稳定 + 2.9.3/2.10 实验归档；旧版本先移到 `backups/cleanup-2026-11-19/dist-old/`，确认后再删除。
4. 旧文档只归档/加导航，不删除。
5. 清理后用 `du -sh` 对比，并更新 `project-docs/README.md` 的“当前产物”路径说明（如果 dist 保留策略改变）。

---

## 7. 需要你确认的四件事

1. `SpeedLimitMeter-navi` 这个 764M 的干净 worktree，是否删除？（分支保留，可重建）
2. `dist` 旧版本保留范围：只留 2.9.2 + 2.7/2.8 稳定？2.6/2.3/2.0 是否全部归档/删除？2.9.3/2.10 实验是否留档？
3. `apk-share` 旧 2.3.8 APK（含密钥）是否删除/归档？
4. 根目录旧交接文档和 `docs/` 过期文档：移动到 `docs/legacy/`，还是只在文件头加“已过期”横幅？

## 8. 实际执行结果（2026-11-19）

- 2.9.2 代码 + 当前文档 -> `main` 基线 commit `bbdc2a6`，tag `v2.9.2`。
- 2.10.0 实验源码 -> `<workspace>/archive/Velora-2.10.0-navactivity/source.zip`（已移除 `local.properties`），目录内 README 明确“实验性、已弃用、不用于开发”。
- 零百加速旧项目 -> `<workspace>/archive/SpeedMeter-accel-zero100/`，README 明确“已过期、目前不需要”。
- 旧文档 -> `<workspace>/docs/legacy/2026-11-19/`，含过期说明；根目录不再留有旧交接文档。
- 已删除：旧 `dist` 43 个历史 APK/ZIP、`backups/`、`apk-share/`、`SpeedLimitMeter-navi/`、`app/build/`、项目根 `build/`、旧 before-backend zip/manifest、旧 feature/navi worktree/分支。
- 保留：当前 `dist/Velora-preview-debug.apk`（2.9.2，MD5 `7ff14ca1…`）、`project-docs/`、`docs/` 当前资料、`brand-name-icon/`、`research/`、`.tools/`、`.workbuddy/`。
- 清单：`<workspace>/archive/CLEANUP_MANIFEST_2026-11-19.txt`。
