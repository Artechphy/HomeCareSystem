# M4 长期合同与周期薪资 · 后端与接口

[团队导航](../README.md) · [开发入口](00-START-HERE.md) · [页面与交互](05-frontend-design.md)

## 条款和排期

ContractController → AgreementService。通过历史工单选对方，老人也可从 M1 活跃技能列表选人。按 initiatorId、requestId 防重，合同双方身份从登录上下文和对方 ID 推导。提交即创建 PROPOSED 条款和 SIGN 请求，写本人同意。对方拒绝后按新条款重提。拒绝过期、空计划、无效服务和不具备全部技能的人员。

ScheduleExpander 采用 [ADR-006](../../../../../docs/decisions/ADR-006-contract-scheduling.md)。预览只读，最终确认重新校验。按 changeId 锁请求并锁合同，已完成的同决定返回既有结果，反向决定拒绝。写第二票、发生项、锁、工单和合同状态均在同一事务。ContractFacade.occurrence 必须能在本事务读到刚生成的记录，不能要求先提交 ACTIVE。仅允许本次已双签请求授权的预生效来源。失败回退第二票，保留初始提案。

### 变更

- AMEND 复制完整新条款。先预览排除自身待撤销占用后的新窗口，生效事务先取消受影响的待上门工单、释放双方、标旧发生项 CANCELLED，再缩短旧版本或整段 SUPERSEDED。创建新版本及新标识，重新占用建单。重排失败由事务恢复旧安排。
- PAUSE 停止未来安排，RESUME 复制条款为新版本重新展开。LEAVE 只取消指定日，TERMINATE 停止未来安排。生效日之前及已开工均不重写。计划、确认、调整记录不删除。
- 每日上海零点幂等标记到期。按发生项查询 M3，完成或终止标 FINISHED，实际结果以 Evidence 为准。

### 固定月薪

PayrollService 按合同和自然月创建 PENDING。次月初或管理员补跑时匹配每个应执行发生项与履约凭证。首尾不足整月、月内调薪、暂停、请假、提前解除、未决、缺勤、异常或证据缺失写 differences，保留月初适用约定额，缺月初版本用该月首个适用额。正常且无差异转 RECORDED。不得按缺少次数自动扣减。

复核锁账单和对应凭证，存在未决工单或争议时拒绝结案。平台输入最终金额及理由，原额转 RECORDED，变化转 ADJUSTED，同事务追加 m4_adjustment。结案后重复跑批只读。只允许一次最终复核，不能改写历史台账。

## HTTP 清单

老、劳、管分别代表 ELDER、WORKER、ADMIN。全部表示三角色已登录，仍须校验资源归属。除认证入口外写操作校验 ACTIVE。分页结果含 items、total、page、pageSize。路径和请求体见 [OpenAPI](../../../../../harness/tests/contracts/openapi/home-care.json)，[客户端类型](../../../../../harness/tests/contracts/typescript/client.ts) 中 Record 写作 FulfillmentRecord。

| 方法与路径 | 角色 | 用途 | 请求体 | data |
| --- | --- | --- | --- | --- |
| `POST /api/m4/contracts/preview` | 老/劳 | 签约前试排 | Proposal | Schedule |
| `POST /api/m4/contracts` | 老/劳 | 发起或续约 | Proposal | Contract |
| `GET /api/m4/contracts` | 全部 | 合同列表 | — | ContractPage |
| `GET /api/m4/contracts/{contractId}` | 全部 | 合同详情 | — | Contract |
| `GET /api/m4/contracts/{contractId}/occurrences` | 全部 | 排期明细 | — | OccurrencePage |
| `GET /api/m4/contracts/{contractId}/changes` | 全部 | 变更及确认历史 | — | Change[] |
| `POST /api/m4/contracts/{contractId}/changes` | 老/劳 | 提议变更 | Amend | Change |
| `GET /api/m4/changes/{changeId}/preview` | 老/劳 | 预览变更影响 | — | Schedule |
| `POST /api/m4/changes/{changeId}/decision` | 老/劳 | 表决并执行 | Approval | Contract |
| `GET /api/m4/settlements` | 全部 | 月薪与差异 | — | PayrollPage |
| `POST /api/m4/contracts/{contractId}/close-month` | 管 | 月末核算或补跑 | CloseMonth | Payroll |
| `POST /api/m4/settlements/{settlementId}/review` | 管 | 复核并记录调整 | Review | Payroll |

## 错误与恢复

| 业务码 / HTTP | 触发条件 | 客户端动作 |
| --- | --- | --- |
| 14001 / 404 | 合同或变更不存在 | 刷新 |
| 14002 / 409 | 状态、版本、表决冲突 | 加载当前版本 |
| 14003 / 409 | 排期冲突 | 按 data.conflicts 显示日期并提议修订 |
| 14004 / 400 | 非法周期或零发生项 | 回到规则编辑 |
| 14005 / 409 | 薪资周期未结束或凭证未决 | 待处理完再复核 |

通用错误遵循[共享信封](../../../../../docs/contracts/shared/shared-contract.md)。401 清理登录态，403 清除敏感缓存，未知写入结果先查原资源和业务键。
