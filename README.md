# 居家养老服务管理系统（Home-Care）

> 系统分析与设计课程大作业 · 四人协作共享仓库（模块化单体 + 按分支纵向隔离）

## 1. 核心入口文档

**[四模块开发导航](docs/baseline/development-design/README.md)** · [接口、SQL、Mock 和复跑方法](contracts/shared/development-kit/README.md)（小组评审稿）

- **业务与分工基线**：[docs/baseline/overall-architecture.md](docs/baseline/overall-architecture.md)
- **Git 分支协作手册（人 & AI Agent 共读）**：[docs/git-branch-handbook.md](docs/git-branch-handbook.md)
- **关键路径图与里程碑排期**：[docs/critical-path.md](docs/critical-path.md)
- **Agent 自动入口**：[AGENTS.md](AGENTS.md)
- **跨模块契约规范**：[contracts/README.md](contracts/README.md)

## 2. 四人纵向分支分工

唯一持续集成主干为 `main`，旧分支保留历史。以最新主干派生所属模块短期分支，通过 PR 合入。

| 成员 | 业务模块 | 短期开发分支前缀 | 表/接口/报告前缀 |
|---|---|---|---|
| 成员一 | 平台框架设计 | `feat/m1-*` | `m1_` / `/api/m1/*` / `m1_fig_*` |
| 成员二 | 派单算法与时间窗口匹配 | `feat/m2-*` | `m2_` / `/api/m2/*` / `m2_fig_*` |
| 成员三 | 服务双方的履约设计 | `feat/m3-*` | `m3_` / `/api/m3/*` / `m3_fig_*` |
| 成员四 | 长期合同设计 | `feat/m4-*` | `m4_` / `/api/m4/*` / `m4_fig_*` |

## 3. 快速上手

```bash
# 1. 从当前主干为自己的任务创建模块分支（以成员二为例）
git fetch origin
git switch -c feat/m2-topic origin/main

# 2. 开发前先从集成分支同步最新契约与底座
git fetch origin && git rebase origin/main   # 若已配置远端；纯本地则 git rebase main

# 3. 提交前执行目录所有权边界自检（防止越界修改他人文件）
bash scripts/check-ownership.sh
```

## 4. 仓库共用架构总览

本仓库采用**技术栈中立的模块化单体骨架**（具体前后端语言与数据库引擎待 M2 通过 [docs/adr/](docs/adr/) 正式冻结）。每个业务模块在文档、契约、数据库、后端、前端、测试六层均拥有独立命名空间，从物理路径上隔离冲突：

```text
home-care/
├── AGENTS.md                 # AI Agent 启动必读入口
├── docs/
│   ├── baseline/             # 总体架构基线（只读参考）
│   ├── adr/                  # 架构决策记录（技术栈、结算归属等）
│   ├── git-branch-handbook.md# Git 分支工作手册（核心协作规范）
│   ├── critical-path.md      # 关键路径图与里程碑依赖
│   └── report/               # 课程报告分片（shared + m1..m4）
├── contracts/                # 跨模块契约层（提供方写入，消费方只读）
├── database/                 # 模块化 SQL 脚本（按 m1..m4 隔离，M4 汇总）
├── backend/                  # 模块化单体后端（core + modules/m1..m4）
├── frontend/                 # 统一前端工作区（shell + modules/m1..m4）
├── tests/                    # 模块测试与端到端联调验收（e2e + m1..m4）
└── scripts/                  # 自动化校验与汇总脚本
```
