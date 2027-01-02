# 课程报告

九章正文已按 2026-12-29 四模块完整集成主干（提交 `002bbc2`）完成一致性校准（涵盖第 3–9 章全部 27 张真实生产表、59 条 REST 接口、四模块装配、E1–E7 全量验收与三端/M4 界面截图）。历史 2026-12-22 截图与 M4 模块截图均已标明采集版本，四成员最终签认与 `ADR-003`–`006` 评审仍保留在 [成员签认清单](../harness/acceptance/member-signoff.md) 中由成员本人完成。

查[课程要求](requirements.md)和[模板](templates/)，按下表进入正文。项目进度查[当前状态](../harness/status.md)，运行结果查[证据](../harness/evidence/README.md)。旧版[装配计划](../archive/reports/20261222/master-plan.md)仅记录初稿过程。

## 章节索引

| 章节 | 正文文件 | 核对依据 | 当前状态 |
| --- | --- | --- | --- |
| 1 范围定义 | [01-scope.md](chapters/01-scope.md) | `docs/product.md`、`ADR-003~006` | **已校准（含表 1-1）** |
| 2 问题分析 | [02-problem-analysis.md](chapters/02-problem-analysis.md) | `docs/product.md`、`docs/business/*.md` | **已校准（含 2 图源 + 2 表）** |
| 3 业务流程设计 | [03-business-process.md](chapters/03-business-process.md) | `docs/flows.md`、`docs/business/*.md` | **已校准（含 4 泳道图源）** |
| 4 系统需求建模 | [04-requirements-model.md](chapters/04-requirements-model.md) | `docs/business/*.md`、`harness/acceptance/` | **已校准（含 1 用例图源 + 6 表）** |
| 5 数据建模 | [05-data-modeling.md](chapters/05-data-modeling.md) | `backend/src/main/resources/db/{platform,dispatch,fulfillment,agreement}/*.sql` | **已校准（含 3 ER 图源 + 27 张真实生产表字典）** |
| 6 过程建模 | [06-process-modeling.md](chapters/06-process-modeling.md) | `docs/flows.md`、`docs/contracts/shared/` | **已校准（含 4 过程图源 + 数据字典）** |
| 7 可行性分析 | [07-feasibility.md](chapters/07-feasibility.md) | `harness/status.md`、`harness/evidence/` | **已校准（含表 7-1，区分实测/估算/假设）** |
| 8 系统架构模型 | [08-architecture.md](chapters/08-architecture.md) | `docs/architecture.md`、`docs/decisions/` | **已校准（含 3 架构图源 + 表 8-1）** |
| 9 系统实现 | [09-implementation.md](chapters/09-implementation.md) | `harness/status.md`、`assets/screenshots/` | **已校准（含 12 张标注版本截图 + 实现度/残余局限表）** |

## 编写与交付

- [实验报告正文](experiment-report.md) 按四节（目的、环境、内容步骤与结果分析、讨论与反思）记录四模块集成、全项目独立验收、失败复盘与 Phase A 复测证据。
- [追踪矩阵](traceability-matrix.md)核对第 2/4/5/6 章编号（FR-M1-01~FR-M4-02、UC-01~UC-11、DFD 1.0~4.3）、数据表和验收场景。[图表总账](assets/figure-table-registry.md)登记编号，[素材库](assets/README.md)保存可编辑图源、渲染图与截图。
- [原始材料](../archive/reports/modules/)按成员模块保留，含 [M4 测试与截图](../archive/reports/modules/m4-contract/evidence/)。旧记录里的路径和版本按当时环境理解。
- `dist/` 是本地打包目录（Git 忽略生成物，仅保留 [dist/README.md](dist/README.md)）。提交前在同一版本生成 Word、源码包和数据库 SQL，另核对实验报告要求与[成员签认清单](../harness/acceptance/member-signoff.md)。

运行 `./harness/run export-sql` 生成 `report/dist/home-care-database-four-modules.sql`（同步为交付 `report/dist/home-care-database.sql`），包含四个领域的 27 张建表脚本与合成种子，经洁净 PG16 库导入与约束脚本验证。
