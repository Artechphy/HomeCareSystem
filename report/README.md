# Home-Care 项目报告整理与装配中心

本目录面向《系统分析大作业项目报告.docx》的 9 章要求重构，采用**三层分离 + 章节驱动**架构：工程真值仍保留在 `docs/`、`database/`、`harness/`，本目录只负责按报告章节装配正文、管理图表编号、校准设计与实现一致性并产出最终提交包。

## 目录结构与职责

| 目录 / 文件 | 职责 | 读写策略 |
| --- | --- | --- |
| [00-control/master-plan.md](00-control/master-plan.md) | 六阶段全仓文档整理与论文装配总方案 | 阶段推进看板 |
| [00-control/template/](00-control/template/) | 原始 Word 模板《组名——系统分析大作业项目报告.docx》 | 只读，禁止直接覆盖 |
| [00-control/traceability-matrix.md](00-control/traceability-matrix.md) | 需求 → 用例 → 数据实体 → DFD → 验收与实现状态全链路追踪表 | 每次改稿同步核对 |
| [00-control/figure-table-registry.md](00-control/figure-table-registry.md) | 全文图（图 X-Y）与表（表 X-Y）编号、图源与正文引用总账 | 新增/删改图表必先登记 |
| [00-control/gap-and-consistency.md](00-control/gap-and-consistency.md) | 设计与真实实现偏差、待评审 ADR、未实现功能声明清单 | 供第 7–9 章强制核对 |
| [chapters/](chapters/) | 严格 1:1 对应模板 9 章的正文装配稿（`01-scope.md` ~ `09-implementation.md`） | 报告编写主工作区 |
| [assets/diagrams-src/](assets/diagrams-src/) | 可编辑图源（`.mmd` / `.drawio`），命名 `fig-<章>-<序>-<主题>` | 已完成 17 份全系统图源 |
| [assets/diagrams-img/](assets/diagrams-img/) | 导出高清图（`.png` / `.svg`），与图源一一对应 | 插入 Word 专用 |
| [assets/screenshots/](assets/screenshots/) | 真实系统运行截图，命名 `fig-9-<序>-<角色>-<动作>.png` | 仅用于第 9 章 |
| [raw/](raw/) | 原按模块拆分的 `m1-platform` ~ `shared` 草稿、测试与 `worklog/` | 只读历史素材池 |
| [dist/](dist/) | 最终提交包：填写后的 `.docx`、`home-care-database.sql`、`home-care-source.zip` | 最终交付出口 |

## 9 章装配进度总览

| 章节 | 正文文件 | 核心真值来源 | 当前状态 |
| --- | --- | --- | --- |
| 1 范围定义 | [01-scope.md](chapters/01-scope.md) | `docs/product.md`、`ADR-003~006` | **已定稿（含表 1-1）** |
| 2 问题分析 | [02-problem-analysis.md](chapters/02-problem-analysis.md) | `docs/product.md`、`docs/business/*.md` | **已定稿（含 2 图源 + 2 表）** |
| 3 业务流程设计 | [03-business-process.md](chapters/03-business-process.md) | `docs/flows.md`、`docs/business/*.md` | **已定稿（含 4 泳道图源）** |
| 4 系统需求建模 | [04-requirements-model.md](chapters/04-requirements-model.md) | `docs/business/*.md`、`harness/acceptance/` | **已定稿（含 1 用例图源 + 6 表）** |
| 5 数据建模 | [05-data-modeling.md](chapters/05-data-modeling.md) | `database/m1~m3/*.sql`、M4 参考 SQL | **已定稿（含 3 ER 图源 + 27 表字典）** |
| 6 过程建模 | [06-process-modeling.md](chapters/06-process-modeling.md) | `docs/flows.md`、`contracts/shared/` | **已定稿（含 4 过程图源 + 数据字典）** |
| 7 可行性分析 | [07-feasibility.md](chapters/07-feasibility.md) | `harness/status.md`、`physical-unification` | **已定稿（含表 7-1）** |
| 8 系统架构模型 | [08-architecture.md](chapters/08-architecture.md) | `docs/architecture.md`、`docs/adr/` | **已定稿（含 3 架构图源 + 表 8-1）** |
| 9 系统实现 | [09-implementation.md](chapters/09-implementation.md) | `harness/status.md`、`assets/screenshots/` | **已定稿（含 7 张真实截图 + 未实现声明表）** |

详细课程背景与原要求摘要见 [requirements.md](requirements.md)。
