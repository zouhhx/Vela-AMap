本文件记录本次接手期间对本项目的全部改动，供后续主开发模型审查。

基线说明：下文全部开发均基于提交 `7580edd`（`docs: approve immutable versioned release policy D-13`）这一基线进行；在本次任何改动之前，该提交即为仓库 HEAD。如需抛弃下文全部开发改动，直接回到 `7580edd` 即可。（注：基线之后的提交 `6a4e487`（Tag `v1.0.0`）与 `ac32dae` 已推送到远端 `origin/main`，且已创建 GitHub Release `v1.0.0`，远端同步回退需另行处理。）

## [1] 推送本地 3 个既有文档提交 — 2026-12-17

- 动机/来源：用户要求 push 本地提交。
- 涉及文件：无（仅 Git 远端同步；涉及既有提交 `f0fe25e`、`b94a816`、`7580edd`）。
- 改动内容：执行 `git push origin main`，`origin/main` 由 `2ad26c8` 推进至 `7580edd`；未修改任何文件内容。
- 发现的问题：无。
- 验证：`git status -sb` 显示 `main...origin/main` 同步、工作区干净；`git log` 确认 3 个提交已上远端。
- 遗留/存疑：无。

## [2] 版本号升级为 1.0.0 正式版（42） — 2026-12-17

- 动机/来源：用户指示当前版本不再作为 Debug/Beta，统一定调为 `1.0.0` 正式版。
- 涉及文件：`app/build.gradle`。
- 改动内容：`versionCode 41` 改为 `42`；`versionName "1.0.0-beta"` 改为 `"1.0.0"`。
- 发现的问题：无。
- 验证：随后运行 `.\gradlew.bat testDebugUnitTest testReleaseUnitTest assembleDebug --no-daemon` 通过（Debug 392 total/390 passed/2 skipped/0 failures；Release 382 total/380 passed/2 skipped/0 failures）；`.\tools\release-apk.ps1` 输出 `Version: 1.0.0 (42)`。
- 遗留/存疑：无。

## [3] 文档确立 D-14 正式版与语义化版本，调整 D-13 与 AQ-04 — 2026-12-17

- 动机/来源：用户指示定调 `1.0.0` 正式版并遵循语义化版本；同时澄清不强制更换签名 keystore。
- 涉及文件：`project-docs/DECISIONS_AND_BOUNDARIES.md`、`project-docs/OPEN_QUESTIONS.md`。
- 改动内容：
  - `DECISIONS_AND_BOUNDARIES.md`：基线行改为 `1.0.0`（`versionCode 42`）；移除「实验版」「Beta 公开包策略」表述；明确当前沿用既有 keystore（同一 SHA-1，版本迭代无需更换或补录），仅未来主动切换独立 `keystore.properties` 时才需补录一次；决策标题改为 `D-01 ～ D-14`；`D-13` 改写为历史 `v1.0.0-beta` 永久保留、自 `v1.0.0 (42)` 起每版递增 `versionCode` 并发布独立 Tag/Release，状态改为「已落地」；新增 `D-14`（正式版定调 + SemVer：Bug 修复 PATCH、向后兼容小功能 MINOR、不兼容 MAJOR，`versionCode` 固定 `+1`，签名不随版本迭代更换）。
  - `OPEN_QUESTIONS.md`：基线行改为 `1.0.0`（`versionCode 42`）；第 2 节标题改为「正式版发布与长期运营决策」；`AQ-04` 改为「可选：独立 Release keystore 切换（非必须，与版本迭代无关）」，说明当前签名可直接覆盖升级、无需补录；`AQ-05`、`AQ-06` 去掉「实验版」表述。
- 发现的问题：原 `AQ-04` 位于「正式版 `v1.0.0` 前高优待办」且标题为「签名密钥切换」，容易被理解为正式版必须更换签名/补录 SHA-1（用户在后续提问中明确表达不需要换签名）。
- 验证：未验证（纯文档改动，未运行自动化测试）；已核对 `git diff` 仅含预期文本变化。
- 遗留/存疑：无。

## [4] 同步 1.0.0 正式版基线到其余文档与根 README — 2026-12-17

- 动机/来源：与 `1.0.0 (42)` 正式版定调保持一致，去除文档中的「实验版 / Beta」称谓并同步版本基线。
- 涉及文件：`README.md`、`project-docs/HANDOFF.md`、`project-docs/README.md`、`project-docs/ARCHITECTURE.md`、`project-docs/BUG_TRACKER.md`、`project-docs/PRODUCT_REQUIREMENTS.md`、`project-docs/DESIGN_SYSTEM.md`、`project-docs/IMPLEMENTATION_STATUS.md`。
- 改动内容：
  - 根 `README.md`：「全高德 SDK 实验版」→「全高德 SDK 正式版」；「独立全高德实验版」→「独立全高德正式版」；下载说明改为「安装使用」「已内置 Key（与百度正式版共存）」。
  - `HANDOFF.md`：版本行改为 `1.0.0`（`versionCode 42`）；代码基线行改为 Tag `v1.0.0`（基于 M14 `eba344e` + 版本号升级）并说明历史 `v1.0.0-beta` / Tag `c47d7be` 保留；一句话现状补 `D-14` 正式版定调；仓库与分支行、发行包与密钥策略行同步 `D-13` / `D-14` 与签名沿用说明。
  - `project-docs/README.md`：目录定位改为「全高德正式版」；当前版本、最后核对时间、版本行、仓库基线行同步；发行包策略行补充签名无需更换/补录说明；构建前置说明去掉「实验版」；发布流程改为 `D-13 + D-14` 并写明 SemVer 递增规则；文档职责表改为 `D-01`～`D-14`。
  - `ARCHITECTURE.md`、`BUG_TRACKER.md`、`PRODUCT_REQUIREMENTS.md`：基线行改为 `1.0.0`（`versionCode 42`）；`PRODUCT_REQUIREMENTS.md` 中「全高德实验版」→「全高德正式版」。
  - `DESIGN_SYSTEM.md`：「高德实验版仓内」→「高德版仓内」。
  - `IMPLEMENTATION_STATUS.md`：基线行改为 `1.0.0`（`versionCode 42`）；里程碑总览表新增 M15 行（正式版定调与独立 Release）；文末新增 2.11 节记录 M15 改动与验证状态。
