# 课程报告

九章原稿取材于 2026-12-22 的工程版本。此后 M4 与三端首页已合入本地工程。原稿和当时的截图保留作对照，提交前需按[改稿清单](gap-and-consistency.md)核对第 5、7、8、9 章。

查[课程要求](requirements.md)和[模板](templates/)，按下表进入正文。项目进度查[当前状态](../harness/status.md)，运行结果查[证据](../harness/evidence/README.md)。旧版[装配计划](../archive/reports/20261222/master-plan.md)仅记录初稿过程。

## 初稿章节索引

| 章节 | 正文文件 | 初稿依据 | 初稿状态 |
| --- | --- | --- | --- |
| 1 范围定义 | [01-scope.md](chapters/01-scope.md) | `docs/product.md`、`ADR-003~006` | **原稿（含表 1-1）** |
| 2 问题分析 | [02-problem-analysis.md](chapters/02-problem-analysis.md) | `docs/product.md`、`docs/business/*.md` | **原稿（含 2 图源 + 2 表）** |
| 3 业务流程设计 | [03-business-process.md](chapters/03-business-process.md) | `docs/flows.md`、`docs/business/*.md` | **原稿（含 4 泳道图源）** |
| 4 系统需求建模 | [04-requirements-model.md](chapters/04-requirements-model.md) | `docs/business/*.md`、`harness/acceptance/` | **原稿（含 1 用例图源 + 6 表）** |
| 5 数据建模 | [05-data-modeling.md](chapters/05-data-modeling.md) | `backend/src/main/resources/db/{platform,dispatch,fulfillment}/*.sql`、M4 参考 SQL | **原稿（含 3 ER 图源 + 27 表字典）** |
| 6 过程建模 | [06-process-modeling.md](chapters/06-process-modeling.md) | `docs/flows.md`、`docs/contracts/shared/` | **原稿（含 4 过程图源 + 数据字典）** |
| 7 可行性分析 | [07-feasibility.md](chapters/07-feasibility.md) | `harness/status.md`、`physical-unification` | **原稿（含表 7-1）** |
| 8 系统架构模型 | [08-architecture.md](chapters/08-architecture.md) | `docs/architecture.md`、`docs/decisions/` | **原稿（含 3 架构图源 + 表 8-1）** |
| 9 系统实现 | [09-implementation.md](chapters/09-implementation.md) | `harness/status.md`、`assets/screenshots/` | **原稿（含 7 张真实截图 + 未实现声明表）** |

## 编写与交付

- [追踪矩阵](traceability-matrix.md)核对用例、数据表和验收场景。[图表总账](assets/figure-table-registry.md)登记编号，[素材库](assets/README.md)保存可编辑图源、渲染图与截图。
- [原始材料](../archive/reports/modules/)按成员模块保留，含 [M4 测试与截图](../archive/reports/modules/m4-contract/evidence/)。旧记录里的路径和版本按当时环境理解。
- `dist/` 是本地打包目录，Git 不分发。提交前在同一版本生成 Word、源码包和数据库 SQL，另核对实验报告要求。

运行 `./harness/run export-sql` 生成 `report/dist/home-care-database-four-modules.sql`。该文件包含四个领域的建表脚本与合成种子，供空白 PG16 库使用。旧版 SQL 保留用于历史对照。
