# 导航地图三个现象：调查与修复（2.5.0）

- 日期：2026-11-15
- 触发：用户 2026-11-15 21:15 真机测试（2.4.1），导航已能进入，暴露三个地图层问题
- 版本：2.5.0 / versionCode 25
- 状态：代码完成 + 构建通过；**三项均未真机验证**

---

## 1. 路径规划阶段比例尺异常（已定性，已修）

### 现象

- 算路后路线被压缩成一个点，地图停在省域尺度（截图 1：天长/扬州/镇江/马鞍山都在屏内）。
- 依次切换路线 1→2→3 时地图"逐渐放大"。

### 根因

`MapScreen.kt` 的路线 fit 调用写成了：

```kotlin
MapStatusUpdateFactory.newLatLngBounds(bounds, 120, 120)
```

`MapStatusUpdateFactory` 在 9.0.2 里只有 `(bounds)`、`(bounds,width,height)`、`(bounds,w,h,paddingLeft,paddingRight)` 三种重载，**没有 `(bounds,padding)`**。所以 120/120 被当成"把整条路线塞进 120×120 像素的矩形"来算 zoom，结果比正确值低好几级 —— 地图退到省级视野。

切换路线时 bounds 变小（18.2km → 17.1km → 14.7km），同样的 120px 方框里塞进更小的范围，zoom 依次抬高，于是表现为"逐条放大"。**这不是累积状态，是同一个错误重载在不同 bounds 上的必然结果。**

### 修复

```kotlin
val margin = (28 * density).toInt()
val fitW = (view.width - margin * 2).coerceAtLeast(1)
val fitH = (view.height - margin * 2).coerceAtLeast(1)
view.map.setMapStatus(MapStatusUpdateFactory.newLatLngBounds(bounds, fitW, fitH))
```

并按 fit 结果打日志：`[FIT] ... view=WxH fit=WxH applied=true zoom=...`，真机可直接核对 zoom 是否合理（南京城区 18km 路线约 13–14 级）。

---

## 2. 退出导航后地图仍是导航样式（已定性，已修）

### 现象

退出导航并返回首页后，常驻地图与首页角落地图仍是**深色 + 3D 俯视 + 残留绿色路线**。

### 根因

百度地图 SDK 与导航 SDK 在**同一进程内共用一个 native 地图引擎**。`add_map=false` 只是不让 SDK 往 guide view 里再塞一个地图，并没有把引擎交还给应用自己的 `TextureMapView`。进入导航时引擎被切成"导航场景"：

- 3D 俯视（overlook > 0）
- 导航配色（夜间为深色）
- 路线高亮图层

`onDestroy(false)` 只销毁引导页，**不会把场景复位**。于是我们自己的地图继续渲染这个场景 —— 这让"退出后样式不恢复"和"首页角落地图也是导航样式"同时成立。

### 修复

`MapSceneController.restoreCruiseScene()`，在 `BaiduNavSource.stop()` 里 `onDestroy` 之后调用：

```kotlin
BNMapController.getInstance().setMap2DLook(true)      // 复位俯视
BNMapController.getInstance().setDayNightMode(2)     // MAP_STYLE_TYPE_MAP_DAY，浅色底图
```

随后 `sceneRevision += 1`，`LiveBaiduMap` 收到后重新应用自身设置：

- `setMapType(MAP_TYPE_NORMAL)`、`setBuildingsEnabled(false)`
- `MapStatus(target, zoom, overlook=0, rotate=0)` —— 显式清掉倾斜与旋转
- 相机回到首页/展开态对应的 zoom

同时 `startGuide` 前调用 `beginNaviScene()`（`setMap2DLook(false)`），避免上一次退出留下的 2D 标记让下一次导航丢掉 3D 视角。

---

## 3. 导航地图日夜模式（已定性，已做可控化）

### 谁在控制

导航 SDK 自带 `com.baidu.navisdk.comapi.commontool.BNAutoDayNightHelper`：按**当前时间 + 经纬度算日出日落**决定白天/夜间，到点自己切；路径上有 `switchDayNightMode: curTime/geoPt`、`startDayNightTimer`、`BNAutoDayNightHelper` 等符号。这就是 21:17 地图突然全黑的原因 —— **按时段自动切换，不跟随系统深色模式，也没有询问用户**。

### 我们实际能控制什么

从 9.0.2 字节码确认的可用接口：

| 接口 | 说明 |
|---|---|
| `BNMapController.getInstance().setDayNightMode(int): boolean` | 切换地图/导航配色，返回值表示是否生效 |
| `MapParams.Const.MapStyleMode` | `SYSTEM=0`、`DEFAULT=1`、`MAP_DAY=2`、`MAP_NIGHT=3`、`NAV_DAY=4`、`NAV_NIGHT=5` … |
| `BNMapController.setMap2DLook(boolean)` / `setMapStyleEnable(Boolean)` | 视角与样式开关 |
| `IBNOuterSettingManager.IBNProfessionalNaviSetting.setDayNightMode(int,int)` | 导航层设置，参数含义未文档化，暂不使用 |

### 现在的实现

新增设置项「显示 → 导航地图日夜」：**白天 / 夜间 / 跟随系统**，默认 **白天**。

- 白天 → `NAV_DAY(4)`；夜间 → `NAV_NIGHT(5)`；
- 跟随系统 → 读 `uiMode` 深色位，**不按时钟**；
- 生效时机：进入导航前、`onCreate` 返回后各应用一次；导航中改设置也会立即应用；
- 退出导航后引擎复位为 `MAP_DAY(2)`，保证巡航底图始终是浅色。

`[SCENE]` 日志会打印 `mode/style/applied`，可直接确认 SDK 是否接受。

### 仍需用户裁决

- 默认值选"白天"：保证任何时候都不会出现无法预期的黑图；若更希望"跟随系统"为默认，改一个常量即可。
- 是否要把日夜设置扩展到**巡航底图**（目前巡航恒为浅色，与 App 浅色 UI 一致）。

---

## 4. 待真机验证清单

| 项 | 观察点 |
|---|---|
| 路线 fit | 算路后整条路线在屏内、两端可见；日志 `[FIT] applied=true zoom≈13–14` |
| 切换路线 | 1→2→3 不再"越来越近"，zoom 只随实际范围小幅变化 |
| 退出导航 | 地图立刻回到 2D 浅色，无残留路线；首页角落地图同步恢复 |
| 二次导航 | 再次进入导航仍是 3D 视角（`[SCENE] begin navi scene 2d=false`） |
| 日夜 | 设置"白天"后 21:00 进导航仍为浅色；"夜间"立即变深；`[SCENE] applied=true` |

---

## 5. 风险与未解

- `setDayNightMode` / `setMap2DLook` 属 `comapi` 层（非 adapter 公开 API），9.0.2 有效，升级 SDK 需复核。
- 若退出后仍见残留路线，说明引擎的路线图层不随 `onDestroy` 清除，需要另找 `BNRouteGuider.removeRoute` 或图层清理接口。
- 首页角落地图是同一 `TextureMapView` 的实时画面 + 快照；若引擎复位后快照仍为旧帧，需要额外触发一次快照重拍（当前依赖 `onMapStatusChangeFinish`）。