- 发现的问题：无。
- 验证：随发版前执行 `.\gradlew.bat testDebugUnitTest testReleaseUnitTest assembleDebug --no-daemon`（BUILD SUCCESSFUL，392/390 passed、2 skipped、0 failures；382/380 passed、2 skipped、0 failures）、`python tools\check_16kb_alignment.py app\build\outputs\apk\debug\app-debug.apk`（9/9 OK，exit 0）；文档改动本身未单独运行测试。
- 遗留/存疑：无。

## [5] 构建并发布 v1.0.0 独立 Tag 与 GitHub Release — 2026-12-17

- 动机/来源：用户指示将当前版本作为 `1.0.0` 正式版发布；按 `D-13` 不可变版本发布制发布独立 Tag/Release，不覆盖历史 `v1.0.0-beta`。
- 涉及文件：仓库源码无新增/修改；产出 gitignored 附件 `Velora-AMap-v1.0.0-public.apk`（仓库根）；临时发布说明文件位于系统临时目录（`release-notes-v1.0.0.md`，未入库）；Git 提交 `6a4e487` 与 Tag `v1.0.0`。
- 改动内容：
  - 提交 `6a4e487`（`chore(release): v1.0.0 (42) official release and SemVer policy`，11 个文件：第 [2]～[4] 条改动），打轻量 Tag `v1.0.0`，推送 `origin/main` 与 `v1.0.0`。
  - 运行 `.\tools\release-apk.ps1`（`testReleaseUnitTest` + `assembleRelease` + `zipalign -P 16` + `apksigner` + Manifest 边界 + 16 KB ELF 校验）：产出 `Velora-AMap-v1.0.0-public.apk`，大小 142,671,021 bytes，SHA-256 `882442F80D336AA4B8C1E1F0E51F69F897180E27AEB60B590F2CC39A81D7A581`，`debuggable=false`；签名沿用本机 `debug.keystore`（证书 SHA-1 `bb2723230a06555df9512fd4f2fe0726cc9fd15e`，未更换签名、未补录 SHA-1）。
  - 通过 `gh release create v1.0.0` 新建独立 GitHub Release `v1.0.0`（Latest）并上传 APK；Release Notes 为相对上一版 `v1.0.0-beta` 的增量说明 + `Full Changelog` 对比链接 + SHA-256。
- 发现的问题：无。
- 验证：上述双端单测与 16 KB 对齐（Debug & Release 均 9/9 OK）、`release-apk.ps1` 全部通过；`gh release view v1.0.0` 显示 `isDraft=false`、附件名 `Velora-AMap-v1.0.0-public.apk`、digest `sha256:882442f80d336aa4b8c1e1f0e51f69f897180e27aeb60b590f2cc39a81d7a581` 与本地一致；`gh release view v1.0.0-beta` 与 Tag `c47d7be` 保持原样未动。
- 遗留/存疑：`v1.0.0` Release 包的真机安装复核【未验证】；相对 `v1.0.0-beta`（M14 代码）无功能代码差异，仅版本号升级与文档同步。

## [6] 发版后文档补记提交哈希与发布同步信息 — 2026-12-17

- 动机/来源：M15 发版完成后在文档中补记发版提交哈希、Tag 推送与 GitHub Release 附件校验信息。
- 涉及文件：`project-docs/HANDOFF.md`、`project-docs/README.md`、`project-docs/IMPLEMENTATION_STATUS.md`。
- 改动内容：
  - `HANDOFF.md`：代码基线行补充 `Tag v1.0.0 = 6a4e487`。
  - `project-docs/README.md`：仓库与基线行补充 `6a4e487`。
  - `IMPLEMENTATION_STATUS.md`：M15 总览表行与 2.11 节标题补充 `6a4e487`；「发布同步」补充 Tag 推送、`origin/main` 推送、GitHub Release `v1.0.0`（Latest）上传及远端 digest 与 SHA-256 一致的说明。
  - 提交 `ac32dae`（`docs: record v1.0.0 release commit and public Release APK upload`）并推送 `origin/main`。
- 发现的问题：无。
- 验证：未验证（纯文档改动，未运行自动化测试）；`git status -sb` 显示 `main...origin/main` 同步、工作区干净；push 成功（`6a4e487..ac32dae main -> main`）。
- 遗留/存疑：无。

## [7] 生成复合车道分支高亮模拟图（仅临时文件） — 2026-12-17

- 动机/来源：用户询问能否做出指定三格车道场景的模拟图片以预览分支级高亮观感。
- 涉及文件：无仓库内文件改动；临时脚本 `C:\Users\ZOUHU\AppData\Local\Temp\opencode\lane_mock.py`、临时图片 `C:\Users\ZOUHU\AppData\Local\Temp\opencode\lane_branch_mock.png`。
- 改动内容：使用 Python + PIL 按 `LaneGuide.kt` 的路径几何、`Color.kt` 的配色与 `NavHud` 的 `embedded=true` 尺寸参数程序化渲染模拟图：含深色/浅色两套导航车道条（① 左转专用非推荐整格置灰、② 直行专用推荐蓝色胶囊+纯白整支、③ 直行+右转推荐胶囊内直行分支纯白 / 右转分支白色 36% 置灰）及「现在（M14 分支级）vs 旧版（两级整格纯白）」放大对照。
- 发现的问题：无。
- 验证：未验证（非真机截图，仅按源码参数程序渲染；已人工查看生成图片）。
- 遗留/存疑：真机实际显示效果待用户实测（`AMAP-NAV-03`）。

## [8] 创建本次接手开发记录文件 — 2026-12-17

- 动机/来源：用户要求记录本次接手期间的全部改动供后续主开发模型复查。
- 涉及文件：`DS开发记录.md`（新增）。
- 改动内容：在仓库根目录新建本文件，写入第 [1]～[8] 条记录；未修改项目其他文档或源码。
- 发现的问题：无。
- 验证：未验证（纯记录文件，未运行测试）。
- 遗留/存疑：本文件尚未加入 Git 提交/推送（用户未指示提交或推送）。

## [9] 开发记录文件更名为 TAKEOVER_LOG.md — 2026-12-17

- 动机/来源：用户要求后续开发记录统一维护在 `TAKEOVER_LOG.md`。
- 涉及文件：`DS开发记录.md`（更名移除）、`TAKEOVER_LOG.md`（新增，承接原内容）。
- 改动内容：将 `DS开发记录.md` 原样更名迁移为 `TAKEOVER_LOG.md`，保留第 [1]～[8] 条记录并追加本条；`project-docs/` 本次无实际实现变化，未作改动。
- 发现的问题：无。
- 验证：未验证（纯记录文件更名，未运行测试）；`git status -sb` 仅显示 `?? TAKEOVER_LOG.md`。
- 遗留/存疑：该文件尚未提交/推送（用户未指示）。

