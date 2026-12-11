# 百度个性化地图调研（Android）

- 日期：2026-11-15
- 结论：**适用于当前 Android 地图 SDK（9.0.2 / TextureMapView），可以作为后续地图重绘的技术基础；但有一个关键限制：主页当前使用的静态图不会自动跟着变。**
- 状态：只做技术调研，**没有修改任何地图样式或业务代码**。

---

## 1. 官方能力（Android 地图 SDK）

百度 Android 地图 SDK 的「个性化地图」支持：

- 修改底图点、线、面共 **51 个元素**的颜色、透明度、宽度、可见性；元素覆盖陆地、水系、绿地、人造区域、建筑物、道路、铁路、地铁、POI、行政区划、边界线等。
- 支持按**缩放级别**控制元素/可见性。
- 样式文件格式：**`.sty`**（Android 地图 SDK V6.3.0 起；不再推荐 JSON）。
- 样式来源两种：
  1. **在线样式 ID**：在个性化编辑器发布后获得，可在线更新；
  2. **本地 `.sty` 文件**：放在 assets/文件目录，离线加载，作为在线加载失败的回退。
- 样式编辑器：`https://lbsyun.baidu.com/apiconsole/custommap`。
- 官方说明：一次编辑、多端使用；样式分版本管理。

当前项目依赖是 `BaiduMapSDK_Map-Navi:9.0.2`，远高于 6.3.0，能力可用。

## 2. 当前代码可用性（已核对 AAR）

我用 `javap` 检查了 `BaiduMapSDK_Map-Navi-9.0.2.aar` 的 `com.baidu.mapapi.map.TextureMapView`，确认存在：

```text
public void setMapCustomStylePath(java.lang.String);
public void setMapCustomStyle(MapCustomStyleOptions, CustomMapStyleCallBack);
public void setMapCustomStyleEnable(boolean);
```

也就是说，不需要把 `TextureMapView` 换成 `MapView`；当前两个地图（主页/详情常驻地图、搜索预览地图）都可以各自设置样式。

典型用法（仅示意，未落地）：

```kotlin
val options = MapCustomStyleOptions()
    .localCustomStylePath(localStyPath)      // 离线兜底
    .customStyleId("your-style-id")          // 在线样式
mapView.setMapCustomStyle(options, callback)
// 或本地：mapView.setMapCustomStylePath(localStyPath); mapView.setMapCustomStyleEnable(true)
```

## 3. 对 Velora 的关键限制

### 3.1 主页静态图不会自动变（最重要）

当前主页/详情的地图是「实时 TextureMapView + 静态图快照」的组合：

- `MapImageCache` / `MapScreen` 通过百度**静态图 API**（`staticimage/v2`）拉一张图片；
- 静态图 API 文档只提供 `center/zoom/width/height/markers/labels/paths/markerStyles/...`，**没有个性化样式参数**（截至 2026-11-15 查阅）；
- 所以：**个性化 `.sty` 只影响 TextureMapView 的实时底图，不会影响那张静态图**。

这意味着：如果只改 `.sty`，用户会看到「实时地图是新风格，主页缩略图/过渡静态图还是旧风格」，破坏当前主视觉的一致性。

后续地图重绘必须先做决策：

- **A. 放弃静态图**：主页直接用实时地图 + 自己的模糊/快照（性能/流量要重新验证）；
- **B. 保留静态图**：静态图也要做同风格处理（例如本地滤镜/颜色矩阵），或者接受“缩略图与展开图略有差异”；
- **C. 只改实时地图，静态图继续默认**：不推荐，会破坏共享元素过渡的一致性。

### 3.2 只影响底图，不影响覆盖物

- 道路线、定位点、电子眼、红绿灯、路线 Polyline 都是我们自己的 Overlay，不受 `.sty` 影响。
- 这对 Velora 是好事：底图可以更克制，业务元素保持现有颜色语义。

### 3.3 在线样式 ID 与账号绑定

