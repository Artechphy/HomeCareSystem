# M3 统一工单与双方履约 · 业务设计

> 原始详细设计整合。规则状态见 [决策](../decisions/README.md)，实际完成情况见 [状态](../../harness/status.md)。具体接口以工程 Controller、Java 契约为准，详细设计中的规划接口见历史设计。

## 已确认的界面与交互设计

[安居照护三端 UI 设计 V1](../design/three-portals.md) · 场景 26。无法出示或核验服务码时，提供异常登记、人工核实和处理进度入口。核实过程保留事实与处理记录，禁止直接签到、代签到或补造履约时长。

## 目标与用例

两条来源需要统一的上门凭证。签到只证明持码到达，服务内容、实际时间和老人最终确认分别留证。

## 详细用例

| 编号及参与方 | 触发和前置 | 正常操作与结果 | 备选或失败 |
| --- | --- | --- | --- |
| F1 M2/M4 | 来源有效且已双锁 | 校验发生项，建单、初始化履约、写首事件 | 重放返回原单，内容冲突整批回滚 |
| F2 老人和劳务 | 本人待上门工单 | 老人取码，指定人员现场输入，系统核验并记时 | 失效可刷新，不展示正确值 |
| F3 劳务 | 已签到且达到约定结束 | 输入内容签退，按实际时间计算分钟 | 提前拒绝，超时留异常 |
| F4 老人 | 待确认 | 查服务记录，确认后可单独评价 | 提出异议转平台，不结算 |
| F5 平台 | 存在未决异常 | 核实原始证据、填写理由、恢复确认或终止 | 缺少有效签退不能直接完成 |
| F6 结算模块 | 按发生标识读取 | 返回状态、实耗、评价、异常类别 | 缺凭证不按正常完成处理 |

## 质量要求

任何建单只初始化一份履约记录。服务码不写日志或工单列表。状态更改、时间记录和事件日志原子提交。

实现时以本人身份和资源归属为准。列表默认每页 20 条，最大 100。金额按元保留两位。错误可追踪，日志排除凭据、服务码及详细住址。功能与异常分别映射到[验收](../../harness/acceptance/README.md)。

## 业务流程与状态

```mermaid
sequenceDiagram
 participant S as 来源模块
 participant M as 工单服务
 participant E as 老人
 participant W as 劳务
 participant A as 平台
 S->>M: 传 Visit 与锁定依据
 M-->>S: 返回 orderId
 E->>M: 当天申请短期服务码
 E-->>W: 现场出示
 W->>M: 输入并签到
 W->>M: 提交服务内容并签退
 alt 认可
 E->>M: 确认完成，可另作评价
 else 有异议
 E->>M: 填写异议
 A->>M: 审核恢复待确认或终止
 end
 S->>M: 读取履约凭证
```

```mermaid
stateDiagram-v2
 [*] --> PENDING_VISIT
 PENDING_VISIT --> IN_SERVICE: 核码
 PENDING_VISIT --> CANCELLED: 来源方撤销
 PENDING_VISIT --> EXCEPTION: 缺勤或漏签
 IN_SERVICE --> PENDING_CONFIRM: 正常签退
 IN_SERVICE --> EXCEPTION: 履约异常
 PENDING_CONFIRM --> COMPLETED: 老人确认
 PENDING_CONFIRM --> EXCEPTION: 异议
 EXCEPTION --> PENDING_CONFIRM: 审核且凭证齐全
 EXCEPTION --> TERMINATED: 终止
```

## 完整转换矩阵

|当前状态|允许的动作、发起人和结果|
|---|---|
|PENDING_VISIT|本人老人取码不迁移。指派人员核码进入 IN_SERVICE。来源模块取消到 CANCELLED。未到达或漏签转 EXCEPTION|
|IN_SERVICE|指派人签退到 PENDING_CONFIRM，异常报告或偏差签退到 EXCEPTION|
|PENDING_CONFIRM|本人老人确认到 COMPLETED，双方或平台报异常到 EXCEPTION|
|EXCEPTION|管理员有有效签到签退及说明可转 PENDING_CONFIRM，不能继续则 TERMINATED|
|COMPLETED|仅本人老人一次评价，状态不变|
|CANCELLED、TERMINATED|只读，已取消重放取消可返回成功|

其余迁移一律拒绝。平台不代替老人确认。缺失凭证保留空值与原因，首版不补造历史时刻。

## 数据模型与约束

[完整 DDL](../../harness/tests/contracts/database/m3_fulfillment/01_schema.sql) · [种子](../../harness/tests/contracts/database/m3_fulfillment/02_seed.sql)

O1 连接 R1/A1，O2 连接 C1/P1/V1。预约历史允许多次指派，工单仅一张未取消。合同以发生项去重，订单包含服务名称和分钟快照，评级从已完成工单的独立记录聚合。