## [10] 在开发记录顶部补充基线说明 — 2026-12-17

- 动机/来源：用户确认接手前最后提交为 `7580edd`，并要求在文件最上方写明基线回退说明。
- 涉及文件：`TAKEOVER_LOG.md`。
- 改动内容：在文件开头新增基线说明段：下文全部开发均基于 `7580edd`；如需抛弃下文全部开发改动可直接回到该基线；并注明基线后的提交 `6a4e487`（Tag `v1.0.0`）与 `ac32dae` 已推送远端 `origin/main` 且已创建 GitHub Release `v1.0.0`，远端同步回退需另行处理。未改动其他文件。
- 发现的问题：无。
- 验证：未验证（纯记录文件改动，未运行测试）。
- 遗留/存疑：无。

## [11] 优化高德搜索排序：标点归一化、公交站/出入口降权、地铁公交模式错配降权 — 2026-12-18

- 动机/来源：用户反馈高德版搜「羊山公园地铁站」时公交站、停运线路等结果排在前列，真正可用的「中医药大学·羊山公园(地铁站)」被压到第 6 位。
- 涉及文件：`app/src/main/java/com/zouhu/speedlimit/data/search/SearchRanking.kt`、`app/src/test/java/com/zouhu/speedlimit/data/search/SearchRankingTest.kt`。
- 改动内容：
  - 新增 `compact()` 标点无关匹配（去空格、括号、中点、连字符等）；`specificBucket`、`tightnessGroup`、`categoryTier` 改用 compact 比较，使「中医药大学·羊山公园(地铁站)」可匹配「羊山公园地铁站」。
  - `isAuxiliarySubPlace` 新增编号/字母出入口后缀识别（`1号口`、`2口`、`A口`、`1号出入口`）与对应查询意图豁免；新增公交站名称/标签识别（`公交站`、`公交车站`、`公交首末站`、`公交枢纽`、标签含`公交`），并让连字符子点规则使用 compact 比较。
  - 新增 `isTransitModeMismatch`：查询含「地铁」而候选为公交站（或查询含「公交」而候选为地铁站）时降权；`specificBucket` 新增第 5 档，分类排序在相关性档后加入该错配惩罚。
  - `CATEGORY_EXACT_TERMS` 补充「地铁」。
  - `SearchRankingTest.kt` 新增 4 个单测（地铁站查询主站优先于公交站/出入口、出入口/公交查询不误降权、标点差异匹配、地铁分类按距离且公交站降权），并在分类检测测试中补充「地铁」「地铁站」断言。
- 发现的问题：根因① 原匹配只去空格，括号/中点导致「羊山公园(地铁站)」不包含查询串，被归入低优先级档；② 公交站「(公交站)」与出入口「1号口/2号口」未识别为附属设施，且以查询开头的公交站名排在前面；③ 地铁分类中公交站与地铁站混排。
- 验证：`.\gradlew.bat testDebugUnitTest --tests "com.zouhu.speedlimit.data.search.SearchRankingTest" --no-daemon` BUILD SUCCESSFUL（含新增单测）；随后全量 `.\gradlew.bat testDebugUnitTest testReleaseUnitTest assembleDebug --no-daemon` BUILD SUCCESSFUL（Debug 396 total / 394 passed / 2 skipped / 0 failures；Release 386 total / 384 passed / 2 skipped / 0 failures）；`python tools\check_16kb_alignment.py app\build\outputs\apk\debug\app-debug.apk` 9/9 OK（exit 0）；真机联网效果未验证。
- 遗留/存疑：实际高德返回排序效果需真机验证。

## [12] 分类搜索输入联想改用附近范围 PoiSearchV2 — 2026-12-18

- 动机/来源：用户反馈高德版搜「地铁站」靠前结果多为 9–24 km 外的车站，最近站不靠前；对照截图中结果按距离升序但候选集本身缺少附近车站。
- 涉及文件：`app/src/main/java/com/zouhu/speedlimit/ui/nav/NavSearchScreen.kt`。
- 改动内容：
  - `runSuggest`：有定位且 `SearchRanking.isCategoryQuery(q)` 为真时，直接调用 `runPoiV2(q, inCity, center, nearby = true, seq)`，不再调用 Inputtips（替换而非叠加，单次防抖仍只发 1 次请求，不额外增加配额消耗）。
  - `runPoiV2`：`nearby=true` 时对 `PoiSearchV2.Query` 调用 `setDistanceSort(true)`。
  - 非分类查询的 Inputtips 流程与 `resolveSuggestOutcome` 配额策略保持不变。
- 发现的问题：原打字联想仅走 Inputtips；高德 Inputtips 对分类词不按位置收敛附近结果，导致「地铁站」候选全是远距离站。只读查看 `Velora-Baidu` 思路：分类联想同时发 nearby 搜索后再按 `SearchRanking` 排序；本端受 5,000 次/月配额限制，采用替换 Inputtips 的单请求做法而非双发。
- 验证：随 `testDebugUnitTest --tests "com.zouhu.speedlimit.data.search.SearchRankingTest" --no-daemon` 一起完成 `compileDebugKotlin`（BUILD SUCCESSFUL）；随后全量 `.\gradlew.bat testDebugUnitTest testReleaseUnitTest assembleDebug --no-daemon` BUILD SUCCESSFUL（Debug 396/394 passed/2 skipped；Release 386/384 passed/2 skipped）；`check_16kb_alignment.py` Debug 9/9 OK（exit 0）；该路径暂无单测覆盖，未真机/联网验证。
- 遗留/存疑：需真机实测输入「地铁站」的返回结果与配额表现。

## [13] 提交搜索排序与分类附近搜索修复 — 2026-12-18

- 动机/来源：完成第 [11]、[12] 条代码改动并通过全量验证后提交。
- 涉及文件：`app/src/main/java/com/zouhu/speedlimit/data/search/SearchRanking.kt`、`app/src/main/java/com/zouhu/speedlimit/ui/nav/NavSearchScreen.kt`、`app/src/test/java/com/zouhu/speedlimit/data/search/SearchRankingTest.kt`（均已在第 [11]/[12] 条列出）。
- 改动内容：本地提交 `251b83c`（`fix(search): rank nearest metro stations and use nearby POI search for category suggestions`，3 文件 +126/-22）；未 push。
- 发现的问题：无。
- 验证：同上第 [11]/[12] 条全量测试与 16 KB 校验结果。
- 遗留/存疑：`TAKEOVER_LOG.md` 仍未纳入提交；本次提交未推送远端。

