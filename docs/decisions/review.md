# 架构决策记录（ADR）评审与定稿跟踪

凡是影响多个模块或涉及基线文档第 13 节「尚待研究」事项的共同决定，均需在此目录沉淀为简短 ADR，并通过 `contract/align-*` 分支经小组确认后合入 `main`。

> **诚实边界**：自动化验证通过仅代表代码行为与当前基线预期一致，不构成成员评审或签认。以下 `Proposed` 条目须由各模块成员本人评审确认后方可改为 `Accepted`。

## 评审索引与当前基线核对（基线 `002bbc2`）

| ADR | 当前状态 | 牵头 / 影响范围 | 已验证实现与关键确认点 | 成员评审结果 |
|---|---|---|---|---|
| [ADR-001 技术栈](ADR-001-tech-stack.md) | Accepted（小版本差待确认） | 成员一（全员确认） | 物理统一单工程 + PG16 实测稳定；实装 Spring Boot `3.2.5` vs 初版 `3.3.x` | 待全员确认 `3.2.5` |
| [ADR-002 结算归属](ADR-002-settlement-ownership.md) | Accepted | 成员一协调，M2/M4 执行 | M1 `GET /api/m1/settlements` 两轨只读聚合、缺轨 `503` 与三端账单已实测闭环 | 已冻结（复核闭环待签认） |
| [ADR-003 时间资源](ADR-003-time-window-semantics.md) | Proposed | 成员二牵头，M3/M4 消费 | PG16 `btree_gist` 双锁、左闭右开、无缓冲、老人冲突 `409/12003` 与劳务无候选分流（D-2）已通过 E3 | 待小组评审签认 |
| [ADR-004 履约核验](ADR-004-checkin-verification.md) | Proposed | 成员三牵头，M1/M2/M4 消费 | 6 位一次性 HMAC 服务码（15min 窗 / 10min 失效 / 5 次上限）、凭证不全禁 `TO_CONFIRM`、退单响应仅返原指派（D-1）已通过 E1/E4/E6/E7 | 待小组评审签认 |
| [ADR-005 派单算法](ADR-005-dispatch-algorithm.md) | Proposed | 成员二牵头，M1/M3 消费 | 技能与可用段硬过滤、R/F/L 50/30/20 评分落库、JDBC 保存点并发重试已通过 E1/E3/E4 | 待小组评审签认 |
| [ADR-006 合同约定](ADR-006-contract-scheduling.md) | Proposed | 成员四牵头，M2/M3 消费 | 有限期全期占锁建单、已批准请假跨改约保留（D-3）、改约差集预检与异常月人工复核已通过 E2/E3/E5/E6 | 待小组评审签认 |

## 四成员统一签认入口

成员逐项核对与签认记录表见 [harness/acceptance/member-signoff.md](../../harness/acceptance/member-signoff.md)。成员评审通过后，再通过单独的 `contract/align-*` 提交将对应 ADR 状态更新为 `Accepted` 并填写评审日期与签认人。