- 在线样式 ID 由当前开发者账号发布；官方 JS 文档明确「发布的 styleID 需要与 ak 为同一个用户」；Android 侧建议同样按此处理。
- 想用其他开发者做好的样式：官方提供的是**官方模板 + 自建样式**；没有发现公开的“第三方样式市场”。如果对方给 `.sty` 文件，可以本地导入；如果只给 style ID，通常需要同账号/授权，不能直接跨账号用。

### 3.4 合规/审核

官方《地图可视化服务协议》（浏览器地图服务）明确：

- 个性化地图为免费服务，但有配额限制；Android SDK 的个性化地图文档没有单独标注“付费/高级服务”，但商用仍需按平台规则取得授权；
- **修改过地图样式后，不得使用百度地图标准审图号**；
- **修改后的样式在未审批通过前不得公开使用**；
- 必须符合《测绘法》《地图管理条例》《公开地图内容表示若干规定》等。

所以：
- 个人 debug 自用阶段，做样式试验问题不大；
- 一旦对外发布/分发，样式需要按百度要求审核，不能直接套用标准审图号；
- 商用还需要商用授权。

### 3.5 与导航 SDK 的关系

- 当前导航是 B 方案（`ADD_MAP=false`），百度导航 View 不渲染自己的地图；个性化样式只作用于我们自己的 `TextureMapView`，**不会影响导航 HUD**。
- 如果未来回退 A 方案（百度专业导航 View），导航 SDK 有自己的 `NaviInitConfig.customMapStylePath` 配置；届时需要单独验证 9.0.2 对 `.sty`/样式 ID 的支持，不能直接假设和地图 SDK 完全一致。

### 3.6 两个地图实例

当前至少有两个 `TextureMapView`：

1. 主页/详情常驻地图；
2. 搜索预览地图（`NavSearchScreen`）。

个性化样式是**实例级**的，需要两个都设置；在线样式 ID 首次加载有网络开销，建议：

- 本地 `.sty` 作为兜底；
- 在线样式加载失败时回退本地；
- 样式加载完成前不要阻塞地图首帧，避免破坏当前过渡。

## 4. 建议的后续 PoC（现在不做）

如果后面要重绘地图，建议先做一个**只影响地图底图**的 PoC：

1. 在个性化编辑器里做一个最小风格：隐藏 POI 文字、弱化非主路、降低绿地/水系饱和度、保留道路层级；
2. 导出 `.sty`，同时发布一个在线 style ID；
3. 只在搜索预览地图上应用，验证：
   - `TextureMapView` 是否正常加载；
   - 首帧/缩放/手势是否受影响；
   - 与静态图的差异有多大；
4. 再决定是否改主页常驻地图，以及静态图怎么处理；
5. 全程不改现有主页模糊、DstOut、共享元素缩放、120fps 路径。

## 5. 结论

- **能用**：Android SDK 9.0.2 / TextureMapView 支持个性化地图，API 已核对。
- **适合 Velora**：可以隐藏 POI、弱化道路/绿地，让底图更接近“安静、克制”的产品气质。
- **最大坑**：主页静态图不会跟着变；地图重绘必须先解决静态图一致性。
- **合规**：对外发布前样式需要审核，不能沿用标准审图号；商用需授权。
- **现在不改**：等地图视觉重绘进入排期，再做 PoC。

## 6. 参考

- Android 个性化地图：`https://lbsyun.baidu.com/index.php?title=androidsdk/guide/create-map/custommap`
- 个性化编辑器：`https://lbsyun.baidu.com/apiconsole/custommap`
- 地图可视化服务协议：`https://lbsyun.baidu.com/index.php?title=open/mapVisAgm`
- 静态图 API：`https://lbsyun.baidu.com/index.php?title=static`
- 当前 SDK AAR 实测：`TextureMapView.setMapCustomStylePath` / `setMapCustomStyle` / `setMapCustomStyleEnable`
