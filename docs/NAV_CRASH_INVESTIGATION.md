# 导航闪退调查与单手机取证方案

- 日期：2026-11-15（19:22 真机复现后定位根因并修复）
- 状态：**根因已定位并修复——`NoClassDefFoundError: rx/subjects/BehaviorSubject`，导航引导页 UI 缺 RxJava 1.x。2.4.1 已加依赖，待真机确认导航可启动。**
- 约束：用户路测只能带一部手机，不能 ADB；日志必须应用内生成、崩溃后仍保留、可在应用内导出。

---

## 1. 目前有什么证据、缺什么

### 已有

- 代码 + G0 探针：`ADD_MAP=false` 只在**模拟导航**下验证过；真实导航从未跑通。
- 2.3.8 用户反馈：点击“开始导航”闪退；但没有 Java/native 栈。
- 代码中的高风险路径：
  - 搜索预览页有第二个 `TextureMapView`；
  - 点击开始导航后，搜索页关闭 + 320ms 后创建/启动 guideView；
  - guideView 可见、全屏、位于常驻地图下方；
  - 真实导航 `IS_REALNAVI=true`、`ADD_MAP=false`；
  - guideView 由 Compose `AndroidView` 承载，可能在重组/退出时被 detach。
- 现有日志点：`NavTrace` 记录 init/auth/route/guide/lifecycle/search dispose/stop；**没有心跳，没有进程退出原因，没有可导出的报告**。

### 缺什么

- 崩溃发生的**最后阶段**：算路？onCreate？attach？layout？onStart？onResume？
- 崩溃类型：Java / native / ANR / 低内存 / 被系统杀？
- 是否与第二个 `TextureMapView` 销毁时序有关？
- 真实导航参数是否被 SDK 接受？

没有这些，不能确定根因，也不能“凭感觉”改导航宿主。

---

## 2. 本轮新增的取证能力（2.3.9）

### 2.1 导航心跳（nav-trace.log）

`BaiduNavSource` 增加 2 秒心跳，guide 激活期间持续写入：

```text
[HEARTBEAT] started=true resumed=true attached=true size=1080x2340
            route=359 idx=0 state=TURN speed=42 limit=60
```

崩溃后，最后一行心跳就是“死前状态”。如果是 native crash，Java 未捕获异常处理器不会执行，但心跳已经落盘。

同时补充：

- `GUIDE start request`：simulate/naviInited/routeReady/route 点数/paths 数/tabs 数/selected/activity；
- `GUIDE layout attempt`：每次等待布局的 attached/width/height；
- `LIFE`：Activity 的 ON_CREATE/START/RESUME/PAUSE/STOP/DESTROY；
- `HOST attach/remove`：guideView 何时被加入/移出 Compose 宿主；
- `ROUTE plan request` / `capture paths/tabs` / `selectRoute`；
- `NAVI onArriveDestination/onStartYawing/onYawingSuccess/onNaviGuideEnd`；
- `APP`：版本/设备/Android 版本。

日志文件：`Android/data/com.zouhu.speedlimit/files/diag/nav-trace.log`（外部私有目录，崩溃后保留）。

### 2.2 进程退出原因（NavDiagActivity）

新增 debug-only 页面：**设置 → 诊断（debug）→「导航诊断 / 导出日志」**。

它会收集：

1. `nav-trace.log`（含心跳、导航生命周期、崩溃栈）；
2. `crash.log`（Java 未捕获异常）；
3. `horizon-diag.log`（如果存在）；
4. **Android `ApplicationExitInfo`**（API 30+）：
   - 最近 20 次进程退出；
   - 时间、reason（CRASH / CRASH_NATIVE / ANR / LOW_MEMORY / SIGNALED…）、status、importance、description；
   - `traceInputStream`（如果系统提供，可能是 native tombstone/ANR trace）。
5. 设备、Android 版本、App 版本。

页面提供「分享日志」按钮，通过系统分享面板发微信/文件传输，不需要 ADB。

### 2.3 使用方式（单手机）

