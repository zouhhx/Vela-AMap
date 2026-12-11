# Velora Android 高德实验版 — 决策与红线（草案）

> 状态：**全高德初版代码已落地，JVM 单测 338/336 通过、Debug APK 编译通过、16 KB 对齐 9/9 通过；待真机装包冒烟（实车道路项全部【未验证】）**  
> 创建日期：2026-12-11

---

## 1. 不可违背的铁律（从正式版 v3.1.1 继承）

1. **严格隔离正式版**
   - 绝不修改、污染 `main` 分支上的 Android 正式版 **Velora v3.1.1（`91d5912`）**；
   - 绝不触碰原仓库 `web/` 目录与根目录未跟踪文件（`docs/*.html`）；
   - 实验版 APK 必须使用独立 `applicationId`（建议 `com.zouhu.speedlimit.amap`）与独立应用名（建议 `Velora AMap`），确保在手机上与正式版 `com.zouhu.speedlimit` **共存安装、数据沙盒完全独立、互不覆盖**。
2. **极简设计系统与核心交互质感**
   - 延续原仓库 `project-docs/DESIGN_SYSTEM.md` 规范：极简克制，不堆砌解释性小字、注释和冗余弹窗；
   - 保留单 `TextureMapView` 不重建、小地图羽化展开大地图动效（API 31+ blur / 低版本 `DstOut`）、竖屏 160 满表锚定、全局外观模式与夜间防眩目联动。
3. **提示与警示彻底划清 & 限速对象三分**
   - 当前道路限速、前方电子眼限速、区间限速严格独立，未知就隐藏，绝不互相替代；
   - 道路限速仅作日常提示，不触发标红或红光闪烁；标红与全屏四边红光闪烁（`SevereEdgeGlow`）唯一依据活跃测速电子眼（800m）或区间测速自身限速；
   - 保持无超速提示音。
4. **诚实证据与安全纪律**
   - 近期无车，任何未实车验证的真实道路/行驶能力一律标注为 **【未验证】**；编译通过、单测绿、室内模拟或演示页验收 ≠ 实车可用；
   - Git 仓库与所有文档严禁写入真实 Key / AK / 密码或个人本机绝对路径（密钥仅存本机 gitignored 的 `local.properties`）；
   - 外部 SDK 能力与回调签名以实际拉取 AAR 的 JavaDoc/字节码和官方文档为准，严禁臆测。

---

## 2. 待用户拍板的核心决策

| 编号 | 决策项 | 结论 / 候选项 | 当前状态 |
|---|---|---|---|
| **D-01** | **代码隔离方式** | **已拍板：方式 1（彻底物理复制独立目录，脱离原 Git 仓库）**；原仓库零痕迹、不碰 `main`/`web/`/`docs/*.html`；手机端使用独立 `applicationId`（`com.zouhu.speedlimit.amap`）与独立应用名（`Velora AMap`）双开共存 | ✅ 已拍板 |
| **D-02** | **数据与导航路线** | **已拍板：方案 A（全高德）**——彻底移除百度地图/导航/搜索/巡航依赖，引入高德一体化合包 `com.amap.api:navi-3dmap-location-search`（V11.3.x，支持 16 KB 对齐）；巡航使用 `startAimlessMode` 获取电子眼位置/距离/限速，导航使用无头 `AMapNavi` + 自有 `TextureMapView` + 现有 `NavHud` + `AMapLaneInfo` 结构化车道 + MiMo TTS | ✅ 已拍板 |
| **D-03** | **高德个人账号与 Key** | 用户已在高德控制台绑定 `com.zouhu.speedlimit.amap` 并填入本机 `local.properties`（`amap.api.key=`，gitignored） | ✅ 已配置 |
