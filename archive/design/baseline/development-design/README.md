# 居家养老服务管理系统 · 四人开发导航

**设计交接版 v1.0-rc.1**　基于 develop 的 e20544a 和 M1 的 26b07bf。四份 ADR 待小组评审。本分支提供参考实现、测试样例和设计说明，运行系统仍从 M1 底座接入。

## 先找自己的入口

| 负责人 | 从这里开始 | 第一项可独立交付 | 分配任务 |
|---|---|---|---|
| M1 | [平台与三端](m1-platform/00-START-HERE.md) | 身份底座、插件装配与公共接口 | [4 项](m1-platform/07-development-tasks.md) |
| M2 | [派单和时间](m2-dispatch/00-START-HERE.md) | 双方时间锁、可用时间及预约来源 | [4 项](m2-dispatch/07-development-tasks.md) |
| M3 | [工单和履约](m3-fulfillment/00-START-HERE.md) | 统一建单、查询和取消 | [4 项](m3-fulfillment/07-development-tasks.md) |
| M4 | [合同与月薪](m4-contract/00-START-HERE.md) | 周月展开、双方确认和冲突预览 | [5 项](m4-contract/07-development-tasks.md) |

1. 阅读本模块入口和[公共开发包](../../../../harness/tests/contracts/README.md)，按任务表取第一项。无需先通读另外三人的设计。
2. 先导入本模块 SQL，使用替身接上游。联合调试时按[装配步骤](03-integration-guide.md)替换，确认无演示数据写入。
3. 用[跨模块流程](02-cross-module-flows.md)查发生标识和事务边界，按[联合验收](04-acceptance-plan.md)保留实际证据。参阅[本次验证记录](05-verification.md)。

## 小组评审

[总体详细设计](01-system-design.md) · [业务基线](../overall-architecture.md) · [关键路径](../../critical-path.md) · [分支手册](../../../../docs/git-branch-handbook.md)

| 议题 | 主审与消费方 | 重点 |
|---|---|---|
| [窗口](../../../../docs/decisions/ADR-003-time-window-semantics.md) | M2，M3/M4 | 组合分钟合计、相邻与跨轨互斥 |
| [签到](../../../../docs/decisions/ADR-004-checkin-verification.md) | M3，M1/M2/M4 | 发码时限、异常、资料可见性 |
| [排序](../../../../docs/decisions/ADR-005-dispatch-algorithm.md) | M2，M3 | 权重敏感性、退单排除 |
| [合同](../../../../docs/decisions/ADR-006-contract-scheduling.md) | M4，M2/M3 | 全期原子性、版本与人工复核 |

## 课程报告复用

| 课程章节 | 从各模块选取 |
|---|---|
| 1 范围 / 2 问题分析 | 00 的边界、01 的问题与质量要求、总体设计的上下文 |
| 3 业务流程 / 4 需求 | 02 流程和状态图、01 详细用例及角色 |
| 5 数据建模 | 03 ER 图、字段字典、键与约束，配合 SQL |
| 6 过程建模 | 总体设计中的数据流、跨模块时序、04 接口输入输出 |
| 7 可行性 / 8 架构 | 技术取舍、装配说明、ADR、04 后端与 05 页面 |
| 9 系统实现 | 仅使用后续实测截图和结果，列明未实现项 |

保留 Mermaid 源，报告总装按章节编号并配说明。参考包不包含课程报告终稿或真实支付。