1. 装上 2.3.9 debug APK；
2. 正常复现导航闪退；
3. 重新打开 App → 设置 → 诊断（debug）→「导航诊断 / 导出日志」；
4. 点「分享日志」，把生成的 `nav-diag-*.txt` 发回来。

如果 App 崩溃后无法再次启动，先尝试重启手机再打开；同时 `nav-trace.log` 仍在应用私有目录，只要不清数据/卸载就还在。

---

## 3. 当前高风险路径（待日志验证，不是结论）

| # | 假设 | 代码证据 | 如何验证 |
|---|---|---|---|
| 1 | 真实导航 + `ADD_MAP=false` 在 native `onCreate/onStart` 崩溃 | G0 只验证模拟导航；`startGuide` 直接 `IS_REALNAVI=true` + `ADD_MAP=false` | 心跳最后停在 `onCreate begin`/`onStart begin`；`ApplicationExitInfo` 为 CRASH_NATIVE |
| 2 | 搜索页第二个 TextureMapView 销毁与 guide 启动并发 | `NavSearchScreen` 有独立 MapLayer；`showSearch=false` 后 320ms 启动 guide | 日志出现 `search preview dispose` 与 `GUIDE onCreate` 时间过近；隔离测试“先销毁再启动” |
| 3 | guideView 在 Compose 宿主中被 detach/重挂 | `NaviGuideHost` 用 AndroidView 动态 add/remove；guideView 可见但位于地图下方 | 日志 `HOST attach/remove` 紧邻崩溃；心跳 attached=false |
| 4 | 真实导航参数/路线状态不完整 | `routeReady` 在 SUCCESS 即 true；`selectRoute` 异步 | 日志 route/paths/tabs/selected + `onCreate/onStart` 结果 |
| 5 | 两个 TextureMapView + guideView 导致内存/GPU 压力 | 常驻地图 + 搜索地图 + native guide | `ApplicationExitInfo` LOW_MEMORY；心跳后进程被杀 |
| 6 | Activity/主题/生命周期不兼容 | Compose Activity + `manager.onCreate(a, ...)` | 日志 `LIFE`、`GUIDE onCreate failed` |
| 7 | 其他（TTS/权限/音频焦点） | 概率较低 | 日志/退出原因排除 |

---

## 4. 下一步

1. 用户用 2.3.9 复现一次并导出 `nav-diag-*.txt`；
2. 先看 `ApplicationExitInfo` 的 reason：
   - `CRASH_NATIVE` → 重点看 native tombstone/最后一个 GUIDE 日志；
   - `CRASH` → 看 `crash.log` Java 栈；
   - `ANR` → 看 trace；
   - `LOW_MEMORY` → 先处理双地图/内存；
3. 如果 native 且停在 onCreate/onStart：做隔离构建（模拟导航 / 真实导航 + 先销毁搜索地图 / guide 隐藏 vs 可见 / ADD_MAP true vs false）；
4. 只有拿到栈或稳定复现条件后，才改导航宿主；
5. 不在没有证据时把“SUCCESS/TO_NAVI”或“双地图”当成确定根因。

---

## 5. 边界

- 本轮**没有修改导航启动逻辑**，只增加日志/心跳/导出。
- 没有宣称导航已修复；2.3.9 的导航行为与 2.3.8 相同（除日志）。
- 不修改应用名称/图标/地图视觉。
- 车道仍等待百度工单，不标记已修复。

---

## 6. 2026-11-15 13:26 诊断日志的独立复核（结论）

日志：`nav-diag-20261115-132602.txt`（2.3.9 / 22，SM-S9210 / Android 16）。代码版本核对：HEAD `0469507`，工作区干净，`dist/Velora-preview-debug.apk` 与 `app-debug.apk` MD5 一致，构建时间 13:17，早于日志 13:26 → **日志与代码同版本**。

### 6.1 崩溃时刻（精确到 30ms 内）

```text
13:25:56.952 [GUIDE] start request simulate=false naviInited=true routeReady=true route=483 paths=3 tabs=3 selected=1
13:25:56.953 [GUIDE] onCreate begin
13:25:57.168 [GUIDE] onCreate returned FrameLayout
（此后无 [HOST] attach、无 layout attempt=0、无 onStart）
13:26:00.924 [APP] ... ← 3.7s 后进程重新启动
```