## [14] 同步 M16 搜索修复到项目文档 — 2026-12-18

- 动机/来源：第 [11]～[13] 条代码/行为变化（搜索配额策略、搜索链路、排序规则、测试基线）需要同步到 `project-docs/`。
- 涉及文件：`project-docs/DECISIONS_AND_BOUNDARIES.md`、`project-docs/ARCHITECTURE.md`、`project-docs/PRODUCT_REQUIREMENTS.md`、`project-docs/BUG_TRACKER.md`、`project-docs/HANDOFF.md`、`project-docs/README.md`、`project-docs/IMPLEMENTATION_STATUS.md`。
- 改动内容：
  - `DECISIONS_AND_BOUNDARIES.md`：`D-11` 补充有定位分类词打字联想改用单次附近 `PoiSearchV2`（替换 Inputtips 不增加请求数），以及 `SearchRanking` 标点无关匹配、附属设施与地铁↔公交错配降权。
  - `ARCHITECTURE.md`（§3.4）与 `PRODUCT_REQUIREMENTS.md`（§2.3）：同步搜索链路分类词附近召回与排序规则说明。
  - `BUG_TRACKER.md`：`AMAP-BND-04` 补充分类词附近查询替换说明；§3.1 新增 `AMAP-SEARCH-01`（单测通过、真机联网未验证）；§4 新增 `AMAP-FIX-07` 修复记录。
  - `HANDOFF.md`：代码基线补充 `251b83c`（本地未推送）；单测基线更新为 Debug 396/394、Release 386/384；P0 待验证清单新增搜索排序真机联网项并重排 P1 编号。
  - `project-docs/README.md`：最后核对时间改为 2026-12-18 并说明本地新增 `251b83c`；仓库与基线行、自动化基线数字同步。
  - `IMPLEMENTATION_STATUS.md`：里程碑表新增 M16 行，文末新增 2.12 节记录背景/改动/验证状态。
- 发现的问题：无。
- 验证：未验证（纯文档改动，未运行测试）；代码侧全量验证结果已记于第 [11]/[12] 条。
- 遗留/存疑：无。

## [15] 提交 M16 项目文档同步 — 2026-12-18

- 动机/来源：完成第 [14] 条文档同步后本地提交。
- 涉及文件：`project-docs/` 下 7 个文件（同第 [14] 条）。
- 改动内容：本地提交 `d21781d`（`docs: sync M16 search ranking fix and updated test baseline`，7 文件 +28/-13）；未 push。
- 发现的问题：无。
- 验证：未验证（纯文档提交，未运行测试）。
- 遗留/存疑：`TAKEOVER_LOG.md` 仍未提交；本地 `main` 领先 `origin/main` 2 个提交（`251b83c`、`d21781d`）。

## [16] 版本号升级为 1.0.1（43）并同步文档版本基线 — 2026-12-18

- 动机/来源：用户要求构建 Release 包并推送；按 `D-13`/`D-14`，Bug 修复版本递增 PATCH 至 `1.0.1`、`versionCode 43`。
- 涉及文件：`app/build.gradle`、`project-docs/ARCHITECTURE.md`、`project-docs/BUG_TRACKER.md`、`project-docs/DECISIONS_AND_BOUNDARIES.md`、`project-docs/HANDOFF.md`、`project-docs/IMPLEMENTATION_STATUS.md`、`project-docs/OPEN_QUESTIONS.md`、`project-docs/PRODUCT_REQUIREMENTS.md`、`project-docs/README.md`。
- 改动内容：
  - `app/build.gradle`：`versionCode 42 → 43`、`versionName "1.0.0" → "1.0.1"`。
  - 各 `project-docs/` 热文档顶部版本基线更新为 `1.0.1`（`versionCode 43`，2026-12-18）。
  - `HANDOFF.md`、`project-docs/README.md`：当前版本/Tag/Release 信息更新为 `v1.0.1`，记录在 `v1.0.0` 基础上合入 M16 搜索修复 `251b83c`，历史版本永久保留。
  - `IMPLEMENTATION_STATUS.md`：里程碑总览表新增 M17 行，文末新增 2.13 节记录 `1.0.1` 发布改动与验证状态。
- 发现的问题：无。
- 验证：`.\gradlew.bat testDebugUnitTest testReleaseUnitTest assembleDebug --no-daemon` BUILD SUCCESSFUL（Debug 396 total / 394 passed / 2 skipped / 0 failures；Release 386 total / 384 passed / 2 skipped / 0 failures）；`python tools\check_16kb_alignment.py app\build\outputs\apk\debug\app-debug.apk` 9/9 OK（exit 0）。
- 遗留/存疑：发版提交哈希与发布同步记录待提交/发布后补充。

## [17] 构建 1.0.1 Release APK — 2026-12-18

- 动机/来源：用户要求构建 Release 包并推送；按 `D-13` 随 `v1.0.1` 发布。
- 涉及文件：无仓库内源码改动；产出 gitignored 附件 `Velora-AMap-v1.0.1-public.apk`（仓库根）。
- 改动内容：运行 `.\tools\release-apk.ps1`（`testReleaseUnitTest` + `assembleRelease` + `zipalign -P 16` + `apksigner` + Manifest 边界 + 16 KB ELF 校验）；产出 `Velora-AMap-v1.0.1-public.apk`，大小 142,671,021 bytes，SHA-256 `64ABF9AC507773001AB78D5B1EBFE7B909B630CC059D061F20EEF41BCBF5F965`，`debuggable=false`；签名沿用本机 `debug.keystore`（证书 SHA-1 `bb2723230a06555df9512fd4f2fe0726cc9fd15e`，未更换签名、未补录 SHA-1）。
- 发现的问题：无。
- 验证：`release-apk.ps1` 全部校验通过（`debuggable=false`、16 KB zipalign & ELF 9/9 OK、Manifest 边界通过）；`testReleaseUnitTest` 386 total / 384 passed / 2 skipped / 0 failures。
- 遗留/存疑：APK 真机安装与联网搜索效果【未验证】。

## [18] 提交并推送 v1.0.1、创建独立 Tag 与 GitHub Release — 2026-12-18

