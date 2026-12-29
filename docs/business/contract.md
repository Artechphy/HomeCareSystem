# M4 长期合同与周期薪资 · 业务设计

> 原始详细设计整合。规则状态见 [决策](../decisions/README.md)，实际完成情况见 [状态](../../harness/status.md)。具体接口以工程 Controller、Java 契约为准，详细设计中的规划接口见历史设计。

## 已确认的界面与交互设计

[安居照护三端 UI 设计 V1](../design/three-portals.md) · 场景 15、16。双方已批准的单日请假在改约、暂停和恢复后继续有效，双方明确撤销后方可恢复该日安排。排期预览与实际建单均排除请假日，保留请假记录，不产生该日有效工单和资源锁。第一轮 E5 已发现实现偏差，待修复。

## 目标与用例

稳定服务关系只需约定一次。双方确认前完整看到发生日期、跳过的短月、工作内容、金额和冲突，不默认改变任何人的时间。

## 详细用例

| 编号及参与方 | 触发和前置 | 正常操作与结果 | 备选或失败 |
| --- | --- | --- | --- |
| C1 老人或劳务 | 选定对方 | 发出有期限的条款并预览，发起即记录本人同意 | 被拒绝后重新提议 |
| C2 对方 | 版本仍待确认 | 确认后全期锁定、全部建单、生效 | 任一冲突撤销本次确认事务并返回冲突日 |
| C3 双方 | 有效合同 | 对未来暂停、恢复、变更或单日请假达成一致 | 无法替换时保留旧约 |
| C4 双方 | 期满或申请解除 | 保留历史，续约另建关联新合同 | 已开工部分继续履约 |
| C5 平台 | 自然月结束 | 对照计划和实绩，正常登记固定额 | 差异待复核并保留调整依据 |

## 质量要求

全期排期、双锁与批量建单同事务。重复表决、重复结算无重复数据。任何重排不能影响当下服务和既往凭证。

实现时以本人身份和资源归属为准。列表默认每页 20 条，最大 100。金额按元保留两位。错误可追踪，日志排除凭据、服务码及详细住址。功能与异常分别映射到[验收](../../harness/acceptance/README.md)。

## 业务流程与状态

```mermaid
flowchart TD
 A[发起并确认条款] --> B[展示全期与跳过月份]
 B --> C{对方同意}
 C -->|否| R[拒绝并保留记录]
 C -->|是| D[逐日生成发生项]
 D --> E[共享双锁]
 E --> F[批量工单]
 F --> G[生效]
 E -->|冲突| H[整批回滚]
 F -->|失败| H
 G --> I[按月核对履约与差异]
```

```mermaid
stateDiagram-v2
 [*] --> PENDING_CONFIRM
 PENDING_CONFIRM --> ACTIVE: 全期成功
 PENDING_CONFIRM --> REJECTED: 拒签
 ACTIVE --> ACTIVE: 改约或请假
 ACTIVE --> PAUSED: 双方暂停
 PAUSED --> ACTIVE: 重排恢复
 ACTIVE --> TERMINATED: 解除
 PAUSED --> TERMINATED: 解除
 ACTIVE --> EXPIRED: 期满
 PAUSED --> EXPIRED: 期满
```

变更请求有独立 PENDING、ACCEPTED、REJECTED 状态。每一合同仅一条待决请求，提案不改当前合同。对方反对写拒绝结果，旧签名不能复用。续约通过 renewedFrom 指向原合同，另走双方确认。期满不覆盖提前解除。

## 数据模型与约束

[完整 DDL](../../harness/tests/contracts/database/m4_contract/01_schema.sql) · [种子](../../harness/tests/contracts/database/m4_contract/02_seed.sql)

C1 合同期为 2027 年 1 月，P1 每周一 09:00–11:00，生成 V1–V4，对应 O2–O5。H1 记录双方签约决定。B2 为 2800 元待核计划，只有复核或月结后才计入已登记金额。

```mermaid
erDiagram
 m4_service_contract ||--|{ m4_recurring_plan : versions
 m4_recurring_plan ||--o{ m4_recurring_plan_weekday : weekly
 m4_recurring_plan ||--|{ m4_contract_service : details
 m4_recurring_plan ||--o{ m4_occurrence : expands
 m4_service_contract ||--|{ m4_change : requests
 m4_change ||--o{ m4_confirmation : votes
 m4_service_contract ||--o{ m4_period_settlement : periods
 m4_period_settlement ||--o{ m4_adjustment : audit
```

具体字段、物理约束与索引应以 [实际 SQL](../../backend/src/main/resources/db/agreement/) 为准；原始字段字典保存在 [历史设计](../../archive/design/baseline/development-design/m4-contract/03-data-model.md)。

## 执行规则与依赖

## 条款和排期