`startWhenLaidOut` 的第一次日志在 `onCreate` 返回后 30ms 才写；`[HOST] attach` 在本帧重组时写。两者都缺失，说明进程在 **onCreate 返回后不到一帧的时间窗内**死亡。同窗口内的应用代码只有赋值、`setNaviListener`（已 `runCatching`）和 `postDelayed`，都不可能杀进程 → **异常来自 SDK 内部线程**。

### 6.2 为什么没有栈（关键结论）

`ApplicationExitInfo` 里最近 20 次退出**没有任何 CRASH / CRASH_NATIVE**，本次是：

```text
time=11-15 13:25:57 reason=EXIT_SELF status=10 importance=100 desc=
```

`crash.log` 缺失，`nav-trace.log` 没有 `[CRASH]`。对 `BaiduMapSDK_Map-Navi-9.0.2` / `carnavi-9.0.2` 字节码复核：

- `com/baidu/navisdk/n.class` 是一个 `Thread.UncaughtExceptionHandler`，`uncaughtException` 的流程是：`printStackTrace` → 拼包名 → 只保留含 `com.baidu.baidunavis/navisdk/navcore/datahub` 帧的栈 → 走 `util/statistic/userop/c` 上报 → **`bipush 10` + `invokestatic System.exit`** → `startActivity(MAIN/HOME)`。
- `com/baidu/navisdk/k.class` 在初始化时用 `com/baidu/navisdk/n` 覆盖 `Thread.setDefaultUncaughtExceptionHandler`。
- 因此：**Java 异常确实发生了，但栈被 SDK 吞掉，进程被 `System.exit(10)` 结束，并主动跳回桌面**。`EXIT_SELF status=10` 正是这个 exit code；`ApplicationExitInfo` 没收到 `handleApplicationCrash`，所以不是 `CRASH`。

这同时解释了历史上"闪退无栈"、"crash.log 不存在"、"回到桌面"三个现象，也解释了 `BUG_TRACKER` N11（MainActivity 与 NavTrace 两个 handler 叠加后仍无日志）：**两个 handler 都被 SDK 在 init 时覆盖了**。

### 6.3 已排除

- 不是 native 崩溃 / ANR / 低内存（退出原因里没有）。
- 不是 `onCreate` 同步抛异常（有 `runCatching`，且会写 `onCreate failed`）。
- 不是算路失败（`ROUTE SUCCESS`、3 条路线、`selectRoute` 均正常）。

### 6.4 仍缺的证据

具体异常类型与栈帧。被吞掉，只能靠应用侧抢回 handler。**无法从现有日志推断，也不应据此猜"就是双地图"或"就是 SUCCESS/TO_NAVI"。**

### 6.5 2.4.0 取证与隔离改动

- `NavTrace.arm(reason)`：在 `init`、`initSuccess`、`onCreate` 前/后、`onStart` 前、`onStart+onResume` 完成后，重新把自定义 handler 装回默认槽位，并**链式调用 SDK 原 handler**（保持上报/exit/HOME 行为不变），落盘用 `FileOutputStream + fd.sync()`，写 `crash.log` 与 `nav-trace.log` 的 `[CRASH]`。
- `MainActivity` 的独立 handler 合并进 `NavTrace`（消除双 handler）。
- 所有 `IBNaviListener` / `TrafficLightListener` 回调包进 `guarded()`：SDK 线程里我们的回调抛异常不再能杀进程，只记 `[CALLBACK]`。
- `LaneDrawableMapper.fromResourceNames` 接受 `String?`（`resName` 是平台类型，可能为 null）。
- 诊断页新增 `add_map` 开关（默认 false = 现有行为），用于一轮真机同时验证"缺地图句柄"假设。
- 版本 2.4.0 / 23；89 单测全绿。

### 6.6 下一轮真机步骤（单手机、不需开车）

