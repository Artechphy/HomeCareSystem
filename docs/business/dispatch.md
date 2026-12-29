# M2 预约派单与时间窗口 · 业务设计

> 原始详细设计整合。规则状态见 [决策](../decisions/README.md)，实际完成情况见 [状态](../../harness/status.md)。具体接口以工程 Controller、Java 契约为准，详细设计中的规划接口见历史设计。

## 已确认的界面与交互设计

[安居照护三端 UI 设计 V1](../design/three-portals.md) · 场景 25。相邻任务在日历中提示衔接风险。沿用左闭右开的时间窗口，11:00 结束与 11:00 开始可相邻，不强制增加通勤缓冲，不虚构路程。

## 目标与用例

临时需求必须在老人指定的完整窗口内落地。先识别不可派原因，再排序，冲突时不可擅自平移窗口。

## 详细用例

| 编号及参与方 | 触发和前置 | 正常操作与结果 | 备选或失败 |
| --- | --- | --- | --- |
| D1 劳务 | 有至少一项技能 | 发布日期及起止时刻，确认自动接单 | 重叠拒绝，已占用禁止撤回 |
| D2 老人 | 选中上架服务 | 编辑项目分钟，预览人数和总价，确认后派单 | 目录变价重新报价，时间不足不提交 |
| D3 系统 | 预约已提交 | 取技能交集、过滤、排序，锁双方并建单 | 竞争失败换候选，无人保留原需求 |
| D4 劳务 | 本人待上门临时单 | 提交退单原因，取消并释放，重新匹配 | 已签到拒绝，无人通知老人 |
| D5 老人 | 未开工 | 取消预约或对无人预约重试 | 已开工转履约异常 |
| D6 平台 | M3 结果可读 | 完成单按报价入账，异常待复核 | 重复处理只返回原记录 |

## 质量要求

对同人同一时刻，任意来源的有效占用不超过一条。固定输入排序可复现。输出可解释的候选排除原因，老人不可见他人具体行程。

实现时以本人身份和资源归属为准。列表默认每页 20 条，最大 100。金额按元保留两位。错误可追踪，日志排除凭据、服务码及详细住址。功能与异常分别映射到[验收](../../harness/acceptance/README.md)。

## 业务流程与状态

```mermaid
flowchart TD
 A[老人预览] --> B[服务与技能交集]
 B --> C[筛完整可用时间与冲突]
 C --> D[确定性排序]
 D --> E{还有候选}
 E -->|有| F[事务锁双方及建单]
 F -->|劳务竞争失败| E
 F -->|成功| G[确认安排]
 E -->|无| H[保留需求等老人选择]
 G -->|开工前退单| I[取消旧单释放并排除此人]
 I --> B
```

```mermaid
stateDiagram-v2
 [*] --> PENDING_MATCH
 PENDING_MATCH --> MATCHED: 原子建单成功
 PENDING_MATCH --> NO_CANDIDATE: 候选耗尽
 NO_CANDIDATE --> PENDING_MATCH: 本人重试
 MATCHED --> PENDING_MATCH: 退单
 MATCHED --> FINISHED: 完成或终止
 MATCHED --> CANCELLED: 开工前取消
 NO_CANDIDATE --> CANCELLED: 撤销
 PENDING_MATCH --> CANCELLED: 撤销
```

预约与指派分离。一次退单结束一条 ACTIVE 指派，记录 RETURNED，之后同一预约不得再给此人。主动取消置 CANCELLED，完结置 FINISHED。履约终止不自动结算。资源历史保留，撤销只把 LOCKED 改 RELEASED。

## 数据模型与约束

[完整 DDL](../../harness/tests/contracts/database/m2_dispatch/01_schema.sql) · [种子](../../harness/tests/contracts/database/m2_dispatch/02_seed.sql)

R1 → A1 → O1，80 分钟保洁与 40 分钟洗护合计 120 分钟。R2 在 07:00 无可用人员。锁表按 owner_id 做范围排他，owner_role 区分同次上门双方。预约行不冗余保存当前劳务，查询有效指派。

```mermaid
erDiagram
 m1_user ||..o{ m2_availability : publishes
 m2_reservation ||--|{ m2_reservation_service : items
 m2_reservation ||--o{ m2_assignment : attempts
 m2_assignment ||..o{ m2_time_window_slot : occupies
 m4_occurrence ||..o{ m2_time_window_slot : occupies
 m2_assignment ||--o| m2_once_settlement : pays
 m3_work_order ||..o| m2_once_settlement : evidence
```

