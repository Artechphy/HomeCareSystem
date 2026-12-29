# 四模块成员独立验收与 ADR 签认核对清单

> **严格约束**：本表由四位小组成员**本人**在复核受测代码、运行实测证据与 ADR 条款后填写签认；任何 Agent 或协作者不得代签，也不得将自动化脚本通过直接记为成员已签认。

- **固定受测代码基线**：`main` 提交 `002bbc2`（已完成 Phase 1 后端一致性修复、Phase 2 M1 跨模块只读桥接、Phase 3 前端业务闭环，已同步 `origin/main`）
- **自动化验证基线**（均使用隔离 PG16，结束后 `down`）：
  - `./harness/run check`：Maven 50 项测试、前端构建、OpenAPI 结构 + 59/59 Controller 覆盖、PG 27 表约束、M2 领域 25 断言、文档链接、所有权检查
  - `./harness/run verify all`：E1–E7 7/7 全部通过（见 [Phase 1](../evidence/p0-consistency/README.md)、[Phase 2](../evidence/m1-bridges/README.md)、[Phase 3](../evidence/frontend-closure/README.md)）
  - 浏览器实测：T05 三端首页回归 43/43 + Phase 3 业务闭环 15/15，0 `pageerror`

## 1. 分模块成员验收签认表

| 成员 / 模块 | 重点核对场景与证据 | 重点核对要点 | 验收状态 | 签认人 & 日期 |
|---|---|---|---|---|
| **成员一（M1 平台底座）** | [E1](E1.md)、[E7](E7.md)、[Phase 2 证据](../evidence/m1-bridges/README.md)、[T05 证据](../evidence/three-portals/README.md)、[Phase 3 证据](../evidence/frontend-closure/README.md) | 实名 JWT + 实时数据库鉴权、受限上门资料 `no-store` 与 `11009`、两轨统一账单 `GET /api/m1/settlements`（含缺轨 `503`）、服务编辑与技能下架拦截、三端适老化与无越权暴露 | **待成员本人签认** | _（待成员一填写）_ |
| **成员二（M2 派单与时间资源）** | [E1](E1.md)、[E3](E3.md)、[E4](E4.md)、[Phase 1 证据](../evidence/p0-consistency/README.md)、[Phase 3 证据](../evidence/frontend-closure/README.md) | 排他双锁与 JDBC 保存点并发竞争、老人冲突 `409/12003` 与劳务无候选分流、占用时段撤回拦截、退单仅返回原 `RETURNED` 指派与签到后 `12007`、R/F/L 落库与真实 `m2_dispatch` 前端插件 | **待成员本人签认** | _（待成员二填写）_ |
| **成员三（M3 统一工单履约）** | [E1](E1.md)、[E4](E4.md)、[E6](E6.md)、[E7](E7.md)、[T05 证据](../evidence/three-portals/README.md)、[Phase 3 证据](../evidence/frontend-closure/README.md) | 幂等建单、一次性 6 位 HMAC 服务码（15min 窗 / 10min 失效 / 5 次上限）、签退与确认、异常立案与凭证不全禁 `TO_CONFIRM`、评价后刷新缓存与工单深链 | **待成员本人签认** | _（待成员三填写）_ |
| **成员四（M4 长期合同与月薪）** | [E2](E2.md)、[E3](E3.md)、[E5](E5.md)、[E6](E6.md)、[Phase 1 证据](../evidence/p0-consistency/README.md)、[M4 历史截图](../../archive/reports/modules/m4-contract/evidence/screenshots/) | 有限期双签全排单事务原子性、已批准请假跨 `AMEND` 默认保留、重叠挪时差集预检、多版本 `AMEND`/`PAUSE` 截断、`markSystem` 幂等落库、改约后月薪活发生项与异常月人工复核 | **待成员本人签认** | _（待成员四填写）_ |

## 2. ADR 评审定稿签认表

| 决策编号 | 当前状态 | 需本次确认的具体议题 | M1 | M2 | M3 | M4 |
|---|---|---|---|---|---|---|
| [ADR-001](../../docs/decisions/ADR-001-tech-stack.md) | Accepted（版本微调待确认） | 确认实装 Spring Boot `3.2.5`（替代初版 `3.3.x` 设想）及单工程物理统一目录结构 | 待确认 | 待确认 | 待确认 | 待确认 |
| [ADR-002](../../docs/decisions/ADR-002-settlement-ownership.md) | Accepted | 复核 M1 两轨只读聚合实现与前端账单展示口径 | 待确认 | 待确认 | 待确认 | 待确认 |
| [ADR-003](../../docs/decisions/ADR-003-time-window-semantics.md) | Proposed | 评审单日左闭右开、无缓冲排班与 D-2 冲突分流（老人 `409/12003` vs 劳务 `NO_CANDIDATE`） | 待确认 | 待确认 | 待确认 | 待确认 |
| [ADR-004](../../docs/decisions/ADR-004-checkin-verification.md) | Proposed | 评审 15 分钟签发窗 / 10 分钟失效 / 5 次错误上限及 D-1 退单原指派返回口径 | 待确认 | 待确认 | 待确认 | 待确认 |
| [ADR-005](../../docs/decisions/ADR-005-dispatch-algorithm.md) | Proposed | 评审 R/F/L（50/30/20）初始权重、同分决胜与保存点并发策略 | 待确认 | 待确认 | 待确认 | 待确认 |
| [ADR-006](../../docs/decisions/ADR-006-contract-scheduling.md) | Proposed | 评审有限期全排、短月跳过、D-3 请假跨改约保留及异常月人工复核规则 | 待确认 | 待确认 | 待确认 | 待确认 |

## 3. 成员复测命令参考

```bash
git checkout main
./harness/run doctor
./harness/run check
./harness/run verify all
./harness/run down
```