- 动机/来源：用户要求构建 Release 包、本地提交并 push，Release 包一并发布。
- 涉及文件：提交 `fa38b27` 涉及 `app/build.gradle` 与 `project-docs/` 9 个文件（同第 [16] 条）；gitignored 附件 `Velora-AMap-v1.0.1-public.apk`；临时发布说明文件位于系统临时目录（未入库）。
- 改动内容：
  - 本地提交 `fa38b27`（`chore(release): v1.0.1 (43) search ranking and nearby category search fix`，9 文件 +26/-15），打轻量 Tag `v1.0.1`，`git push origin main v1.0.1`（`ac32dae..fa38b27 main -> main`，新 Tag `v1.0.1`）。
  - 通过 `gh release create v1.0.1` 新建独立 GitHub Release `v1.0.1`（Latest）并上传 `Velora-AMap-v1.0.1-public.apk`；Release Notes 为相对 `v1.0.0` 的增量说明 + `Full Changelog` 对比链接 + SHA-256。
- 发现的问题：无。
- 验证：`gh release view v1.0.1` 显示 `isDraft=false`、`isPrerelease=false`、附件 `Velora-AMap-v1.0.1-public.apk`、digest `sha256:64abf9ac507773001ab78d5b1ebfe7b909b630cc059d061f20eef41bcbf5f965` 与本地一致；`gh release view v1.0.0` 与 `v1.0.0-beta` 原有附件/Tag 保留未动。
- 遗留/存疑：`TAKEOVER_LOG.md` 仍未提交；`v1.0.1` 真机验证【未验证】。

## [19] 补记 v1.0.1 发版提交哈希与推送/Release 同步信息 — 2026-12-18

- 动机/来源：发版完成后在文档中补记 `fa38b27` 与 GitHub Release 上传信息。
- 涉及文件：`project-docs/HANDOFF.md`、`project-docs/README.md`、`project-docs/IMPLEMENTATION_STATUS.md`。
- 改动内容：`HANDOFF.md` 代码基线补 `Tag v1.0.1 = fa38b27`；`project-docs/README.md` 仓库基线补 `fa38b27`；`IMPLEMENTATION_STATUS.md` M17 表格行与 2.13 节标题补 `fa38b27`，发布同步补充推送与 Release 上传/digest 说明。
- 发现的问题：无。
- 验证：未验证（纯文档改动，未运行测试）；待本地提交并 push。
- 遗留/存疑：无。

## [20] 提交并推送 v1.0.1 发版后文档补记 — 2026-12-18

- 动机/来源：完成第 [19] 条文档补记后本地提交并推送。
- 涉及文件：`project-docs/HANDOFF.md`、`project-docs/README.md`、`project-docs/IMPLEMENTATION_STATUS.md`。
- 改动内容：本地提交 `7d2a204`（`docs: record v1.0.1 release commit and public Release APK upload`，3 文件 +5/-5）并 `git push origin main`（`fa38b27..7d2a204`）。
- 发现的问题：无。
- 验证：`git status -sb` 显示 `main...origin/main` 同步；`git log` 确认 `7d2a204` 为当前 HEAD，Tag `v1.0.1` 指向 `fa38b27`。
- 遗留/存疑：`TAKEOVER_LOG.md` 仍未提交（保持本地未跟踪，未推送到公开仓）；`v1.0.1` 真机验证【未验证】。

## [21] 文档标注 v1.0.0-beta Release 已由用户删除 — 2026-12-18

- 动机/来源：用户确认 `v1.0.0-beta` Release 由其本人删除、不再需要；文档中「v1.0.0-beta 永久保留」表述与实际状态不符。
- 涉及文件：`project-docs/DECISIONS_AND_BOUNDARIES.md`、`project-docs/HANDOFF.md`、`project-docs/README.md`、`project-docs/IMPLEMENTATION_STATUS.md`。
- 改动内容：
  - `DECISIONS_AND_BOUNDARIES.md`：`D-13` 改为「历史 `v1.0.0-beta` Release 已由用户删除（Tag `c47d7be` 仍保留，不再恢复）」，不可变保留范围明确为自 `v1.0.0` 起的历史 Release 与 APK。
  - `HANDOFF.md`、`project-docs/README.md`：当前状态行改为「历史 `v1.0.0` 永久保留；`v1.0.0-beta` Release 已由用户删除，Tag 保留」；发布流程说明同步。
  - `IMPLEMENTATION_STATUS.md`：M17 行与 2.13 节发布同步补充 `v1.0.0-beta` Release 已由用户删除（Tag `c47d7be` 保留）；历史 M15 记录保持原样。
- 发现的问题：已确认 `gh release view v1.0.0-beta` 返回 `release not found`，远端 Tag `v1.0.0-beta` 仍存在（`c47d7be`）；用户确认为本人删除。
- 验证：未验证（纯文档改动，未运行测试）；已本地提交 `d994888`（`docs: note v1.0.0-beta Release removed by owner`，4 文件 +8/-8）并 `git push origin main`（`7d2a204..d994888`），`git status -sb` 显示 `main...origin/main` 同步。
- 遗留/存疑：`TAKEOVER_LOG.md` 仍为本地未跟踪文件，未推送到公开仓。

## [22] 修正到达目的地播报语料 — 2026-12-18

- 动机/来源：用户反馈到达目的地时播报「到达进入目的地」错误，要求改为「到达目的地」。
- 涉及文件：`app/src/main/java/com/zouhu/speedlimit/data/tts/NavVoiceText.kt`、`app/src/test/java/com/zouhu/speedlimit/data/tts/NavVoiceTextTest.kt`。
- 改动内容：
  - `NavVoiceText.navVoiceCue`：当 `turn.maneuver == NavManeuver.ARRIVE` 时不再走「`maneuverText` + 进入 + roadName」模板，改为固定输出「前方${spokenM}米，到达目的地」，去重键中的 road 固定为「目的地」；普通转向文案不变。
  - `NavVoiceTextTest.kt`：新增 `arrival maneuver says destination without enter` 用例（覆盖有/无 roadName 及去重键）。
  - 本地提交 `676799b`（`fix(tts): correct arrival announcement to 到达目的地`，2 文件 +20/-5）；未 push。
- 发现的问题：根因是 `maneuverText(NavManeuver.ARRIVE) = "到达"` 与 `roadName = "目的地"` 套入「…到达进入目的地」模板。
- 验证：`.\gradlew.bat testDebugUnitTest --tests "com.zouhu.speedlimit.data.tts.NavVoiceTextTest" --no-daemon` BUILD SUCCESSFUL；全量 `.\gradlew.bat testDebugUnitTest testReleaseUnitTest assembleDebug --no-daemon` BUILD SUCCESSFUL（Debug 397 total / 395 passed / 2 skipped / 0 failures；Release 387 total / 385 passed / 2 skipped / 0 failures）；`check_16kb_alignment.py` Debug 9/9 OK（exit 0）；真机 TTS 听感未验证。
- 遗留/存疑：真机到达播报【未验证】（`AMAP-NAV-05`）。

