# BUG_TRACKER.md — 完整 Bug 清单（Preview 全阶段）

状态定义：
- ✅V = 已修且**真机/用户确认**
- 🔧U = 已改代码但**未真机复验**（不得视为已修复）
- ❌ = 未修复
- ⛔ = 阻塞于外部（百度权限/服务端）
- ℹ️ = 非 bug（原有行为/已解释）

证据列：msg# = transcript 人类消息序号（见 <workspace>\_audit_user_messages.txt）；commit = git hash。

## A. 早期 SpeedMeter（加速/零百，Velora 之前，独立项目）
| # | 问题 | 状态 | 证据/说明 |
|---|---|---|---|
| A1 | 卫星详情叠加层用非透明方框遮挡速度计 | ✅V | msg6；改透明叠加 |
| A2 | 加速测试/项目选择/GPS不稳定 UI 丑 | ✅V | msg7,15；重做 |
| A3 | 原生 AlertDialog ClassCastException / removeAllViews 吞标题 | ✅V | msg16；ConfirmDialog 重写 |
| A4 | 低速/静止速度 0/1/2 跳动 | ℹ️ | msg16；SpeedEngine 原有 1Hz+加速度外推行为，非视觉改动引入 |
| A5 | 曲线 GPS 标注与 X 轴刻度重叠、km/h 重复 | ✅V | msg16 |

## B. Velora 巡航主页 / 地图（Preview 核心）
| # | 问题 | 状态 | 证据/说明 |
|---|---|---|---|
| B1 | 区间平均圆盘出现导致速度计缩小/上移 | ✅V | msg75；保持原大小不缩 |
| B2 | 实装与 HTML 演示不一致（表盘弧方向等） | ✅V | msg75,79；对齐 HTML（弧缺口朝右 45°/270°） |
| B3 | 给 GPS+通知权限即闪退，需卸载重装 | 🔧U | msg76,78；早期权限/前台服务问题，改过但未见明确复验记录 |
| B4 | 右上角地图点不开 / 做成单独"地图"按钮 | ✅V | msg76,80；改为点击地图区域进入 |
| B5 | 速度计显示"限速未知"四字 | ✅V | msg79；移除（未知=隐藏标志） |
| B6 | 地图沉浸模糊硬边/左缘无过渡/整片糊 | ✅V | msg85,87,88,91；双蒙版+DstOut；用户"确实好了" |
| B7 | 地图/胶囊外有框框+阴影 | ✅V | msg33,46；移除 |
| B8 | 横屏/挖孔屏/状态栏不沉浸/比例奇怪 | ✅V | msg33；横屏右半沉浸、适配 |
| B9 | 手动主题切换/音量图标/10hz 低级感 | ✅V | msg33；跟随系统、移除 |
| B10 | 车道/限速胶囊出现生硬 | ✅V | msg47,97；统一丝滑滑入（LaneGuide 补 slide） |
| B11 | 转场只有 60fps | ✅V | msg85,91；高刷请求+¼快照模糊；用户接受稳态120（首帧预热掉帧） |
| B12 | 展开后地图内容缩小/zoom 割裂 | ✅V | msg99,100；方案A zoom 连续；用户确认合适 |
| B13 | 路线预览比例尺异常/不变（route3） | 🔧U | msg95 + 后续；fit 门控改读 firstFrame state（8b18c32）；未复验 |
| B14 | 主页小地图不随车移动 | 🔧U | 用户路测反馈；position-keyed recenter（8b18c32）；未复验 |
| B15 | 巡航限速消失（引入地图后回归） | 🔧U | 用户路测；根因 directAk 空/误用导航AK→分流 horizon.ak（cd12efe/8b18c32）；未复验 |
| B16 | 巡航车道不显示 | ⛔ | 路测多次；超视距 WS 不下发 lane_arrow（车信未开通）；需工单 |
| B17 | 巡航红绿灯不显示 | ⛔/🔧U | 路测多次；lamp status=5 not found service_id→entity 对齐（6c9b02b）待复测；可能仍需服务端 provisioning |
| B18 | 胶囊/地图侵占速度计空间 | ✅V | msg33,34；布局调整 |

## C. 导航（Phase1/2）
| # | 问题 | 状态 | 证据/说明 |
|---|---|---|---|
| C1 | 点击开始导航闪退 | ❌ | 用户路测；未修（先闭环红绿灯/车道）；crash.log 已加可定性 |
| C2 | 进导航自动跑仿真/自己有速度 | 🔧U | 用户反馈；改待机+演示开关（532565c）；未复验 |
| C3 | 搜索只本城市/无 GPS 不可搜 | 🔧U | 用户反馈；全国 Sug+cityLimit(false)+无GPS（532565c）；未复验 |
| C4 | 搜索页第二 TextureMapView 与 guide 启动并发 | 🔧U | 分析确认风险；先关搜索页+delay320（237b4f3）；未复验 |
| C5 | 导航态车道仅 drawable 无结构化 | 🔧U | G0 确认；LaneDrawableMapper(_gray=非推荐) 已接；精度有限 |
| C6 | navi 内存 stop 未全释放 | 🔧U | G0 +250-300MB；stop() 释放已加；长期会话待监控 |
| C7 | 导航 UI 层级复杂（独立导航页） | 🔧U | 用户要求整合进展开地图（08fceb0）；未复验 |

## D. 红绿灯显示逻辑缺陷（代码层，部分缓解）
| # | 问题 | 状态 | 说明 |
|---|---|---|---|
| D1 | 黄闪全暗（LightDot 严格相等，FLASHING_YELLOW 不匹配任何灯） | ❌ | 已知未修 |
| D2 | countdown 与 period 不同步→提前归零隐藏 | 🔧U | 单相 fallback 缓解；未根治 |
| D3 | 相位耗尽提前隐藏 | 🔧U | 缓解；未根治 |
| D4 | 首相位 UNKNOWN 整体 null | 🔧U | 单相 fallback 缓解 |
| D5 | server/local 时钟 skew | 🔧U | lightClockSkew 校准已加；待真车 |
| D6 | 巡航多方向灯默认直行（左转显示直行灯） | ❌ | 已知局限；导航态可按路线流向匹配 |

## E. 工程/配置
| # | 问题 | 状态 | 说明 |
|---|---|---|---|
| E1 | 探针劫持 launcher | ✅V | 69d35e3 改回 MainActivity |
| E2 | 超视距误用导航 AK | ✅V(代码) | 8b18c32 分流；服务端权限仍⛔ |
| E3 | bd09/gcj02 距离错配 | 🔧U | 8b18c32 改 bd09；未复验 |
| E4 | lamp entity 与 WS 不一致→status5 | 🔧U | 6c9b02b 对齐；未复验 |
| E5 | fit 读 AtomicBoolean 首帧后不重跑 | 🔧U | 8b18c32 改 state；未复验 |

## 备注
- "改过代码"一律标 🔧U 直到真机复验；用户多次强调"别把修改过当成已修复"。
- 外部阻塞（B16/B17）需百度工单：车信 lane_arrow + lamp 红绿灯 provisioning。