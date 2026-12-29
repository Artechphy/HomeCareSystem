# 历史资产与迁移映射

保留原始设计、建模、验证说明和工具的历史语义。历史资料不作为日常开发默认入口；必要时查原始版本及 Git 历史。

| 旧位置 | 归档 / 新权威 |
|---|---|
| docs/baseline/overall-architecture.md | [原文件](design/baseline/overall-architecture.md)，[产品](../docs/product.md)、[架构](../docs/architecture.md) |
| docs/baseline/development-design/01–05、各模块 00–07 | [完整旧设计包](design/baseline/development-design/README.md)，现在由 [业务](../docs/business/)、[流程](../docs/flows.md)、[验收](../harness/acceptance/README.md)、[状态与任务](../harness/status.md) 维护 |
| docs/critical-path.md | [旧排期](design/critical-path.md)，当前任务由 [Harness](../harness/tasks/README.md) 管理 |
| docs/report/ | [按模块归档](reports/modules/) 保留实际历史素材、截图、测试与工作日志（新报告正文见 [report/README.md](../report/README.md)） |
| .agent/skills/home-care-report/ | [原工具与模板](tools/home-care-report/)；[当前统一项目入口](../.agents/skills/home-care-report/SKILL.md)，旧入口已移除 |
| docs/git-branch-handbook.md | 原主干迁移基线 38cf515 的 Git 历史；现行规则见 [手册](../docs/git-branch-handbook.md) |
| docs/adr/、contracts/ | 移入 docs/decisions/ 和 docs/contracts/，历史 ADR 状态不变；[决策索引](../docs/decisions/README.md) |
| .agents/skills/home-care-merge/ | 保留原迁移能力及权限边界；已完成迁移时进入只读复核 |

报告初版的[装配计划](reports/20261222/master-plan.md)与[当时的偏差清单](reports/20261222/gap-and-consistency.md)按 12 月 22 日工程基线保存。

历史命令、路径名和版本在正文中可能反映当时目录。可通过基线提交 38cf515 读取原文件。已迁移链接更新只为可读性，不改变事实；原始文件可从 Git 恢复。