ContractController → AgreementService。通过历史工单选对方，老人也可从 M1 活跃技能列表选人。按 initiatorId、requestId 防重，合同双方身份从登录上下文和对方 ID 推导。提交即创建 PROPOSED 条款和 SIGN 请求，写本人同意。对方拒绝后按新条款重提。拒绝过期、空计划、无效服务和不具备全部技能的人员。

ScheduleExpander 采用 [ADR-006](../decisions/ADR-006-contract-scheduling.md)。预览只读，最终确认重新校验。按 changeId 锁请求并锁合同，已完成的同决定返回既有结果，反向决定拒绝。写第二票、发生项、锁、工单和合同状态均在同一事务。ContractFacade.occurrence 必须能在本事务读到刚生成的记录，不能要求先提交 ACTIVE。仅允许本次已双签请求授权的预生效来源。失败回退第二票，保留初始提案。

### 变更

- AMEND 复制完整新条款。先预览排除自身待撤销占用后的新窗口，生效事务先取消受影响的待上门工单、释放双方、标旧发生项 CANCELLED，再缩短旧版本或整段 SUPERSEDED。创建新版本及新标识，重新占用建单。重排失败由事务恢复旧安排。
- PAUSE 停止未来安排，RESUME 复制条款为新版本重新展开。LEAVE 只取消指定日，TERMINATE 停止未来安排。生效日之前及已开工均不重写。计划、确认、调整记录不删除。
- 每日上海零点幂等标记到期。按发生项查询 M3，完成或终止标 FINISHED，实际结果以 Evidence 为准。

### 固定月薪

PayrollService 按合同和自然月创建 PENDING。次月初或管理员补跑时匹配每个应执行发生项与履约凭证。首尾不足整月、月内调薪、暂停、请假、提前解除、未决、缺勤、异常或证据缺失写 differences，保留月初适用约定额，缺月初版本用该月首个适用额。正常且无差异转 RECORDED。不得按缺少次数自动扣减。

复核锁账单和对应凭证，存在未决工单或争议时拒绝结案。平台输入最终金额及理由，原额转 RECORDED，变化转 ADJUSTED，同事务追加 m4_adjustment。结案后重复跑批只读。只允许一次最终复核，不能改写历史台账。

接口语义由 [共享契约](../../harness/tests/contracts/openapi/home-care.json) 与 [模块源码](../../backend/src/main/java/com/homecare/) 交叉确认；接口表为原设计参考，实际接口以源码为准。

## 错误与恢复

| 业务码 / HTTP | 触发条件 | 客户端动作 |
| --- | --- | --- |
| 14001 / 404 | 合同或变更不存在 | 刷新 |
| 14002 / 409 | 状态、版本、表决冲突 | 加载当前版本 |
| 14003 / 409 | 排期冲突 | 按 data.conflicts 显示日期并提议修订 |
| 14004 / 400 | 非法周期或零发生项 | 回到规则编辑 |
| 14005 / 409 | 薪资周期未结束或凭证未决 | 待处理完再复核 |

通用错误遵循[共享信封](../contracts/shared/shared-contract.md)。401 清理登录态，403 清除敏感缓存，未知写入结果先查原资源和业务键。

## 页面与交互

## 主路径线框

```text
[对方] [服务与分钟] [每周 / 每月] [固定月薪]
预览  1/04 · 1/11 · 1/18 · 1/25         ¥2800
[发起] → [对方核对全部日期] → [确认] [拒绝]
[合同详情]  计划  变更记录  月薪差异
```

| 角色和页面 | 组件与数据 | 操作、校验及跳转 | 空态或冲突处理 |
| --- | --- | --- | --- |
| 双方 协商 | TermsEditor · preview/propose | 双方固定、起止日期、周几或月日、项目分钟与非负月薪 | 短月列明跳过，零次禁签 |
| 双方 确认 | ConsentCard · changes/schedule/decide | 显示全期、金额、版本和已投票人，确认二次提示 | 冲突列出日期，保留原提案 |
| 全部 合同和周期日历 | ContractDetail · docs/contracts/occurrences | 按日期定位，点击 orderId 到 M3，管理只读 | 无安排显示暂停、请假或到期原因 |
| 双方 变更 | ChangeEditor · change | 指定生效日和原因，改约比较前后，续约另发起 | 待决时不重复提交 |
| 全部 工资详情 | PayrollList · payroll | 原额、调整额、差异与状态分列 | 未核月份显示待核，不计收入 |
| 管 复核 | PayrollReview · closeMonth/reviewMonth | 月初日期，核凭证，金额和理由必填 | 未决争议禁结，冲突重读 |

共用交互见 [产品](../product.md)。

## 验收依据

联合场景见 [验收入口](../../harness/acceptance/README.md)，模块原始测试矩阵见 [历史测试设计](../../archive/design/baseline/development-design/m4-contract/06-test-design.md)。