## [23] 同步到达播报修正到项目文档 — 2026-12-18

- 动机/来源：第 [22] 条行为变化与测试基线更新需要同步到 `project-docs/`。
- 涉及文件：`project-docs/IMPLEMENTATION_STATUS.md`、`project-docs/HANDOFF.md`、`project-docs/README.md`、`project-docs/BUG_TRACKER.md`。
- 改动内容：
  - `IMPLEMENTATION_STATUS.md`：总览表新增 M18 行，文末新增 2.14 节记录到达播报修正与验证状态；
  - `HANDOFF.md`、`project-docs/README.md`：单测基线更新为 Debug 397/395、Release 387/385；
  - `BUG_TRACKER.md`：§3.1 新增 `AMAP-NAV-05`（单测通过、真机未验证）。
- 发现的问题：无。
- 验证：未验证（纯文档改动，未运行测试）；已本地提交 `2ef9843`（`docs: record M18 arrival announcement fix and test baseline`，4 文件 +14/-2）。
- 遗留/存疑：本地 `main` 领先 `origin/main` 2 个提交（`676799b`、`2ef9843`），未 push；`TAKEOVER_LOG.md` 仍为本地未跟踪文件。

## [24] 到达后 4 秒自动返回主大底图 — 2026-12-18

- 动机/来源：用户确认采用到达后自动回主大底图方案（评估第 2 点）。
- 涉及文件：`app/src/main/java/com/zouhu/speedlimit/ui/screen/CruiseScreen.kt`。
- 改动内容：
  - 新增 `internal const val NAV_ARRIVAL_AUTO_EXIT_DELAY_MS = 4_000L`；
  - 在 `LaunchedEffect(navActive, realNav.arrived)` 中：`navActive && realNav.arrived` 时延迟 4 秒，若 `navSource.active.value && navSource.state.value.arrived` 仍为真，记录 `NavTrace.log("NAV", "arrival auto exit after ...")` 并调用 `navSource.stop()`（与手动退出同一路径）；期间手动退出/重进导航会因 key 变化取消协程。
  - 本地提交 `a66329d`（`feat(nav): auto return to main map 4s after arrival`，1 文件 +13）；未 push。
- 发现的问题：无。
- 验证：`.\gradlew.bat testDebugUnitTest testReleaseUnitTest assembleDebug --no-daemon` BUILD SUCCESSFUL（Debug 397 total / 395 passed / 2 skipped / 0 failures；Release 387 total / 385 passed / 2 skipped / 0 failures）；`check_16kb_alignment.py` Debug 9/9 OK（exit 0）；真机到达自动退出未验证。
- 遗留/存疑：真机/模拟导航到达后自动回主大底图与 TTS 完成度【未验证】（`AMAP-NAV-06`）；延迟时长暂定 4 秒，可按实测调整。

## [25] 同步到达自动退出行为到项目文档 — 2026-12-18

- 动机/来源：第 [24] 条行为变化需要同步到 `project-docs/`。
- 涉及文件：`project-docs/IMPLEMENTATION_STATUS.md`、`project-docs/BUG_TRACKER.md`、`project-docs/HANDOFF.md`。
- 改动内容：
  - `IMPLEMENTATION_STATUS.md`：总览表新增 M19 行，文末新增 2.15 节记录到达后 4 秒自动退出与验证状态；
  - `BUG_TRACKER.md`：§3.1 新增 `AMAP-NAV-06`（构建+单测回归通过、真机未验证）；
  - `HANDOFF.md`：P0 待验证清单新增第 7 项（到达播报与自动退出），P1 编号顺延为 8–10。
- 发现的问题：无。
- 验证：未验证（纯文档改动，未运行测试）；已本地提交 `e6f74c0`（`docs: record M19 arrival auto-exit behavior`，3 文件 +16/-4）。
- 遗留/存疑：本地 `main` 领先 `origin/main` 4 个提交（`676799b`、`2ef9843`、`a66329d`、`e6f74c0`），未 push；`TAKEOVER_LOG.md` 仍为本地未跟踪文件。

## [26] 到达自动退出触发点从 Compose 生命周期迁入 AmapNavSource — 2026-12-18

- 动机/来源：用户复核指出 M19 的自动退出触发放在 `CruiseScreen` 的 `LaunchedEffect` 中，绑定了 Compose 生命周期，与语音路径脱离 Compose（VA-F03）的原则不一致，要求复核锁屏/后台到达场景并调整。
- 涉及文件：`app/src/main/java/com/zouhu/speedlimit/data/nav/AmapNavSource.kt`、`app/src/main/java/com/zouhu/speedlimit/ui/screen/CruiseScreen.kt`、`app/src/test/java/com/zouhu/speedlimit/data/nav/AmapNavSourcePolicyTest.kt`。
- 改动内容：
  - `AmapNavSource.kt`：新增 `arrivalAutoExitRunnable`、`cancelArrivalAutoExit()`、`scheduleArrivalAutoExit()`、`ARRIVAL_AUTO_EXIT_DELAY_MS = 4_000L`、`shouldAutoExitAfterArrival(guideActive, active, arrived)`；在 `onArriveDestination()` 与 debug `onEndEmulatorNavi()` 设置到达态后通过 `mainHandler.postDelayed` 调度；延迟 4 秒后满足 `guideActive && active && arrived` 时记录 `AMAP_NAV arrival auto exit after 4000ms` 并调用 `stop()`；`stop()` 与 `startGuide()` 取消挂起任务。
  - `CruiseScreen.kt`：移除 M19 的 `LaunchedEffect` 自动退出逻辑与 `NAV_ARRIVAL_AUTO_EXIT_DELAY_MS` 常量。
  - `AmapNavSourcePolicyTest.kt`：新增 `arrival auto exit requires active guided arrived session` 单测（延迟常量与守卫条件）。
  - 本地提交 `697eda8`（`fix(nav): move arrival auto-exit trigger out of Compose lifecycle into AmapNavSource`，3 文件 +46/-13）；未 push。
- 发现的问题：M19 触发点依赖 Compose 协程存活，锁屏/切后台时行为不如主线程 Handler 可靠；迁出后由 SDK 回调层直接调度，与语音路径一致。
- 验证：`.\gradlew.bat testDebugUnitTest testReleaseUnitTest assembleDebug --no-daemon` BUILD SUCCESSFUL（Debug 398 total / 396 passed / 2 skipped / 0 failures；Release 388 total / 386 passed / 2 skipped / 0 failures）；`check_16kb_alignment.py` Debug 9/9 OK（exit 0）；真机锁屏/后台到达场景未验证。
- 遗留/存疑：锁屏/切后台到达后自动退出与恢复后状态一致性【未验证】（`AMAP-NAV-06`）；设备深度休眠时 Handler 延迟可能被延后至唤醒。

