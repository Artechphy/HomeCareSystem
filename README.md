# Home-Care 居家养老服务管理系统

系统分析与设计课程项目。老人自主选择服务窗口，临时预约与长期合同共用时间资源和履约工单。采用 Java/Spring Boot、React、PostgreSQL 模块化单体。

## 读什么

| 目的 | 入口 |
|---|---|
| 产品范围、角色及质量目标 | [产品](docs/product.md) |
| 技术与模块架构 | [架构](docs/architecture.md) |
| 业务规则 | [M1 平台](docs/business/platform.md) · [M2 派单](docs/business/dispatch.md) · [M3 履约](docs/business/fulfillment.md) · [M4 合同](docs/business/contract.md) |
| 跨模块一致性、设计理由 | [流程](docs/flows.md) · [决策](docs/decisions.md) |
| 当前实现、验证与任务 | [状态](harness/status.md) · [任务](harness/tasks/README.md) |
| 启动、检查、验收 | [Harness](harness/README.md) · [联合验收](harness/acceptance/README.md) |
| Agent 协作 | [AGENTS.md](AGENTS.md) · [分支规则](docs/git-branch-handbook.md) |
| 课程报告与历史 | [报告要求](report/requirements.md) · [归档索引](archive/README.md) |

## 启动与验证

需要 JDK21、Maven、Node/pnpm、Python3 和 Docker（PG16）。

```bash
./harness/run doctor
./harness/run up
./harness/run seed
./harness/run check
./harness/run verify E4
./harness/run down
```

Harness 分配本工作树专用测试数据库及本地端口，打印实际地址与证据。verify all 会展示 E1–E7，M4 未实现的场景会明确阻塞。退出码和重复操作见 [Harness 使用说明](harness/README.md)。

main 是唯一持续集成主干。任务从最新 origin/main 派生短期分支，经验证与审阅合入。M4 基于当前集成成果开发；历史分支保留。课程报告使用实际证据，开发中按任务捕捉必要记录。
