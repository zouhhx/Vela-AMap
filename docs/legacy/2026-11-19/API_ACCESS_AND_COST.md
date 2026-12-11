# 地图服务接入权限与成本调查

- 文档版本：v0.1（第一阶段调研）
- 查询日期：2026-11-08
- 证据等级：【确认】官方页面明确；【参考】第三方佐证（非最终依据）；【待确认】官方未公开/需工单或商务确认。
- 原则：权限/价格/商用授权**不猜测**；未公开的一律标"需官方确认"。普通地图 API 的免费额度**不能**直接套用到超视距巡航这类高级服务。

---

## 0. 控制台实测核实（2026-11-08，已登录个人开发者账号）

> 证据等级【实测】= 本次登录百度控制台（个人开发者账号）直接看到；**未创建任何应用/AK**（仅查看创建表单后取消）。

- 【实测】个人开发者可进入控制台、打开"创建应用"表单；**应用类型可选"服务端"**，请求校验默认 IP 白名单。
- 【实测】创建表单"启用服务"分两块：
  - **基础服务**（可勾选）：含 **"巡航API"**（即 HTTP 小客车巡航 api_cruise）、"小客车标准导航API"、"小客车算路API"、路线规划等。→ 个人可在服务端 AK 上直接勾选启用 HTTP 巡航API。
  - **高级服务**（非普通勾选项）：含 **"超视距巡航(websocket长连接)"**、"红绿灯服务"、"道路信息API"、"车图巡航"等。→ 超视距巡航需单独开通，不在基础勾选里。
- 【实测】配额页（/apiconsole/quota）高级服务操作多为 **"联系我们"/"申请权限"/"试用"**，非自助购买；超视距巡航未出现在标准配额列表 → 开通走**工单/联系我们**，与协议文档一致。
- 【实测】"增值服务 → 技术服务授权"页（/apiconsole/authorization）：商用需技术服务授权，分 **企业自用 / 项目专用**；流程为线上申请→3-5 工作日审核→支付→盖章邮寄→授权成功，明显面向企业主体。
- 【实测】创建表单"温馨提示"原文：涉及商业目的（对第三方收费、投标、后台管理、任何直接/间接收益）**必须事先购买技术服务授权**；未经书面许可**严禁转让/转借/转售/转授权** AK、配额及基于此开发的内容。
- 【仍待确认】个人非商用能否经工单获批开通超视距巡航；该服务具体计费/免费额度/并发；wss 服务端地址与心跳/错误码（控制台未公开，需工单或开通后获取）。

**实测推论**：
1. 个人能自助启用的是 **HTTP 巡航API（基础服务）**，但它只到电子眼限速，不满足"前方道路级限速"核心需求。
2. 要拿道路级限速必须开通 **超视距巡航（高级服务，工单）**；个人非商用获批与否是最后阻塞点，需提工单确认。
3. 产品若有任何商业性质，需技术服务授权（企业主体、年费），是合规硬门槛。

---

## 1. 百度

### 1.1 账号与 AK
- 【确认】流程（使用准备页 https://lbs.baidu.com/docs/webapi?title=3185）：
  1. 申请百度账号（个人姓名/电话/邮箱）。
  2. 成为开发者：**个人/企业认证**均可。
  3. 获取**服务端 AK**（命名、选服务、选校验方式）。
  4. 超视距巡航基于 WebSocket：建立连接后在 auth 消息携带 AK。
- 【确认】协议页：AK 需创建**服务端类型**应用，并**通过工单申请开通超视距巡航服务**，开通后 websocket 长连接权限才激活。
- 结论：**个人可以注册账号并拿到 AK**，但"超视距巡航"这一高级服务本身需要**工单审批开通**；个人非商用能否获批 → 【待确认】。

### 1.2 商用授权与价格
- 【确认】官方技术服务授权页 https://lbsyun.baidu.com/cashier/auth ：**基础版 5 万/年、尊享版 10 万/年**两档，含合规保障、99.95%+ SLA、专属技术支持；**扶摇计划**为初创企业提供 **180 天免费权限**。
- 【确认】授权 FAQ（https://lbsyun.baidu.com/index.php?title=模板:FAQ-authorization）：商用授权对象为**公司主体**，一个公司主体下多平台可共用，**授权费 5 万/年**；盈利性使用（收费、投标等）需商用授权；**个人认证属非商用许可**。
- 【确认】配额页 https://lbs.baidu.com/cashier/quota ：存在"高级服务基础配额流量包"等按需购买配额包（有效期约 372 天）。
- 【待确认】**超视距巡航服务本身的具体计费**（按连接时长/设备/请求/数据量？）、免费测试额度、并发连接限制：公开文档未给出，需工单/商务确认。5 万/年是"技术服务授权"门槛，不等同于该高级服务的调用计费。
- 【待确认】是否允许个人开发者用于自有非商业 App；是否允许数据经自有后端转发到 Android 客户端；是否允许将道路限速用于独立测速仪 UI 并商业化发布。

### 1.3 HTTP 小客车巡航API（替代路线）
- 【确认】服务概览 https://lbs.baidu.com/docs/webapi?title=api_cruise/passenger-car-cruise ：基于 **HTTP/HTTPS** 的"电子狗"服务；含"配额及费用说明 / 开发者权益 / 额度管理 / 额度提升"，AK 鉴权。
- 【确认】接口 https://lbs.baidu.com/docs/webapi?title=api_cruise/passenger-car-cruise-base ：
  - 行前探路/行中偏航：`https://api.map.baidu.com/api_cruise/v1/detection`（GET）
  - 行中刷新：`https://api.map.baidu.com/api_cruise/v1/refresh`（GET）
  - 请求参数：ak、origin（纬度,经度）、gps_direction、radius、speed（m/s）、point_list（≤25 轨迹点）、coord_type、ret_coordtype、ext_info（位掩码：0x01 session / 0x02 红绿灯 / 0x04 电子眼 / 0x08 动态事件未上线 / 0x10 车信）、specify_linkid。
  - 返回含电子眼段 `type / speed_limit(km/h) / priority / position / linkid`。
