# Home-Care Agent 协作入口

目标是维护可运行、可理解、可验证的居家养老服务系统。M1 平台、M2 派单与资源、M3 工单履约、M4 合同与薪资采用模块化单体。前后端分别为 `backend/`、`frontend/` 单工程；Java 在技术层下按 platform、dispatch、fulfillment、agreement 划分，前端的业务页面在 `frontend/src/views/`。公共接口位于 `com.homecare.contract`。

## 按任务阅读

- [README](README.md) 定位入口，[当前状态](harness/status.md) 和 [任务](harness/tasks/README.md) 定位范围、缺口与完成条件。
- [产品](docs/product.md) 维护目标、范围与角色；[业务文档](docs/business/) 维护各模块业务规则；[flows](docs/flows.md) 维护跨模块标识、事务及业务语义。
- [架构](docs/architecture.md) 维护技术结构；[决策](docs/decisions/README.md) 与原 ADR 维护理由和评审状态。
- 真实数据库结构由 backend/src/main/resources/db/ SQL 维护，实际接口以 Controller 与 Java Facade 为准。[验收](harness/acceptance/README.md) 维护预期，[evidence](harness/evidence/README.md) 维护实测，[报告](report/requirements.md) 取用证据。
- 发现设计与实现偏差，记录差异并按既定设计解决；业务目标、跨模块接口与待评审决策改变前要对齐。

## 开发协作

- 先执行 git status -sb、git branch --show-current，检查用户工作和其他 worktree。不自动清理、覆盖或 stash 他人工作。
- 从最新 origin/main 派生短期任务分支，遵守 [分支规则和修改范围](docs/git-branch-handbook.md)。main 通过审阅合入，develop 与旧模块分支为历史。主干迁移未完成的旧副本按其实际基线操作。
- 任务需含目标、依据、修改范围、完成条件与验证。短任务可直接由用户指令和提交记录约定。
- 集成需要跨模块修复时，基于明确批准的范围调整，保留模块写入责任。不要直接写其他模块表或将 Mock 注册成真实成功。
- 修改后执行 `bash harness/scripts/check-ownership.sh`，测试通过后按独立可回退能力提交。未经授权不推送、合并或改写历史。

## 开发与验证

```bash
./harness/run doctor
./harness/run up
./harness/run seed
./harness/run check
./harness/run verify E4
./harness/run verify all
./harness/run down
```

详见 [Harness](harness/README.md)。自动化仅使用 Harness 管理的隔离 PG16，不修改业务数据库、系统时间或停止其他服务，日志剔除凭据和私密数据。失败保留实际证据、定位后复测，不以 Mock 或部分覆盖代替完整结果。

跨会话任务更新结果和遗留问题；普通修改保留提交和有意义的测试证据。成员验收由成员本人确认，验收 Agent 默认只读业务代码。按需使用 [.agents/skills](.agents/skills/) 的验收、报告或历史迁移 Skill，课程报告不要求每次修改填写完整正文。
