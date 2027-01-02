# 居家养老服务管理系统 · 项目报告

第二轮重构审阅版严格依据 [九章报告第二轮重构剪枝方案](../docs/九章报告第二轮重构剪枝方案.md) 完成：在冻结 Phase A 业务实现基线（`3e596bd`）与课程既定九章框架的前提下，按各自专业建模规范重建 34 张可编辑矢量模型图与高清位图、补全 16 张真实过程截图、深化九章分析与附录规约/SQL 数据字典，并逐项复核 32 项首轮审计发现与 22 项真实业务情境。本次未修改业务代码、数据库、测试、独立实验报告或历史归档包。

- [1 范围定义](chapters/01-scope.md)
- [2 问题分析](chapters/02-problem-analysis.md)
- [3 业务流程设计](chapters/03-business-process.md)
- [4 系统需求建模](chapters/04-requirements-model.md)
- [5 数据建模](chapters/05-data-modeling.md)
- [6 过程建模](chapters/06-process-modeling.md)
- [7 可行性分析](chapters/07-feasibility.md)
- [8 系统架构模型](chapters/08-architecture.md)
- [9 系统实现](chapters/09-implementation.md)
- [附录（扩展用例规约 · 27表191字段SQL字典 · 25事件读写对账）](chapters/appendix.md)

[模板与要求](requirements.md) · [图表索引](assets/figure-table-registry.md) · [业务设计主表与追踪矩阵](traceability-matrix.md) · [一致性、渗透核查与32项复核记录](gap-and-consistency.md) · [实验报告](experiment-report.md)

本地 `dist/` 目录内的 `居家养老服务管理系统—九章第二轮审阅版.docx` 与同名 `.pdf` 为本轮装配审阅件（不纳入版本控制，保留既有 `dist/` 文件不动）。此前生成的旧版 Word、源码压缩包和 SQL 导出文件仍为历史基线，正式提交前需由项目组同步更新配套源码包与数据库脚本，并补填封面个人信息、四份 `Proposed` ADR 评审意见与 [成员签认](../harness/acceptance/member-signoff.md)。
