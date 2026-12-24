# OPEN_QUESTIONS.md — 仍未解决 / 待实车观察 / 待决策事项

> 基线：`1.3.2`（`versionCode 49`，2026-12-24 更新）。
> 本文仅记录**真正仍未拍板、需待实车数据再决定、或未来演进方向的开放问题**；SDK 硬边界与待验证清单见 `BUG_TRACKER.md`，已拍板结论见 `DECISIONS_AND_BOUNDARIES.md`。

---

## 1. 待实车数据后再评估（🟡 暂不盲改代码）

| 编号 | 事项 | 状态 | 背景与关闭条件 |
|---|---|---|---|
| **AQ-01** | `AmapCruiseProvider` 自由巡航电子眼过期窗口（`STALE_CAMERA_MS = 18s`）与过点淘汰策略 | 🟡 待实车 | 高德 `AimlessMode` 在经过电子眼后是否及时下发空数组或距离归零尚未实车验证；当前以 18 秒无新回调自动过期兜底。关闭条件：实车日志观察通过电子眼后的实际回调行为，决定是否引入类似百度版的本地 `PassedCameraTracker` 或调整超时窗口。 |
| **AQ-02** | 自由巡航无区间测速均速的长期取舍 | 🟡 待实车 | 自由巡航 `AimlessMode` 缺乏原生完整区间测速推进（导航态原生完整支持）。关闭条件：有车实测高德巡航与导航的区间电子眼回调表现后，评估巡航态是否满足“防被拍”需求，或是否需要利用 `AMapNaviTrafficFacilityInfo` 做轻量辅助。 |
| **AQ-03** | 高德导航态 `onUpdateNaviSpeedLimitSection` / `updateCameraInfo` / `updateIntervalCameraInfo` 实车表现与隧道丢星均速行为 | 🟡 待实车 | 已通过 `javap` 确认 `AMapNaviDriveListener.onUpdateNaviSpeedLimitSection(int)` 提供路段限速事件（已接入并仅作静态提示）、`AMapNaviCameraInfo` 无速度覆盖率字段，并解除精简/巡航态底层 `BroadcastMode.MUTE` 潜在抑制且补齐 `[AMAP_STRUCT]` / `[AMAP_CRUISE_PROBE]` / 原始 `[AMAP_CRUISE]` 脱敏探针；室内无法验证真实城市道路/高速/隧道场景下的路段限速、电子眼原始回调字段与原生区间均速准确度。关闭条件：实车导航跑完含限速路段、固定测速、流动测速与区间测速的路段并核查脱敏后的 `nav-trace.log`（`[AMAP_ROUTE]` / `[AMAP_STRUCT]` / `[AMAP_SPD_LIMIT]` / `[AMAP_CAM]` / `[AMAP_ICAM]` / `[AMAP_CRUISE]` / `[AMAP_CRUISE_PROBE]`）。 |

---

## 2. 正式版发布与长期运营决策（🔴 需拍板或控制台操作）

| 编号 | 事项 | 状态 | 候选项与考量 |
|---|---|---|---|
| **AQ-04** | 可选：独立 Release keystore 切换（非必须，与版本迭代无关） | ⏸ 可选 | 当前正式版继续沿用既有 keystore 签名（同一 SHA-1，可直接覆盖升级，**版本迭代无需更换签名或补录 SHA-1**）；`tools/release-apk.ps1`、`AmapDiagActivity` 迁入 `main` 及全量 `exported="false"` 均已落地。仅当未来主动切换独立 Release keystore 时，才需先在高德控制台为 `com.zouhu.speedlimit.amap` 补录一次新 SHA-1（且老用户需卸载重装）。 |
| **AQ-07** | 公开包内置高德 Key（个人搜索 5,000 次/月）与 MiMo Key 的长期配额风控 | 🔴 持续评估 | 已拍板正式 Release 包继续内置高德 + MiMo Key 开箱即用，且已通过防抖 + 禁超时/报错双发 `PoiSearchV2` + 配额耗尽提示引导用户填自有 Key 降低损耗；后续需随用户量观察高德控制台用量，评估是否设专用可轮换公开 Key 或限流方案。 |

---

## 3. 中低优先级待决策 / 长期观察（⏸ 按需拍板）

| 编号 | 事项 | 状态 | 候选项与考量 |
|---|---|---|---|
| **AQ-05** | 仓库内历史未使用的百度数据/Provider 源码及 `app/build.gradle` 旧 `buildConfigField` 清理 | ⏸ 低优先 | `data/map/baidu/*`（除 `CoordUtil` 与 `BaiduMappers.haversine`）与 `provider/baidu/*` 当前已不进入运行时主链路，也不引入任何百度 SDK；为保休眠源码编译，`app/build.gradle` 暂保留对应 `buildConfigField`。保留暂不影响 APK 体积与性能，可在正式版路线稳定后再批量清理。 |
| **AQ-06** | 高德正式版与百度正式版未来定位关系 | ⏸ 长期观察 | 待有车实测高德 `AimlessMode` 巡航电子眼 + 无头导航实路表现后，再决定 `Vela-AMap` 是长期作为独立分支与 `Velora-Baidu` 并行，还是逐步成为主力路线。 |
