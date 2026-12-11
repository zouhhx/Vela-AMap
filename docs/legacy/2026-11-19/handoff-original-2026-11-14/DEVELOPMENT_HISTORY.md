# DEVELOPMENT_HISTORY.md — 重要开发历史与失败尝试

证据：git log（19 commits）、transcript msg#、docs/。按时间序。

## 阶段0：SpeedMeter（2026-10-30~11-08，独立项目）
- 10-30 用户授权自由修改做满意产品(msg3)；11-03 取消该计划、接手 SpeedMeter-accel-v3(msg5)。
- 修卫星叠加遮挡、加速/项目/GPS不稳定 UI、ConfirmDialog ClassCastException、曲线标注重叠(msg6-16)。
- 11-08 另一开发者 UI 重构交接（msg16 长文）：Ui 设计系统/IconView/ConfirmDialog；核心测量零改动；17/17 单测。
- 失败/教训：低速 0/1/2 跳动是 SpeedEngine 原有行为非回归；git diff 混批不能直接归因。

## 阶段1：Velora 立项与巡航（11-08~11-10）
- 百度个人开发者认证+工单申请超视距(msg18-24,71)；高德个人开发者认证+能力调研(msg26-28)。
- 11-09 UI 探索：特斯拉式右上沉浸地图(msg30)；多轮修断层/框框/阴影/横屏/主题(msg31-50)；确立 Apple 克制+安全红线+三需求(msg33-48,63)。
- 11-10 定名 Velora(msg68)；服务端 AK YOUR_SERVER_AK(msg67)；LLXX 做后端网关(msg73：163后端+38android 测试)；电子眼直连百度+地图加上(msg77)。
- 失败/教训：实装与 HTML 演示不一致(msg75)→对齐；权限闪退(msg76,78)；"限速未知"文案弃(msg79)；地图按钮改点区域(msg80)。

## 阶段2：前端接手与沉浸/120fps（11-11~11-12 早）
- 11-11 用户令只接前端(msg86)；修沉浸模糊硬边+120fps；用户确认"确实好了"(msg91)。
- 失败尝试：单对角蒙版、MapFade 叠加层→实机硬边失效→弃；最终¼快照模糊+双蒙版+层内DstOut。
- 11-12 早 zoom 连续(方案A)+小地图/比例尺；用户确认比例合适(msg99,100)。

## 阶段3：导航 Phase0/1/2（11-12）
- LLXX Phase0 计划(msg101)；用户嫌其前端审美差→前端设计归我(msg102-105)；TTS 改 MiMo+预填 key(msg107,108)。
- LLXX 掉线→我补 Phase0（探针 manifest/FileProvider/出包/验SHA1）→用户升我全栈(msg109-113)。
- G0 真机探针通过：B 可行(不建自有地图)、快照仅可见时可靠、Search/算路OK、车道仅drawable、模拟不给逐灯/电子眼、limit500/speed-1哨兵、navi内存+250-300MB（docs/PHASE0_G0.md）。
- Phase1/2 我实现：NavSearchScreen/BaiduNavSource/LaneDrawableMapper/NavSentinels/MiMo TTS/仲裁/导航整合进地图页。
- 失败/教训：导航自动跑仿真→改待机；搜索只本城市→全国Sug；探针劫持launcher→改回。

## 阶段4：路测闭环（11-13~11-14）
- 路测发现巡航车道/红绿灯不显示、小地图不跟随、限速回归。
- 根因迭代：① AK 错配→分流 horizon.ak；② bd09/gcj02 错配→bd09；③ 小地图 recenter key→position；④ fit 读 AtomicBoolean→state；⑤ 红绿灯接 lamp WebAPI；⑥ lamp status=5 not found service_id→先误判"未开通"，用户甩控制台流量图(668次)纠正→实为 entity/WS 会话不匹配→对齐 entity(6c9b02b)，**待复测**。
- 超视距 WS 实测只给 link/position/path/traffic/slope/curvature/warning_info，**不给 lane_arrow/traffic_light/camera_list**（车信/红绿灯子服务未开通⛔）。
- 导航闪退未修（用户顺序：先红绿灯/车道）。
- 失败/教训：我曾误判 lamp"未开通"，被用户控制台证据纠正——**先验证再下结论**；"改过≠已修复"。

## 关键 commits（git）
0a98b29 baseline → 9b5867e nav HUD → 01a1bb6 phase0 → 42d128b G0 → 540a8f3 phase1/2 → 2e30a2a/2dc1af3 TTS直连 → cd12efe AK预填 → 69d35e3 launcher → 532565c 待机+全国搜索 → 08fceb0 整合+回归修复 → 76ff5cb/237b4f3 nav init/bd09/guideView → 80f1ba6 handoff → 8b18c32 AK分流/bd09/跟随/fit → 1bb6a27 lamp → d7da356/a027152 diag → 6c9b02b entity对齐。