## [27] 同步到达自动退出触发点迁移到项目文档 — 2026-12-18

- 动机/来源：第 [26] 条行为/架构调整需要同步到 `project-docs/`。
- 涉及文件：`project-docs/IMPLEMENTATION_STATUS.md`、`project-docs/BUG_TRACKER.md`、`project-docs/HANDOFF.md`、`project-docs/README.md`。
- 改动内容：
  - `IMPLEMENTATION_STATUS.md`：总览表新增 M20 行，文末新增 2.16 节记录迁出 Compose 生命周期与验证状态；
  - `BUG_TRACKER.md`：`AMAP-NAV-06` 更新为 `a66329d → 697eda8` 并补充锁屏/后台到达待验证内容；
  - `HANDOFF.md`、`project-docs/README.md`：单测基线更新为 Debug 398/396、Release 388/386。
- 发现的问题：无。
- 验证：未验证（纯文档改动，未运行测试）；已本地提交 `01aa8e7`（`docs: record M20 arrival auto-exit trigger relocation`，4 文件 +15/-3）。
- 遗留/存疑：本地 `main` 领先 `origin/main` 6 个提交（`676799b`、`2ef9843`、`a66329d`、`e6f74c0`、`697eda8`、`01aa8e7`），未 push；`TAKEOVER_LOG.md` 仍为本地未跟踪文件。

## [28] 版本号升级为 1.1.0（44）并同步文档基线 — 2026-12-18

- 动机/来源：用户要求收尾构建签名 APK、提交、push 并按现有流程发版；按 `D-13`/`D-14`，本轮新增到达后自动退出功能与到达播报修正按 MINOR 升级至 `1.1.0`、`versionCode 44`。
- 涉及文件：`app/build.gradle`、`project-docs/ARCHITECTURE.md`、`project-docs/BUG_TRACKER.md`、`project-docs/DECISIONS_AND_BOUNDARIES.md`、`project-docs/HANDOFF.md`、`project-docs/IMPLEMENTATION_STATUS.md`、`project-docs/OPEN_QUESTIONS.md`、`project-docs/PRODUCT_REQUIREMENTS.md`、`project-docs/README.md`。
- 改动内容：
  - `app/build.gradle`：`versionCode 43 → 44`、`versionName "1.0.1" → "1.1.0"`。
  - 各 `project-docs/` 热文档顶部版本基线更新为 `1.1.0`（`versionCode 44`，2026-12-18）。
  - `HANDOFF.md`、`project-docs/README.md`：当前版本/Tag/Release 信息更新为 `v1.1.0`，记录基于 `v1.0.1` 合入 M18/M19/M20，历史版本永久保留。
  - `IMPLEMENTATION_STATUS.md`：总览表新增 M21 行，文末新增 2.17 节记录 `1.1.0` 发布与验证状态。
- 发现的问题：无。
- 验证：`.\gradlew.bat testDebugUnitTest testReleaseUnitTest assembleDebug --no-daemon` BUILD SUCCESSFUL（Debug 398 total / 396 passed / 2 skipped / 0 failures；Release 388 total / 386 passed / 2 skipped / 0 failures）；`python tools\check_16kb_alignment.py app\build\outputs\apk\debug\app-debug.apk` 9/9 OK（exit 0）。
- 遗留/存疑：发版提交哈希与发布同步记录待提交/发布后补充。

## [29] 构建 1.1.0 Release APK — 2026-12-18

- 动机/来源：用户要求用仓库现有发布脚本构建签名 APK 并确认产物正常；随 `v1.1.0` 发布。
- 涉及文件：无仓库内源码改动；产出 gitignored 附件 `Velora-AMap-v1.1.0-public.apk`（仓库根）。
- 改动内容：运行 `.\tools\release-apk.ps1`（`testReleaseUnitTest` + `assembleRelease` + `zipalign -P 16` + `apksigner` + Manifest 边界 + 16 KB ELF 校验）；产出 `Velora-AMap-v1.1.0-public.apk`，大小 142,671,021 bytes，SHA-256 `E13AC60A7850A72C8BA7938D88493D8E449AD8F39A7061A40B1D9BB265695D30`，`debuggable=false`；签名沿用本机 `debug.keystore`（证书 SHA-1 `bb2723230a06555df9512fd4f2fe0726cc9fd15e`，未更换签名、未补录 SHA-1）。
- 发现的问题：无。
- 验证：`release-apk.ps1` 全部校验通过（`debuggable=false`、16 KB zipalign & ELF 9/9 OK、Manifest 边界通过）；`testReleaseUnitTest` 388 total / 386 passed / 2 skipped / 0 failures。
- 遗留/存疑：APK 真机安装与到达体验实测【未验证】。

## [30] 提交并推送 v1.1.0、创建独立 Tag 与 GitHub Release — 2026-12-18

- 动机/来源：用户要求收尾时提交全部本地改动、push，并按现有发布流程把安装包上传到对应 Release。
- 涉及文件：提交 `f58c1a5` 涉及 `app/build.gradle`、`project-docs/` 下 8 个文档、`TAKEOVER_LOG.md`（首次纳入版本跟踪）；gitignored 附件 `Velora-AMap-v1.1.0-public.apk`；临时发布说明文件位于系统临时目录（未入库）。
- 改动内容：
  - 本地提交 `f58c1a5`（`chore(release): v1.1.0 (44) arrival TTS fix, auto-exit to map, and lifecycle-safe trigger`，10 文件 +351/-15），打轻量 Tag `v1.1.0`，`git push origin main v1.1.0`（`d994888..f58c1a5 main -> main`，新 Tag `v1.1.0`）。
  - 通过 `gh release create v1.1.0` 新建独立 GitHub Release `v1.1.0`（Latest）并上传 `Velora-AMap-v1.1.0-public.apk`；Release Notes 为相对 `v1.0.1` 的增量说明 + `Full Changelog` 对比链接 + SHA-256。
