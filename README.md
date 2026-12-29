# Home-Care 居家养老服务管理系统

系统分析与设计课程项目。老人自主选择服务窗口，临时预约与长期合同共用时间资源和履约工单。采用 Java/Spring Boot、React、PostgreSQL 模块化单体。

先看[当前能力与已知问题](harness/status.md)，再按需要查设计、运行证据或报告。

## 读什么

| 目的 | 入口 |
|---|---|
| 产品范围、角色及质量目标 | [产品](docs/product.md) |
| 技术与模块架构 | [架构](docs/architecture.md) |
| 业务规则 | [M1 平台](docs/business/platform.md) · [M2 派单](docs/business/dispatch.md) · [M3 履约](docs/business/fulfillment.md) · [M4 合同](docs/business/contract.md) |
| 跨模块一致性、设计理由 | [接口契约](docs/contracts/README.md) · [流程](docs/flows.md) · [决策](docs/decisions/README.md) |
| 当前实现、验证与任务 | [状态](harness/status.md) · [任务](harness/tasks/README.md) |
| 启动、检查、验收 | [Harness](harness/README.md) · [联合验收](harness/acceptance/README.md) |
| Agent 协作 | [AGENTS.md](AGENTS.md) · [分支规则](docs/git-branch-handbook.md) |
| 课程报告与历史 | [报告装配中心](report/README.md) · [报告要求](report/requirements.md) · [归档索引](archive/README.md) |

## 工程目录

| 目录 | 用途 |
|---|---|
| [backend](backend/) | Maven 单工程。生产代码和模块测试分开，四个领域的[建表及种子脚本](backend/src/main/resources/db/)随工程维护 |
| [frontend](frontend/) | Vite 单工程。三端共用应用壳、组件与 API 客户端 |
| [docs](docs/) | 产品、业务、[三端设计](docs/design/three-portals.md)、接口契约与决策记录 |
| [harness](harness/README.md) | 启动、数据库约束、契约校验、跨模块与浏览器测试、验收证据 |
| [report](report/README.md) | 课程报告正文、模板、图表和本地交付包 |
| [archive](archive/README.md) | 历史设计、成员原始材料、旧工具与迁移脚本 |

## 启动与验证

需要 JDK21、Maven、Node/pnpm、Python3 和 Docker（PG16）。

```bash
./harness/run doctor
./harness/run up
./harness/run seed
./harness/run check
./harness/run verify all
./harness/run down
```

Harness 分配本工作树专用测试数据库及本地端口，打印实际地址与证据。verify all 会展示 E1–E7，各场景结果单独记录。退出码和重复操作见 [Harness 使用说明](harness/README.md)。

main 是唯一持续集成主干。任务从最新 origin/main 派生短期分支，经验证与审阅合入。历史分支保留。课程报告使用实际证据，开发中按任务捕捉必要记录。