1. 安装 2.4.0；
2. 打开 App → 展开地图 → 搜索 → 选点 → 开始导航（十几秒即可复现，无需移动）；
3. 若闪退：重开 App → 设置 → 诊断（debug）→「导航诊断 / 导出日志」→ 分享；
4. 若仍闪退且 `crash.log` 为空：回诊断页勾选 `add_map=true` 再试一次，同样导出 → 两条记录即可判定是否为"缺地图句柄"。

---

## 7. 2026-11-15 19:22 真机复现：根因与修复（2.4.1）

日志：`nav-diag-20261115-192303.txt`（2.4.0 / 23）。两次尝试（`add_map=false` 与 `add_map=true`）**崩溃完全一致**，说明与地图归属无关。

### 7.1 拿到的栈

```text
==== 11-15 19:22:27.475 thread=main armedAt=guide-post-oncreate
java.lang.NoClassDefFoundError: Failed resolution of: Lrx/subjects/BehaviorSubject;
	at com.baidu.navisdk.module.newguide.widgets.RGBottomSheet$a.<init>
	at com.baidu.navisdk.module.newguide.widgets.RGBottomSheet.<init>
	at com.baidu.navisdk.module.newguide.settings.b$b.a
	at com.baidu.navisdk.module.newguide.settings.b.<init>
	at com.baidu.navisdk.pronavi.ui.newnavi.component.RGNewBottomComponent.h0
	  ...
	at com.baidu.navisdk.pronavi.ui.settingpage.RGSettingPageComponent.o
	at com.baidu.navisdk.uiframe.ModularUiFrame$d.run
	at android.os.Handler.dispatchMessage
Caused by: java.lang.ClassNotFoundException: Didn't find class "rx.subjects.BehaviorSubject"
```

- 崩溃发生在 `onCreate` 返回后约 41ms，**主线程**、`ModularUiFrame` 构建引导页"设置页组件"时；与我们的回调、地图、算路参数均无关。
- `[ARM] reason=navi-init-success previous=com.baidu.navisdk.n` 证明 2.4.0 的重新注册生效，才拿到这段栈；`[ARM] reason=init previous=com.baidu.mapsdkplatform.comapi.stability.crash.a` 说明地图 SDK 也有一层自己的 handler（历史上同样是吞栈的一环）。

### 7.2 根因

`com.baidu.lbsyun:carnavi:9.0.2` 的 POM 只声明 `protobuf` + `javapoet`，AAR 内**不含** `rx` 包；但引导页 UI 的 `RGBottomSheet` 用了 `rx.subjects.BehaviorSubject`。缺依赖 → 首次进入导航必崩 → SDK handler 吞栈 → `System.exit(10)` → 表现为"闪退无栈"。

### 7.3 修复

`app/build.gradle` 增加：

```groovy
implementation 'io.reactivex:rxjava:1.3.8'
```

- 这是 RxJava 1.x（包名 `rx.*`），与 SDK 期望一致；APK 内已确认打入 `rx/subjects/BehaviorSubject`。
- 新增回归测试 `NaviSdkDependencyTest`：断言 `Class.forName("rx.subjects.BehaviorSubject")` 存在，防止以后依赖被精简掉。

### 7.4 顺带确认/推翻的旧假设

| 假设 | 结论 |
|---|---|
| 真实导航 + `ADD_MAP=false` 在 native onCreate 崩 | **推翻**：onCreate 正常返回，死在之后的 UI 构建 |
| `add_map` 归属（缺地图句柄） | **推翻**：true/false 崩得一模一样 |
| SUCCESS / TO_NAVI 时序 | **不成立**：算路正常，`routeReady=true` |
| 双地图销毁 / guideView detach | 无证据，且时间窗对不上 |
| "没有栈是运气问题" | **推翻**：是 SDK 全局 handler 吞栈的必然结果 |

### 7.5 状态

- 代码修改：完成（2.4.1 / 24）。
- 构建验证：通过，90 单测 0 失败（2 live skipped）。
- 真机验证：**未做**。需确认：开始导航能进 HUD、能播报、退出不残留。