- 【确认】**其 `speed_limit` 仅在电子眼返回段**；返回结构未见 `speed_limit_type` / `road_name` / `road_grade` / `link_id` 等道路级字段 → **提供的是电子眼限速，非完整道路级限速**。
- 【待确认】该 HTTP 服务的个人开通条件、免费额度、具体计费（有配额体系，可能比 WebSocket 高级服务更易接入，但需确认）。

## 2. 高德

- 【确认】存在技术服务使用许可协议 https://lbs.amap.com/pages/authorization ；基础服务计费说明 https://lbs.amap.com/pages/base_service_price （按账号权限计费，月配额超限后消耗流量包/余额）；服务升级页 https://lbs.amap.com/upgrade 给出基础价格量级（如 30 元/万次、3 元/万次等档位）。
- 【确认】个人认证与企业认证开发者的服务调用量有差别（需更高调用要升级账号）。
- 【参考】第三方（知乎）称高德/百度/腾讯均要求商用授权，高德技术服务许可约 5 万/年量级——**非官方最终依据**，确切金额与是否覆盖导航 SDK 需官方确认。
- 【待确认】导航 SDK（含智能巡航）是否需单独商用授权、个人非商用能否使用、确切价格、是否允许独立测速仪场景与隐藏地图 UI 的合规性。

## 3. 腾讯（有限调查）

- 【确认】存在 Android/iOS 导航 SDK（https://lbs.qq.com/mobile/AndroidNavigationX/guide/summary ）：路径规划、路况更新、导航信息回调、导航事件回调、自定义 UI。
- 【确认】导航产品页 https://lbs.qq.com/navigation/ 营销文案提到"路口、电子眼、**限速**、红绿灯倒计时等关键信息实时展示"。
- 【待确认】是否有**公开的道路级限速查询接口**、是否有**无路线巡航模式**、导航 SDK 是否透出**可编程的道路级限速回调**（而非仅 UI 播报）：本轮未在公开文档找到明确接口，列为待验证。
- 结论：腾讯本轮证据不足以认定其提供前方道路级限速数据；不作为首选。

## 4. 阻塞性结论

1. **最高优先级阻塞**：百度超视距巡航是高级服务，需工单开通；个人非商用能否开通、具体计费、商用展示许可均未公开 → **必须先向百度官方确认，再谈 Demo**。
2. 导航巡航 additionally 受"公版路线规划缺字段、需商务合作特定版本"限制。
3. 若目标只是"电子眼限速播报"，百度 HTTP 小客车巡航API 可能更易接入，但**不满足完整道路级限速**这一核心需求。

## 5. 给百度技术支持的咨询问题清单（工单用）

1. 个人认证开发者（非企业）能否申请开通"超视距巡航"WebSocket 服务？是否需要企业主体？
2. 开通是否需要人工审批？需提交哪些应用信息/使用场景？审批周期？
3. 是否有免费测试额度/试用期？正式计费方式（按设备/连接时长/请求次数/数据量）与单价？
4. 并发连接数限制？同一 AK 可绑定多少 entity_id？
5. 是否允许个人用于自有非商业 App？是否允许将数据经自有后端转发到 Android 客户端？
6. 是否允许将道路级限速数据用于独立测速仪 UI（无地图展示）？商业化发布需何种授权？
7. WebSocket 服务端地址（wss://）、心跳/重连/超时机制、完整错误码文档能否提供？
8. 自由巡航是否要求车辆处于移动状态才开始下发数据？首次连接后客户端需发送什么？
9. 导航巡航：公版路线规划缺失哪些字段？获取"特定版本"路线数据的商务流程与条件？
10. 红绿灯倒计时等子能力是否需单独工单/授权？
11. "小客车巡航API"（HTTP）与"超视距巡航"（WebSocket）在道路级限速能力上的差异？前者是否含道路级 speed_limit？
12. 技术服务授权（5 万/年）与超视距巡航调用计费的关系？扶摇计划是否适用于个人/初创？

## 6. 来源

- 百度使用准备：https://lbs.baidu.com/docs/webapi?title=3185
- 百度协议：https://lbs.baidu.com/docs/webapi?title=bvr/cruisebrv/api
- 百度概览：https://lbs.baidu.com/docs/webapi?title=bvr/cruisebrv/base
- 百度技术服务授权：https://lbsyun.baidu.com/cashier/auth
- 百度授权 FAQ：https://lbsyun.baidu.com/index.php?title=模板:FAQ-authorization
- 百度配额：https://lbs.baidu.com/cashier/quota
- 百度小客车巡航概览：https://lbs.baidu.com/docs/webapi?title=api_cruise/passenger-car-cruise
- 百度小客车巡航接口：https://lbs.baidu.com/docs/webapi?title=api_cruise/passenger-car-cruise-base
- 高德许可协议：https://lbs.amap.com/pages/authorization
- 高德计费：https://lbs.amap.com/pages/base_service_price
- 高德服务升级：https://lbs.amap.com/upgrade
- 腾讯导航 SDK：https://lbs.qq.com/mobile/AndroidNavigationX/guide/summary
- 腾讯导航产品：https://lbs.qq.com/navigation/