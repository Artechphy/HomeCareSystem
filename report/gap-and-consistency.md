# 从初稿更新到四模块版本

按[课程要求](requirements.md)改稿。原稿与[旧偏差清单](../archive/reports/20261222/gap-and-consistency.md)反映集成前版本。每次交付先固定受测提交，再核对以下内容。

| 章节 | 更新时要做什么 | 依据 |
|---|---|---|
| 1–4、6 | 核对角色、用例、业务流程和 DFD 编号。保留课程假设，未调研的内容不写成用户反馈 | [产品](../docs/product.md) · [追踪矩阵](traceability-matrix.md) |
| 5 | 用实际 M4 表替换开发包依据，逐列核对字段、索引、约束和 ER 图。表名相同不能证明定义相同 | [M4 SQL](../backend/src/main/resources/db/agreement/01_schema.sql) |
| 7–8 | 按单工程和四模块装配更新可行性与架构图，说明 Boot 版本偏差，区分已采纳和待评审决策 | [架构](../docs/architecture.md) · [决策](../docs/decisions/README.md) |
| 9 | 更新三端界面与 M4 证据，逐项写明成功、失败、部分覆盖和残余缺口。旧版 E4 通过不能代表新版本 | [三端截图](../harness/evidence/three-portals/README.md) · [合并复测](../harness/evidence/merge-review/README.md) · [M4 历史截图](../archive/reports/modules/m4-contract/evidence/screenshots/) |

交付前按[图表总账](assets/figure-table-registry.md)复核图题、表题及正文引用。未经本次复测的历史截图须注明版本。成员签认单独记录。
