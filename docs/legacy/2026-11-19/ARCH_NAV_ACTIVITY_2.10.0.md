# 2.10.0：导航独立 Activity 迁移（方案 B）

- 版本：2.10.0 / versionCode 36
- APK：`dist/Velora-2.10.0.zip`（MD5 `6e28a18a…`）
- 回退基线：`<workspace>\backups\Velora-2.9.2-20261118-0925\`（未改动，随时可回）

---

## 1. 结构变化

```
MainActivity（巡航主页 + 地图页 + 搜索，仍用我们的 TextureMapView）
      │  点「开始导航」→ startActivity
      ▼
NavActivity（新建，全屏只有 SDK 引导页；它自己的地图 + 它自己的 HUD）
      │  到达 / 退出 / 返回键 → finish()
      ▼
MainActivity（onResume → 重新绑定导航源 → 地图复位）
```

**关键点：导航期间不再有第二张地图。** 主管停在前台之后，我们的 `TextureMapView` 只是 `onPause`，不销毁、不重建；引导页的地图独占自己的 Activity 窗口。2.9.3 那五个现象的根因（两张图在一个引擎里打架）因此消失。

## 2. 具体改动

| 文件 | 改动 |
|---|---|
| `ui/nav/NavActivity.kt`（新增） | 承载引导页：`attach` → `startGuide` → 收集 `guideView` 挂到全屏 FrameLayout；`active` 变 false（到达/退出）时自动 `finish()`；`onDestroy` 里 `stop()` 兜底 |
| `data/nav/BaiduNavSource.kt` | 改为进程内单例（`get()`），因为算路在主屏、引导在 NavActivity，两边要共享同一条路线；`ADD_MAP=true`（现在安全）；**删掉我们自己干预相机的两处**（`pinNaviView`、导航起步的相机写入）——引导页的地图由 SDK 自己管 |
| `ui/screen/CruiseScreen.kt` | 「开始导航」改为 `startActivity(NavActivity)`；导航 HUD 只在 demo 模式渲染；`NaviGuideHost` 在导航期间不再抢占引导页视图；`ON_RESUME` 时重新 `attach`；语音播报只在 demo 时开启（避免与 SDK 播报重复） |
| `AndroidManifest.xml` | 注册 `NavActivity`（exported=false，随屏幕旋转重建） |
| `app/build.gradle` | 2.10.0 / 36 |

**没有改动**：巡航 HUD（限速/红绿灯/电子眼）、主页、地图页、搜索、车道胶囊——按你的要求，这些只在主页显示，导航页不再叠加。

## 3. 与你五条要求的对应

| 要求 | 现在由谁负责 |
|---|---|
| 1. 导航地图显示当前位置与路线 | 引导页自己的地图（SDK 管相机与车标），不再需要我们写相机 |
| 2. 用原生 HUD、不重叠；巡航 HUD 保留 | 我们的导航 HUD 已从真实导航路径移除（仅 demo 用）；巡航 HUD 完全不动 |
| 3. 退出后恢复巡航地图 | NavActivity `finish()` → `stop()`（2.9.2 起为**无条件执行**）→ 主屏 `resetKey` 复位相机与配色 |
| 4. 原生底部 HUD 详情面板可用且不崩 | 现在它在**自己的 Activity 窗口**里，不再被我们塞进 Compose Box |
| 5. 连续导航 | 每次导航都是新的 Activity + 新的引导会话，上一张地图随 Activity 一起销毁 |

## 4. 已知风险（真机重点看）

1. **第一次导航的首帧**：引导页地图可能在 1 秒内是黑底（Activity 窗口刚建）。
2. **退出后的引擎交接**：`stop()` 发生在 NavActivity 的 `onDestroy`，此时引导页的地图还在拆；共享引擎的复位是否干净，需要真机看主屏是否残留路线/图钉。
3. **第二次导航**：新 Activity 新会话，理论上干净；若出现无图，就是引擎级问题，需要另找方案。
4. **原生面板上滑**：窗口换了，理论上修好；若仍崩，说明崩溃在 SDK 内部，不是宿主问题。
5. **语音**：我们把自有播报限制在 demo；真实导航依赖 SDK 播报。如果真机上没有语音，需要单独看 SDK 的 TTS 开关。

## 5. 真机验收（按顺序）

| # | 操作 | 期望 |
|---|---|---|
| 1 | 算路 → 开始导航 | 进入一个新的全屏导航页；地图**不在北京**，能看到车与路线 |
| 2 | 看界面 | 只有百度原生 HUD；**没有**我们那套转向卡/车道/ETA/总览退出 |
| 3 | 单指拖地图 | 可拖动；松手后 SDK 自己回正（原生行为） |
| 4 | 点底部 HUD → 上滑详情面板 | 面板可正常滚动，**不闪退** |
| 5 | 退出导航（原生返回或面板里的退出） | 回到主屏地图；**没有**残留路线/图钉；单指可拖；配色正常 |
| 6 | 再算路 → 第二次导航 | 地图正常绘制（不是只有文字） |
| 7 | 回主页 | 巡航 HUD（限速/红绿灯/电子眼）仍在；角落地图正常 |

## 6. 回退

- 装回 `<workspace>\backups\Velora-2.9.2-20261118-0925\Velora-2.9.2.zip`；
- 或按该目录 `RESTORE.md` 还原源码（`NavActivity` 可留着不引用，不影响 2.9.2 行为）。