- 发现的问题：`gh release create` 上传 136 MB 附件耗时较长，超过命令 300 秒超时后转为后台继续，最终完成。
- 验证：`gh release view v1.1.0` 显示 `isDraft=false`、`isPrerelease=false`、附件 `Velora-AMap-v1.1.0-public.apk`（size 142671021）、digest `sha256:e13ac60a7850a72c8ba7938d88493d8e449ad8f39a7061a40b1d9bb265695d30` 与本地 SHA-256 一致；远端 `origin/main` 已推送。
- 遗留/存疑：`v1.1.0` 真机安装复核与到达播报/自动退出实测【未验证】（`AMAP-NAV-05` / `AMAP-NAV-06`）。

## [31] 提交并推送 v1.1.0 发版后文档补记与开发记录收尾 — 2026-12-18

- 动机/来源：发版完成后在文档中补记 `f58c1a5` 与 Release 信息，并补全 `TAKEOVER_LOG.md`。
- 涉及文件：`project-docs/HANDOFF.md`、`project-docs/README.md`、`project-docs/IMPLEMENTATION_STATUS.md`、`TAKEOVER_LOG.md`。
- 改动内容：
  - `HANDOFF.md` 代码基线补 `Tag v1.1.0 = f58c1a5`；`project-docs/README.md` 仓库基线补 `f58c1a5`；`IMPLEMENTATION_STATUS.md` M21 行/标题补 `f58c1a5`，发布同步补推送与 Tag/Release 说明；本地提交 `49ccd02`（`docs: record v1.1.0 release commit and public Release APK upload`，3 文件 +5/-5）并 `git push origin main`（`f58c1a5..49ccd02`）。
  - `TAKEOVER_LOG.md` 追加第 `[30]`～`[31]` 条后随 `docs: finalize v1.1.0 takeover log` 提交并推送。
- 发现的问题：无。
- 验证：`git status -sb` 最终核对 `main...origin/main` 同步；`gh release view v1.1.0` 确认附件 digest 与本地一致；纯文档改动未运行测试（代码侧全量验证结果已记于第 [28]/[29] 条）。
- 遗留/存疑：无。

## [32] 按用户反馈标记 AMAP-NAV-05 / AMAP-SEARCH-01 验证通过 — 2026-12-18

- 动机/来源：用户反馈 `AMAP-NAV-05`（到达播报语料）与 `AMAP-SEARCH-01`（搜索排序与分类附近召回）验证通过，同时要求以后不要反复提醒未验证项、未主动提及时不要主动询问。
- 涉及文件：`project-docs/BUG_TRACKER.md`、`project-docs/HANDOFF.md`、`project-docs/IMPLEMENTATION_STATUS.md`、`TAKEOVER_LOG.md`。
- 改动内容：
  - `BUG_TRACKER.md`：`AMAP-SEARCH-01`、`AMAP-NAV-05` 状态改为 `✅ 真机确认（2026-12-18 用户反馈）` 并记录验证结果；
  - `HANDOFF.md`：P0 待验证清单移除已通过的搜索排序项，到达项收窄为 `AMAP-NAV-06`（注明 `AMAP-NAV-05` / `AMAP-SEARCH-01` 已验证通过），P1 编号顺延为 7–9；
  - `IMPLEMENTATION_STATUS.md`：M16/M17/M18/M21 相关验证状态同步标记用户反馈确认；
  - `TAKEOVER_LOG.md`：追加本条。本地提交 `0b4807d`（`docs: mark AMAP-SEARCH-01 and AMAP-NAV-05 verified by user`，3 文件 +10/-11）；未 push。
- 发现的问题：无。
- 验证：未验证（纯文档改动，未运行测试）。
- 遗留/存疑：本地 `main` 领先 `origin/main` 1 个提交（`0b4807d`）及本条记录提交，均未 push；已将「不主动提醒/追问未验证项」作为后续沟通约定。

## [33] 更新跨端问题台账 CROSS_END_REGISTRY.md 的 AMap 列 — 2026-12-19

- 动机/来源：用户要求仅处理跨端台账，核对现有 4 条记录的 AMap 状态并追加高德端其他跨端可复用根因级问题。
- 涉及文件：`CROSS_END_REGISTRY.md`（工作区根目录，唯一改动文件）。
- 改动内容：
  - CE-001 AMap 列改为 `已修(真机)`（`676799b`，M18，精简播报；注明原生 TTS 未清洗），关联提交 AMap 补 `676799b`；
  - CE-002 AMap 列改为 `已修(真机)`（`eba344e`，M14），关联提交 AMap 补 `eba344e`；
  - CE-003 AMap 列改为 `已修(单测)`（`eba344e`，M14），关联提交 AMap 补 `eba344e`；
  - CE-004 AMap 列改为 `已修(单测)`（`eba344e`，M14），关联提交 AMap 补 `eba344e`；
  - 表尾新增 CE-005（分类词搜索召回改单次附近 PoiSearchV2，AMap 已修(真机) `251b83c`）、CE-006（搜索排序标点归一化/公交站出入口降权/模式错配降权，AMap 已修(真机) `251b83c`）、CE-007（到达延迟自动退出迁出 Compose 生命周期，AMap 已修(单测) `a66329d`/`697eda8`）、CE-008（路线预览透明遮罩淡出未卸载，AMap 已修(真机) `b051ad1`）；新增记录 Baidu / Web 初始均标 `待查`；Baidu / Web 列未改动。
- 发现的问题：无。
- 验证：未验证（纯跨端台账文档改动，未运行测试）；未读取或修改 Baidu/Web 等平级目录源码，未改业务代码，未提交/推送。
- 遗留/存疑：无。

## [34] 在 HANDOFF / DECISIONS 补充跨端台账机制提示 — 2026-12-19

- 动机/来源：用户要求评估 TAKEOVER_LOG / HANDOFF / DECISIONS 是否需要同步跨端台账机制并仅在需要时更新。
- 涉及文件：`project-docs/HANDOFF.md`、`project-docs/DECISIONS_AND_BOUNDARIES.md`、`TAKEOVER_LOG.md`。
- 改动内容：
  - `HANDOFF.md` §4 红线速查新增第 6 条「跨端问题台账」：说明工作区根目录 `CROSS_END_REGISTRY.md` 为唯一跨端白名单文件、仅维护 AMap 列、不读取/修改平级目录源码、根因级问题追加规则与接手/发版前核对 `待查` 项；
  - `DECISIONS_AND_BOUNDARIES.md` §1 铁律新增第 7 条「跨端问题台账白名单边界」，内容与红线一致；
  - `TAKEOVER_LOG.md` 追加第 `[33]`～`[34]` 条（第 `[33]` 条补记上一轮跨端台账更新）。
- 发现的问题：无。
- 验证：未验证（纯文档改动，未运行测试）。
- 遗留/存疑：本地文档改动随后提交（未 push）。
