# 百度控制台申请 AK 图解

公开包已内置三套 Key，开箱可用；但百度的「超视距巡航」和「红绿灯服务」试用期为 15 天。到期后按下面步骤申请自己的 AK，填入 **地图页右上角设置 → 数据服务与密钥** 即可。

## 1. 服务端 AK（超视距巡航 / 测速 / 红绿灯）

1. 在百度地图开放平台创建应用，类型选 **服务端**。
2. 下拉找到 **高级服务**，为 **超视距巡航(websocket长连接)** 和 **红绿灯服务** 提交工单。

<table>
  <tr>
    <td align="center"><a href="images/baidu-console-server-app.png"><img src="images/baidu-console-server-app.png" width="360" alt="创建服务端应用"></a><br><sub>创建服务端应用</sub></td>
    <td align="center"><a href="images/baidu-console-advanced-websocket.png"><img src="images/baidu-console-advanced-websocket.png" width="360" alt="超视距巡航"></a><br><sub>高级服务 · 超视距巡航</sub></td>
  </tr>
  <tr>
    <td align="center" colspan="2"><a href="images/baidu-console-traffic-light.png"><img src="images/baidu-console-traffic-light.png" width="360" alt="红绿灯服务"></a><br><sub>红绿灯服务工单</sub></td>
  </tr>
</table>

## 2. Android 应用端 AK（仅自己重签编译时需要）

1. 创建应用，类型选 **Android 应用**。
2. 包名填 `com.zouhu.speedlimit`；公开包签名 SHA-1 为：

```text
BB:27:23:23:0A:06:55:5D:F9:51:2F:D4:F2:FE:07:26:CC:9F:D1:5E
```

自己重签编译的话，在 App 设置页直接一键复制自己的包名与 SHA-1 填入即可。

<table>
  <tr>
    <td align="center"><a href="images/baidu-console-android-app.png"><img src="images/baidu-console-android-app.png" width="360" alt="创建 Android 应用"></a><br><sub>创建 Android 应用</sub></td>
    <td align="center"><a href="images/baidu-console-android-sha1.png"><img src="images/baidu-console-android-sha1.png" width="360" alt="PackageName 与 SHA-1"></a><br><sub>填写 PackageName / SHA-1</sub></td>
  </tr>
</table>
