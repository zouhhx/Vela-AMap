<div align="center">

# Vela AMap

全高德 SDK 正式版 

<br>

[下载 APK](https://github.com/zouhhx/Vela-AMap/releases) · [开发文档](project-docs/) · [Vela Baidu（百度SDK版）](https://github.com/zouhhx/Vela-Baidu)

</div>

---

**Vela AMap** 是 [Vela Baidu](https://github.com/zouhhx/Vela-Baidu) 的衍生版

## 能力对比

| 数据项 | 百度（Vela Baidu） | 高德（Vela AMap） |
|---|---|---|
| 巡航 · 当前道路限速 | ✅（需单独申请） | ❌ |
| 巡航 · 测速电子眼（位置 / 距离 / 限速） | ✅ | ✅ |
| 巡航 · 区间测速 | ✅ | ⚠️（起终点提示，无均速） |
| 巡航 · 红绿灯倒计时 | ✅（需单独申请） | ❌ |
| 巡航 · 车道指引 | ✅ | ❌ |
| 导航 · 转向引导 / ETA / 实时路况 | ✅ | ✅ |
| 导航 · 当前道路限速 | ✅（需单独申请） | ✅（路段限速，实车待验） |
| 导航 · 测速电子眼（距离 / 限速 / 类型） | ✅（巡航接口兜底） | ✅ |
| 导航 · 区间测速与均速 | ✅（巡航接口兜底） | ✅ |
| 导航 · 推荐车道高亮 | ✅ | ✅ |
| 导航 · 红绿灯倒计时 | ✅（视区域覆盖） | ❌ |
| 导航 · 语音播报文本（接 MiMo TTS） | ✅ | ✅ |
| POI 搜索 / 输入联想 / 子 POI | ✅ | ✅（个人 5,000 次/月） |
| 地图底图 / 自定义样式 / 实时路况 | ✅ | ✅ |
| Android 16 KB 页大小对齐 | ❌ | ✅ |



## 使用与构建

- **直接安装**：在 [Releases](https://github.com/zouhhx/Vela-AMap/releases) 下载发行包即可安装使用，已内置 Key（与百度正式版共存）

## 工程文档

完整架构、已拍板决策、高德 SDK `11.3.100` 实证坑点、设计规范与待验证清单见 [project-docs/](project-docs/)（建议从 [project-docs/README.md](project-docs/README.md) 与 [project-docs/HANDOFF.md](project-docs/HANDOFF.md) 读起）。

---

<sub>Kotlin 2.2 · Jetpack Compose · AMap SDK 11.3.100 (16 KB Aligned) · OkHttp · EncryptedSharedPreferences · MiMo TTS</sub>
