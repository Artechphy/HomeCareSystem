# 设计决策

原始 ADR 保留评审状态、理由和替代方案。已采用实现不等于小组已评审，以下状态以源文件为准。

| 决策 | 状态 | 核心取舍、开放问题 |
|---|---|---|
| [ADR-001](adr/ADR-001-tech-stack.md) 技术栈 | Accepted | 单体、同一数据库、组件自动装配，降低协作成本。真实 Boot 3.2.5 对冻结 3.3.x 存差异，待组确认 |
| [ADR-002](adr/ADR-002-settlement-ownership.md) 账目 | Accepted | M2 按次、M4 周期分表写，M1 统一只读 DTO。跨轨完整聚合尚待验证 |
| [ADR-003](adr/ADR-003-time-window-semantics.md) 资源 | Proposed | 组合服务规则负责人已确定；单日左闭右开、分钟粒度、排他双锁及无缓冲细节待小组评审 |
| [ADR-004](adr/ADR-004-checkin-verification.md) 履约 | Proposed | 服务码签到、老人确认已选定；15 分钟窗口、10 分钟失效、5 次错误等参数待确认；不采集持续定位 |
| [ADR-005](adr/ADR-005-dispatch-algorithm.md) 排序 | Proposed | 技能及窗口硬过滤，R/F/L 评分首选 50/30/20；权重数据验证、竞争保存点与负载反馈仍需核验 |
| [ADR-006](adr/ADR-006-contract-scheduling.md) 排期薪资 | Proposed | 全期占用和建单、异常月不自动扣款已由负责人选定；短月、版本变更和复核边界待组评审 |

已明确舍弃家庭/机构额外角色、实体大厅、自动平移预约、明文服务码、手动周期生成和支付划拨。原方案演进及未确认事项见 [原总体架构](../archive/docs/baseline/overall-architecture.md) 与各 ADR。后续改变业务含义须先获相关负责人确认；实现偏差记录到 [status](../harness/status.md)，保留原验收预期。
