# M3 统一工单与双方履约 · 后端与接口

[团队导航](../README.md) · [开发入口](00-START-HERE.md) · [页面与交互](05-frontend-design.md)

## 写入顺序

OrderCommandService 实现 WorkOrderFacade。对每次请求先查幂等键，已存在比较摘要并返回原单，禁止重新激活旧单。新建时用 ReservationFacade.assignment 或 ContractFacade.occurrence 比对完整 Visit，再以 M1 校验身份、服务、技能及 M2.holds 检验双锁。按序写工单、名称快照、履约空行、初始事件。并发用 INSERT ... ON CONFLICT (idempotency_key) DO NOTHING RETURNING，未插入重新读取、核摘要。其他唯一冲突报错，批量调用与上游共用一个事务。

### 履约操作

FulfillmentService 锁工单行后重读角色、归属、状态和服务器时钟。核码策略见 [ADR-004](../../../../../docs/decisions/ADR-004-checkin-verification.md)。失败计数要独立于错误响应提交，避免异常回滚计数。签退以 floor(实际秒数/60) 写实耗，提交摘要去空白。更新状态、履约行和 m3_transition 同事务。只允许 SYSTEM 或当前真实用户作为事件操作者。TransitionHistory 展示脱敏原因，不返回服务码。

ExceptionService 对同单最多一条未决异常。异常期间禁止继续普通签到签退，未签到且已过结束时刻由定时扫描登记 ABSENT。TO_CONFIRM 需要完整原始履约，TERMINATE 保留已有记录。迟到和超时同时发生时主类优先 OVERTIME，理由中列出两项偏差。实际记录不可被裁决覆盖。

### 只读凭证

FulfillmentQueryService 实现 FulfillmentFacade。按 key 回传工单、实际时刻、所有异常类别和评分。contractEvidence 按约定服务日期落入 [from,to) 取数，缺失由 M4 对照计划识别。history 只计算 COMPLETED，评价均值按该劳务所有有效评分，熟悉度按双方共同完单数。无评分返回 reviews=0。

## HTTP 清单

老、劳、管分别代表 ELDER、WORKER、ADMIN。全部表示三角色已登录，仍须校验资源归属。除认证入口外写操作校验 ACTIVE。分页结果含 items、total、page、pageSize。路径和请求体见 [OpenAPI](../../../../../harness/tests/contracts/openapi/home-care.json)，[客户端类型](../../../../../harness/tests/contracts/typescript/client.ts) 中 Record 写作 FulfillmentRecord。

| 方法与路径 | 角色 | 用途 | 请求体 | data |
| --- | --- | --- | --- | --- |
| `GET /api/m3/orders` | 全部 | 工单列表 | — | VisitPage |
| `GET /api/m3/orders/{orderId}` | 全部 | 工单详情 | — | Visit |
| `GET /api/m3/orders/{orderId}/record` | 全部 | 履约凭证 | — | Record |
| `GET /api/m3/orders/{orderId}/events` | 全部 | 操作历史 | — | Audit[] |
| `POST /api/m3/orders/{orderId}/code` | 老 | 签发或刷新服务码 | — | Pass |
| `POST /api/m3/orders/{orderId}/check-in` | 劳 | 核码签到 | CheckIn | Visit |
| `POST /api/m3/orders/{orderId}/check-out` | 劳 | 提交服务结果 | Checkout | Visit |
| `POST /api/m3/orders/{orderId}/confirm` | 老 | 确认完成 | — | Visit |
| `POST /api/m3/orders/{orderId}/rating` | 老 | 独立评价 | Rating | Record |
| `POST /api/m3/orders/{orderId}/exceptions` | 老/劳/管 | 登记异常 | Issue | Case |
| `GET /api/m3/exceptions` | 全部 | 异常查询 | — | CasePage |
| `POST /api/m3/exceptions/{caseId}/resolve` | 管 | 异常裁决 | Decision | Case |

## 错误与恢复

| 业务码 / HTTP | 触发条件 | 客户端动作 |
| --- | --- | --- |
| 13001 / 404 | 工单不存在 | 刷新 |
| 13002 / 403 | 非参与方或未指派 | 移除工单详情 |
| 13003 / 409 | 重复签到签退 | 刷新原状态 |
| 13004 / 400 | 无效码、过期或失败超限 | 请老人重新取码 |
| 13005 / 409 | 来源、内容或锁不符 | 回滚并通知来源模块 |
| 13006 / 409 | 不在允许时间 | 展示允许操作时间 |
| 13007 / 409 | 非法跳转或未决异常 | 刷新状态 |
| 13008 / 409 | 重复评价 | 保留首次结果 |
| 13009 / 409 | 载荷冲突或重复有效单 | 停止重试并核对发生项 |

通用错误遵循[共享信封](../../../../../docs/contracts/shared/shared-contract.md)。401 清理登录态，403 清除敏感缓存，未知写入结果先查原资源和业务键。
