# 主干协作与修改范围

main 是唯一长期开发主干；develop 与旧四模块分支保存历史。对齐、业务、联调均由最新 origin/main 派生短期任务分支、验证后通过 PR 合入。直接提交 main/develop 禁止。合并或远端操作依据用户实际授权；保护其他工作树和已有修改。

## 任务分支权限

| 分支模式 | 可写范围 |
|---|---|
| feat/mN-*、fix/mN-*、docs/mN-* | 对应 backend 各技术层内的 platform/dispatch/fulfillment/agreement 包、相应测试包、frontend/src/views 对应领域；backend/src/main/resources/db、harness/tests/database、harness/tests/integration、docs/contracts 各自的领域目录；对应 docs/business 单篇及 Harness task/evidence。九章正文由 contract/align-* 统一编辑，历史材料保留在 archive/reports/modules/；M1 另包括公共底座与前端通用源码、配置 |
| feat/integration-*、fix/integration-* | 明确批准的系统集成任务，跨模块修改需在任务记录列出涉及模块与影响；允许业务、测试、harness/tasks 与受影响业务文档 |
| fix/integration-repository-layout | 本次目录迁移，限原路径、迁入目录、测试资源定位、文档和工具引用，业务逻辑保持不变 |
| fix/integration-physical-unification | 本次获批的物理架构迁移，允许前后端、测试、Harness、活动文档、契约、工程脚本和项目 Skill 的结构适配 |
| contract/align-* | 共享契约、项目文档、Harness、报告/归档、E2E、项目级 Skill 及工程检查脚本；禁止直接修改业务实现 |
| release/* | E2E、共享证据、数据库汇总、任务与工程工具 |
| main、develop | 保护分支，不得直接开发 |

路径真值由 harness/scripts/check-ownership.sh 检查（未提交、暂存、当前分支相对主干的新增提交；重命名检查两端）。任务自身的授权范围优先，允许路径不意味着全部适用。切换前先核对独有提交和未提交工作；旧无共同祖先的分支应按原迁移 Skill 逐项审阅，禁止整仓覆盖。

跨模块变更涉及业务语义或接口需明确调用方、提供方和迁移影响。共享数据库仍按写入责任隔离。新主干优先 origin/main，纯本地 fallback main；迁移前旧工作树使用旧规则，若检出迁移前 main 不含平台集成，应先在 develop 的实际基线完成迁移阶段并验证，不能把未合入成果宣称已实现。历史迁移分支的显式基点仅用于经验证的迁移段。

操作示例：`git fetch origin && git switch -c feat/m2-topic origin/main`；修改及验证后 `bash harness/scripts/check-ownership.sh`，按独立能力提交，并在获得授权后 PR 至 main。

旧版分支规则可从 [历史索引](../archive/README.md) 或基线提交历史复核。
