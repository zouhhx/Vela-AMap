# OPEN_QUESTIONS.md — 仍未解决 / 待实车观察 / 待决策事项

> 基线：`3.1.1-amap.1`（`versionCode 40`，2026-12-13 更新）。
> 本文仅记录**真正仍未拍板、需待实车数据再决定、或未来演进方向的开放问题**；SDK 硬边界与待验证清单见 `BUG_TRACKER.md`，已拍板结论见 `DECISIONS_AND_BOUNDARIES.md`。

---

## 1. 待实车数据后再评估（🟡 暂不盲改代码）

| 编号 | 事项 | 状态 | 背景与关闭条件 |
|---|---|---|---|
| **AQ-01** | `AmapCruiseProvider` 自由巡航电子眼过期窗口（`STALE_CAMERA_MS = 18s`）与过点淘汰策略 | 🟡 待实车 | 高德 `AimlessMode` 在经过电子眼后是否及时下发空数组或距离归零尚未实车验证；当前以 18 秒无新回调自动过期兜底。关闭条件：实车日志观察通过电子眼后的实际回调行为，决定是否引入类似百度版的本地 `PassedCameraTracker` 或调整超时窗口。 |
| **AQ-02** | 自由巡航无区间测速均速的长期取舍 | 🟡 待实车 | 自由巡航 `AimlessMode` 缺乏原生完整区间测速推进（导航态原生完整支持）。关闭条件：有车实测高德巡航与导航的区间电子眼回调表现后，评估巡航态是否满足“防被拍”需求，或是否需要利用 `AMapNaviTrafficFacilityInfo` 做轻量辅助。 |
| **AQ-03** | 高德导航态常态道路限速覆盖率与 `NaviInfo` 字段实车表现 | 🟡 待实车 | 室内无法验证真实高速/快速路/市区道路上导航态限速与 `updateCameraInfo` / `updateIntervalCameraInfo` 的下发频率与准确性。关闭条件：实车导航跑完含固定测速、流动测速与区间测速的路段并核查 `nav-trace.log`。 |

---

## 2. 待产品 / 工程决策（❓ 按需拍板）

| 编号 | 事项 | 状态 | 候选项与考量 |
|---|---|---|---|
| **AQ-04** | 是否将 `AmapDiagActivity` 等诊断入口像正式版 v3.1.2 那样开放到 Release 构建（7 连点版本号）并补齐 `tools/release-apk.ps1` | ❓ 待决策 | 当前实验版仅供个人 Debug 包测试，诊断与模拟导航留在 `app/src/debug/` 很干净；若未来计划打个人 Release 包长期随车使用，可参考正式版 v3.1.2 将 `AmapDiagActivity` + 轮转落盘迁入 `main` 并提供一键 Release 打包脚本。 |
| **AQ-05** | 仓库内历史未使用的百度数据/Provider 源码是否清理 | ⏸ 低优先 | `data/map/baidu/*`（除 `CoordUtil` 与 `BaiduMappers.haversine`）与 `provider/baidu/*` 当前已不进入运行时主链路，也不引入任何百度 SDK；保留暂不影响 APK 体积与性能，可在实验版路线完全定型后再批量清理。 |
| **AQ-06** | 高德实验版与正式版未来定位关系 | ⏸ 长期观察 | 待有车实测高德 `AimlessMode` 巡航电子眼 + 无头导航实路表现后，再决定高德版是长期作为独立实验分支并行，还是逐步成为主力路线。 |
