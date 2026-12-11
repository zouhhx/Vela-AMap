<div align="center">

# Velora

巡航限速与导航仪表。


<br>

### [▶ 观看在线演示](https://zouhhx.github.io/Velora/)

<sub>宽屏短片，电脑观看体验更佳 </sub>

<br>

[下载 APK](https://github.com/zouhhx/Velora/releases) · [开发文档](project-docs/)

</div>

---

平时开车不想一直开着吵闹的导航，只想知道当前限速是多少、测速拍照在哪里、路口红绿灯还有多少秒；去远方时，点右上角小地图直接搜地点开导航。所有道路与测速数据均来自百度地图开放平台真实接口。

- **巡航功能**：展示当前道路限速、提醒前方测速拍照（超速 `<10%` 变红、`>10%` 变红＋闪烁提醒）、红绿灯倒计时。
- **导航功能**：全国地点搜索、多路线选择、车道推荐与测速融合提醒、加入MiMo TTS语音播报。
- **零百**：内置于设置页，纯 GPS 测 0–100 km/h，支持加速度计辅助起步。

## 使用与构建

- **直接安装**：在 [Releases](https://github.com/zouhhx/Velora/releases) 下载 `v3.1.1` 公开包即可使用（已内置地图 AK、服务端 AK 与 MiMo Key）。
- **密钥到期**：百度超视距巡航与红绿灯为 15 天试用，过期后进 **地图页右上角设置 → 数据服务与密钥** 更换自己的服务端 AK（[百度控制台申请图解](docs/BAIDU_AK_GUIDE.md)）。
- **源码编译**：复制 `local.properties.example` 为 `local.properties` 填入密钥，运行 `.\gradlew.bat assembleDebug`（公开包包名 `com.zouhu.speedlimit`，SHA-1 `BB:27:23:23:0A:06:55:5D:F9:51:2F:D4:F2:FE:07:26:CC:9F:D1:5E`）。

---

<sub>Kotlin 2.2 · Jetpack Compose · Baidu Map/Nav SDK 9.0.2 · OkHttp · EncryptedSharedPreferences</sub>

<br>

**写在结尾**

做这个软件的原因是我开车比较快而且经常超速被拍，开着导航确实就有测速拍照提醒但是因为我不喜欢开着导航听它废话，所以想自己做一个只提醒超速的软件出来，在让gpt调研国内三家地图平台的开放平台之后发现百度给的权限能够满足我的需求，我这个想法是切实可行的，所以就开始着手做了。

做的过程蛮曲折的，最开始的主开发模型是ds和qwen4max，后来半成品的时候bug太多，ds根本修不好，就引入了kimi k3.1pro来review代码找漏洞，然后出个清单让ds对着修，但ds能力还是不够，还是有很多问题修不好。后来又开了Google的pro会员，可以用上neon，让neon审了一遍代码之后很多问题彻底水落石出了，也成功修好了(御三家还是强啊)。

另外UI花了挺多时间调的，因为我想要的就是极简和流畅的动画，所以整个软件的设计极其克制。