# 从初稿更新到四模块版本

按[课程要求](requirements.md)校准四模块完整集成版本（受测提交 `002bbc2`）。原稿与[旧偏差清单](../archive/reports/20261222/gap-and-consistency.md)仅保留作历史对照。

| 章节 | 核对要点与已完成校准 | 依据 | 状态 |
|---|---|---|---|
| 1–4、6 | 核对角色、用例、业务流程和 DFD 编号；清除 M4 “设计态”旧标注；保留课程假设，未调研的内容不写成用户反馈 | [产品](../docs/product.md) · [追踪矩阵](traceability-matrix.md) | **已校准** |
| 5 | 用真实 M4 生产 SQL 替换开发包设计态依据，逐列核对 27 张表字段、索引与约束 | [M4 SQL](../backend/src/main/resources/db/agreement/01_schema.sql) | **已校准** |
| 7–8 | 按单工程与四模块实时装配更新可行性与架构说明，如实标注 Boot `3.2.5` 版本微调与 `ADR-003`–`006` 待评审状态 | [架构](../docs/architecture.md) · [决策](../docs/decisions/README.md) | **已校准** |
| 9 | 更新四模块 50 项 Maven、OpenAPI 59/59、E1–E7 7/7、T05 43/43 + Phase 3 15/15 实测与三端/M4 截图（历史截图均标注版本），如实列出残余局限与待签认项 | [Phase 3 证据](../harness/evidence/frontend-closure/README.md) · [三端截图](../harness/evidence/three-portals/README.md) · [M4 历史截图](../archive/reports/modules/m4-contract/evidence/screenshots/) | **已校准** |

交付前已按[图表总账](assets/figure-table-registry.md)复核全部图题、表题及正文引用，并通过 `check_links.py` 校验。四模块成员签认单独记录于 [member-signoff.md](../harness/acceptance/member-signoff.md)。