```mermaid
erDiagram
 m2_assignment |o..o| m3_work_order : temporary
 m4_occurrence |o..o| m3_work_order : recurring
 m3_work_order ||--|{ m3_work_order_service : contains
 m3_work_order ||--|| m3_fulfillment_record : evidence
 m3_work_order ||--|{ m3_transition : logs
 m3_work_order ||--o{ m3_exception : cases
 m3_work_order ||--o| m3_rating : review
```

两条虚线是互斥来源。校验 sourceType 和 planId 后再按对应来源查验，服务端拒绝跨来源拼接。

具体字段、物理约束与索引应以 [实际 SQL](../../backend/src/main/resources/db/fulfillment/) 为准；原始字段字典保存在 [历史设计](../../archive/design/baseline/development-design/m3-fulfillment/03-data-model.md)。

## 执行规则与依赖

## 写入顺序

OrderCommandService 实现 WorkOrderFacade。对每次请求先查幂等键，已存在比较摘要并返回原单，禁止重新激活旧单。新建时用 ReservationFacade.assignment 或 ContractFacade.occurrence 比对完整 Visit，再以 M1 校验身份、服务、技能及 M2.holds 检验双锁。按序写工单、名称快照、履约空行、初始事件。并发用 INSERT ... ON CONFLICT (idempotency_key) DO NOTHING RETURNING，未插入重新读取、核摘要。其他唯一冲突报错，批量调用与上游共用一个事务。

### 履约操作

FulfillmentService 锁工单行后重读角色、归属、状态和服务器时钟。核码策略见 [ADR-004](../decisions/ADR-004-checkin-verification.md)。失败计数要独立于错误响应提交，避免异常回滚计数。签退须到达约定结束时刻，并允许约定结束后的可配置宽限窗（`homecare.m3.checkout-grace-minutes`，默认 15 分钟）内正常签退转 `PENDING_CONFIRM`，超过宽限才登记 `OVERTIME` 异常；签退以 floor(实际秒数/60) 如实记录实耗，提交摘要去空白。更新状态、履约行和 m3_transition 同事务。只允许 SYSTEM 或当前真实用户作为事件操作者。TransitionHistory 展示脱敏原因，不返回服务码。

ExceptionService 对同单最多一条未决异常。异常期间禁止继续普通签到签退，未签到且已过结束时刻由定时扫描登记 ABSENT。TO_CONFIRM 需要完整原始履约，TERMINATE 保留已有记录并在同一事务内调用 `TimeResourceFacade.release` 释放对应双人时间锁。迟到和超时同时发生时主类优先 OVERTIME，理由中列出两项偏差。实际记录不可被裁决覆盖。

### 只读凭证

FulfillmentQueryService 实现 FulfillmentFacade。按 key 回传工单、实际时刻、所有异常类别和评分。contractEvidence 按约定服务日期落入 [from,to) 取数，缺失由 M4 对照计划识别。history 只计算 COMPLETED，评价均值按该劳务所有有效评分，熟悉度按双方共同完单数。无评分返回 reviews=0。

接口语义由 [共享契约](../../harness/tests/contracts/openapi/home-care.json) 与 [模块源码](../../backend/src/main/java/com/homecare/) 交叉确认；接口表为原设计参考，实际接口以源码为准。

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

通用错误遵循[共享信封](../contracts/shared/shared-contract.md)。401 清理登录态，403 清除敏感缓存，未知写入结果先查原资源和业务键。

## 页面与交互

## 主路径线框

```text
[今日任务]  09:00–11:00  保洁 + 洗护
老人  [获取服务码] → [查看实际记录] → [确认] [有异议]
劳务  [输入六位码] → [签到] → [填写内容] → [签退]
平台  [异常队列] → [证据时间线] → [退回确认 / 终止]
```

| 角色和页面 | 组件与数据 | 操作、校验及跳转 | 空态或冲突处理 |
| --- | --- | --- | --- |
| 全部 任务列表 | OrderList · orders/order | 按日期状态过滤，临时待上门可跳 M2 退单 | 无任务提示切换日期 |
| 老 服务码 | CodeCard · issueCode | 倒计时，离页立即清码，刷新废旧码 | 失效只提示重新获取 |
| 劳 打卡 | VisitActions · contact/checkIn/checkOut | 保持前导零，签退必填说明，服务端校时 | 错码不提示正确码，漏签转异常 |
| 老 完工与评价 | EvidenceView · record/complete/rate | 展示计划和实耗，确认与 1–5 星评价分开 | 未签退不开放确认 |
| 双方 异议 | IssueDialog · report/cases | 选异常类型和原因，查看处理结果 | 已有未决异常展示进度 |
| 管 事件审核 | CaseDrawer · cases/events/resolve | 审查时间线，必填裁决说明 | 凭证不足禁用退回确认 |

共用交互见 [产品](../product.md)。

## 验收依据

联合场景见 [验收入口](../../harness/acceptance/README.md)，模块原始测试矩阵见 [历史测试设计](../../archive/design/baseline/development-design/m3-fulfillment/06-test-design.md)。