具体字段、物理约束与索引应以 [实际 SQL](../../backend/src/main/resources/db/dispatch/) 为准；原始字段字典保存在 [历史设计](../../archive/design/baseline/development-design/m2-dispatch/03-data-model.md)。

## 执行规则与依赖

## 预约编排

ReservationController → DispatchService → AvailabilityMapper / AssignmentMapper。requestId 按老人唯一，排序后的服务明细、报价、时间与备注相同返回原结果，冲突拒绝。重试使用专用 retry，先锁定预约行并校验 NO_CANDIDATE。前端试算不锁资源，提交时服务端重新核价，价格不一致要求重新确认。不可把 availableSummary 解析为排班。

### 资源与事务

1. M1 查询上架及 ACTIVE，取所有技能集合交集。AvailabilityService 将相邻可用时段合并后检查整窗覆盖。临时与合同都校验双方既有占用。具体算法见 [ADR-005](../decisions/ADR-005-dispatch-algorithm.md)。
2. 写预约与服务快照。按排名对每个候选建 JDBC 保存点，锁相关可用行并复核。写 ACTIVE 指派，调用 TimeResourceFacade.lockAll，按日期、账号、起点顺序插双方记录。相同 key 且完全相同锁返回成功，已释放的 key 不复活。
3. 仅对占用阶段的 23P01 回滚至候选保存点，清理相关缓存。老人冲突整笔失败，劳务冲突换下一人。不要捕获已标记整笔 rollback-only 的内部事务后继续。建单异常整笔回滚。建单由 M3 回查 ReservationFacade.assignment 并核验 holds，回填 order_id 后置 MATCHED。无人则持久化 NO_CANDIDATE，返回 200 和状态。
4. 退单按预约、指派、工单顺序锁定，M3.cancel 条件更新成功后释放，用新 assignmentId 重派。退单人员响应只含原指派，不暴露新劳务。撤回可用时间先锁同一可用行，存在覆盖中的有效任务则拒绝。

### 到账记录

每分钟扫描未终结指派，按 Key 读取 M3.evidence。COMPLETED 且无异常，按 Σ(约定分钟 × 预约时薪) / 60 最后 HALF_UP 至分。R1 为 86.67 元。曾有异常或 TERMINATED 建 PENDING，平台逐单确认金额与原因，同额 RECORDED、改额 ADJUSTED，禁止再次调整已结记录。取消不结算。按工单、指派分别唯一，状态回写和结算同事务，故障下次重试。

接口语义由 [共享契约](../../harness/tests/contracts/openapi/home-care.json) 与 [模块源码](../../backend/src/main/java/com/homecare/) 交叉确认；接口表为原设计参考，实际接口以源码为准。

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

通用错误遵循[共享信封](../contracts/shared/shared-contract.md)。401 清理登录态，403 清除敏感缓存，未知写入结果先查原资源和业务键。

## 页面与交互

## 主路径线框

```text
[1 选项目] → [2 时间与分钟数] → [3 确认]
保洁 80 分 + 洗护 40 分          合计 120 分
12/07  09:00–11:00    预估 ¥86.67    [确认预约]
[我的预约]  查看工单 / 取消 / 原时间重试
```

| 角色和页面 | 组件与数据 | 操作、校验及跳转 | 空态或冲突处理 |
| --- | --- | --- | --- |
| 老 组合预约 | ReservationWizard · services/quote/reserve | 正整数分钟，显示总和差额，核对后复用 requestId | 无人保留原时间，冲突返回编辑 |
| 老 预约记录 | ReservationList · reservations/retry/cancel | 状态卡，取消需填原因，跳 M3 | 无记录回大厅 |
| 劳 时间管理 | AvailabilityEditor · availability/offer/withdraw | 同日、正区间，明确自动接单，撤回二次确认 | 被占时显示不可撤回 |
| 劳 退单 | ReturnDialog · giveBack | 从临时工单带 visitId，理由必填 | 已开工转异常 |
| 全部 服务日历 | SlotCalendar · slots | 按日显示本人锁，管理员按 ownerId 查看 | 无安排展示可预约提示 |
| 管 派单监控 | AssignmentDrawer · assignments | 查看分数、排除原因与历史 | 未匹配展示重试条件 |
| 管 按次复核 | ReviewOnce · onceReviews/reviewOnce | 核对原额、凭证、非负金额与依据 | 复核冲突禁止重复提交 |

共用交互见 [产品](../product.md)。

## 验收依据

联合场景见 [验收入口](../../harness/acceptance/README.md)，模块原始测试矩阵见 [历史测试设计](../../archive/design/baseline/development-design/m2-dispatch/06-test-design.md)。
