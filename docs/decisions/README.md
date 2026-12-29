# 设计决策

原始 ADR 保留评审状态、理由和替代方案。**已实现并通过自动化测试不等于小组全员已评审签认**，以下状态严格以源文件与成员签认记录为准；待确认项汇总见 [评审与签认索引](review.md) 与 [四成员签认核对清单](../../harness/acceptance/member-signoff.md)。

| 决策 | 状态 | 核心取舍、实装验证与待评审项 |
|---|---|---|
| [ADR-001](ADR-001-tech-stack.md) 技术栈 | Accepted（含版本微调待确认） | 单体、同一数据库、组件自动装配，已于 2026-12-22 完成前后端物理统一并稳定运行。实装 Spring Boot `3.2.5` 对初版设想 `3.3.x` 存在小版本差异，待全员签认确认 |
| [ADR-002](ADR-002-settlement-ownership.md) 账目 | Accepted（已实测闭环） | M2 按次、M4 周期分表写，M1 通过 `GET /api/m1/settlements` 统一只读 DTO 聚合。Phase 2–3 已完成后端两轨聚合（含缺轨 `503/10500`、跨轨同 ID、权限隔离）与前端账单接入 |
| [ADR-003](ADR-003-time-window-semantics.md) 资源 | Proposed · 待小组签认 | 组合服务规则负责人已确定；单日左闭右开、分钟粒度、排他双锁与老人/劳务冲突分流（D-2：老人自冲突 `409/12003`，仅劳务不可用返 `NO_CANDIDATE`）已通过 E3 并发实测，无缓冲及边界细节待小组签认 |
| [ADR-004](ADR-004-checkin-verification.md) 履约 | Proposed · 待小组签认 | 服务码签到、老人确认、异常凭证核查与退单隔离（D-1：退单响应仅返回原 `RETURNED` 指派，保护新劳务隐私）已实测通过；15 分钟窗口、10 分钟失效、5 次错误等参数待小组签认 |
| [ADR-005](ADR-005-dispatch-algorithm.md) 排序 | Proposed · 待小组签认 | 技能及窗口硬过滤、R/F/L（50/30/20）落库与 JDBC `PROPAGATION_NESTED` 保存点并发竞争已通过 E1/E3/E4 实测；权重合理性与课程数据验证结论待小组签认 |
| [ADR-006](ADR-006-contract-scheduling.md) 排期薪资 | Proposed · 待小组签认 | 全期占用与建单、异常月不自动扣款、已批准请假跨 `AMEND` 默认保留（D-3）及改约后活发生项核对已通过 E2/E5/E6 实测；短月、版本变更与复核边界待小组签认 |

已明确舍弃家庭/机构额外角色、实体大厅、自动平移预约、明文服务码、手动周期生成和支付划拨。原方案演进及未确认事项见 [原总体架构](../../archive/design/baseline/overall-architecture.md) 与各 ADR。后续改变业务含义须先获相关负责人确认；实现与实测状态记录于 [status](../../harness/status.md)，保留原验收预期。
