# OPEN_QUESTIONS.md — 仍未解决 / 待实车观察 / 待决策事项

> 基线：`1.0.0-beta`（`versionCode 41`，`main` 基线 `519e5fd`，最新 Tag `v1.0.0-beta / c47d7be`，2026-12-15 更新）。
> 本文仅记录**真正仍未拍板、需待实车数据再决定、或未来演进方向的开放问题**；SDK 硬边界与待验证清单见 `BUG_TRACKER.md`，已拍板结论见 `DECISIONS_AND_BOUNDARIES.md`。

---

## 1. 待实车数据后再评估（🟡 暂不盲改代码）

| 编号 | 事项 | 状态 | 背景与关闭条件 |
|---|---|---|---|
| **AQ-01** | `AmapCruiseProvider` 自由巡航电子眼过期窗口（`STALE_CAMERA_MS = 18s`）与过点淘汰策略 | 🟡 待实车 | 高德 `AimlessMode` 在经过电子眼后是否及时下发空数组或距离归零尚未实车验证；当前以 18 秒无新回调自动过期兜底。关闭条件：实车日志观察通过电子眼后的实际回调行为，决定是否引入类似百度版的本地 `PassedCameraTracker` 或调整超时窗口。 |
| **AQ-02** | 自由巡航无区间测速均速的长期取舍 | 🟡 待实车 | 自由巡航 `AimlessMode` 缺乏原生完整区间测速推进（导航态原生完整支持）。关闭条件：有车实测高德巡航与导航的区间电子眼回调表现后，评估巡航态是否满足“防被拍”需求，或是否需要利用 `AMapNaviTrafficFacilityInfo` 做轻量辅助。 |
| **AQ-03** | 高德导航态常态道路限速覆盖率与 `NaviInfo` 字段实车表现 | 🟡 待实车 | 室内无法验证真实高速/快速路/市区道路上导航态限速与 `updateCameraInfo` / `updateIntervalCameraInfo` 的下发频率与准确性。关闭条件：实车导航跑完含固定测速、流动测速与区间测速的路段并核查 `nav-trace.log`。 |

---

## 2. 正式版 `v1.0.0` 前高优待决策（🔴 需拍板）

| 编号 | 事项 | 状态 | 候选项与考量 |
|---|---|---|---|
| **AQ-04** | 切换独立 Release keystore、补齐 `tools/release-apk.ps1` 与诊断入口迁入 `main` | 🔴 正式版前必决 | 当前 `v1.0.0-beta` 仍以 debug-keystore 签名发布，`AmapDiagActivity` 等诊断工具留在 `app/src/debug/`。转正 `v1.0.0` 前需拍板：① 切独立 Release keystore（并先在高德控制台增补新 SHA-1）；② 补齐类似 `Velora-Baidu/` 的 `tools/release-apk.ps1` 一键发布脚本；③ 将 `AmapDiagActivity`（7 连点版本号唤出，配轮转落盘）迁入 `main`，同时将 `ProbeActivity` 等纯开发探针严格隔离在 `debug`。 |
| **AQ-07** | 公开包内置个人高德 Key 与 MiMo Key 的长期配额与风控策略 | 🔴 正式版前必决 | 当前 `v1.0.0-beta` 公开体验包为降低上手门槛临时内置个人高德 Key 与 MiMo Key（用户可在设置页覆盖自有 Key）。但高德个人搜索配额仅 **5,000 次/月**且 MiMo 存在个人额度/滥用风险；转正 `v1.0.0` 前需拍板长期策略：转为默认不内置密钥（用户自填 Key）、设置独立配额/限流保护，或仅在受控测试通道内置。 |

---

## 3. 中低优先级待决策 / 长期观察（⏸ 按需拍板）

| 编号 | 事项 | 状态 | 候选项与考量 |
|---|---|---|---|
| **AQ-05** | 仓库内历史未使用的百度数据/Provider 源码及 `app/build.gradle` 旧 `buildConfigField` 清理 | ⏸ 低优先 | `data/map/baidu/*`（除 `CoordUtil` 与 `BaiduMappers.haversine`）与 `provider/baidu/*` 当前已不进入运行时主链路，也不引入任何百度 SDK；为保休眠源码编译，`app/build.gradle` 暂保留对应 `buildConfigField`。保留暂不影响 APK 体积与性能，可在实验版路线完全定型后再批量清理。 |
| **AQ-06** | 高德实验版与百度正式版未来定位关系 | ⏸ 长期观察 | 待有车实测高德 `AimlessMode` 巡航电子眼 + 无头导航实路表现后，再决定 `Velora-AMap` 是长期作为独立分支与 `Velora-Baidu` 并行，还是逐步成为主力路线。 |
