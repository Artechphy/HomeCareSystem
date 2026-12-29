# M2 预约派单与时间窗口 · 后端与接口

[团队导航](../README.md) · [开发入口](00-START-HERE.md) · [页面与交互](05-frontend-design.md)

## 预约编排

ReservationController → DispatchService → AvailabilityMapper / AssignmentMapper。requestId 按老人唯一，排序后的服务明细、报价、时间与备注相同返回原结果，冲突拒绝。重试使用专用 retry，先锁定预约行并校验 NO_CANDIDATE。前端试算不锁资源，提交时服务端重新核价，价格不一致要求重新确认。不可把 availableSummary 解析为排班。

### 资源与事务

1. M1 查询上架及 ACTIVE，取所有技能集合交集。AvailabilityService 将相邻可用时段合并后检查整窗覆盖。临时与合同都校验双方既有占用。具体算法见 [ADR-005](../../../../../docs/decisions/ADR-005-dispatch-algorithm.md)。
2. 写预约与服务快照。按排名对每个候选建 JDBC 保存点，锁相关可用行并复核。写 ACTIVE 指派，调用 TimeResourceFacade.lockAll，按日期、账号、起点顺序插双方记录。相同 key 且完全相同锁返回成功，已释放的 key 不复活。
3. 仅对占用阶段的 23P01 回滚至候选保存点，清理相关缓存。老人冲突整笔失败，劳务冲突换下一人。不要捕获已标记整笔 rollback-only 的内部事务后继续。建单异常整笔回滚。建单由 M3 回查 ReservationFacade.assignment 并核验 holds，回填 order_id 后置 MATCHED。无人则持久化 NO_CANDIDATE，返回 200 和状态。
4. 退单按预约、指派、工单顺序锁定，M3.cancel 条件更新成功后释放，用新 assignmentId 重派。退单人员响应只含原指派，不暴露新劳务。撤回可用时间先锁同一可用行，存在覆盖中的有效任务则拒绝。

### 到账记录

每分钟扫描未终结指派，按 Key 读取 M3.evidence。COMPLETED 且无异常，按 Σ(约定分钟 × 预约时薪) / 60 最后 HALF_UP 至分。R1 为 86.67 元。曾有异常或 TERMINATED 建 PENDING，平台逐单确认金额与原因，同额 RECORDED、改额 ADJUSTED，禁止再次调整已结记录。取消不结算。按工单、指派分别唯一，状态回写和结算同事务，故障下次重试。

## HTTP 清单

老、劳、管分别代表 ELDER、WORKER、ADMIN。全部表示三角色已登录，仍须校验资源归属。除认证入口外写操作校验 ACTIVE。分页结果含 items、total、page、pageSize。路径和请求体见 [OpenAPI](../../../../../harness/tests/contracts/openapi/home-care.json)，[客户端类型](../../../../../harness/tests/contracts/typescript/client.ts) 中 Record 写作 FulfillmentRecord。

| 方法与路径 | 角色 | 用途 | 请求体 | data |
| --- | --- | --- | --- | --- |
| `GET /api/m2/availability` | 劳/管 | 可用时段 | — | AvailabilityPage |
| `POST /api/m2/availability` | 劳 | 发布时段 | Window | Availability |
| `DELETE /api/m2/availability/{availabilityId}` | 劳 | 撤回未占用时段 | — | Availability |
| `GET /api/m2/slots` | 全部 | 个人或监管日历 | — | SlotPage |
| `POST /api/m2/reservations/preview` | 老 | 试算费用与可匹配性 | Draft | Quote |
| `POST /api/m2/reservations` | 老 | 提交并自动派单 | Submit | Reservation |
| `GET /api/m2/reservations` | 老/管 | 预约列表 | — | ReservationPage |
| `GET /api/m2/reservations/{reservationId}` | 老/管 | 预约详情 | — | Reservation |
| `GET /api/m2/reservations/{reservationId}/assignments` | 管 | 指派历史 | — | Assignment[] |
| `POST /api/m2/reservations/{reservationId}/retry` | 老 | 无人时重试 | — | Reservation |
| `POST /api/m2/reservations/{reservationId}/cancel` | 老 | 取消未开工预约 | Reason | Reservation |
| `POST /api/m2/assignments/{assignmentId}/return` | 劳 | 退单并重派 | Reason | Assignment |
| `GET /api/m2/settlements` | 管 | 待复核按次明细 | — | OnceReviewPage |
| `POST /api/m2/settlements/{settlementId}/review` | 管 | 按次复核 | Review | Bill |

## 错误与恢复

| 业务码 / HTTP | 触发条件 | 客户端动作 |
| --- | --- | --- |
| 12001 / 400 | 窗口、重复项目或时长和无效 | 回到编辑 |
| 12002 / 404 | 预约不存在 | 刷新 |
| 12003 / 409 | 本人冲突或可用时段已占 | 提示日期，不擅改时间 |
| 12004 / 409 | 内部强制匹配无候选 | 常规创建改呈 NO_CANDIDATE |
| 12005 / 409 | 并发状态已变化 | 查最新状态 |
| 12006 / 409 | 请求键不同载荷或报价失效 | 重新确认并换键 |
| 12007 / 409 | 退单或复核状态不允许 | 刷新并展示原因 |

通用错误遵循[共享信封](../../../../../docs/contracts/shared/shared-contract.md)。401 清理登录态，403 清除敏感缓存，未知写入结果先查原资源和业务键。
