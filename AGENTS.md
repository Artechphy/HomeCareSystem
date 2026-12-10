# AGENTS.md — AI Agent 协作启动入口

> 任何 AI 编程助手（Antigravity / Codex / Claude Code / Cursor 等）在本仓库执行修改前，**必须先读取本文件与 [docs/git-branch-handbook.md](docs/git-branch-handbook.md)**。

## 启动自检清单（Mandatory Boot Checklist）

1. **核验当前分支**：运行 `git branch --show-current`。
   - 严禁直接在 `main` 或 `develop` 上修改业务代码。
   - 必须位于对应的模块分支（`feat/m1-platform`、`feat/m2-dispatch`、`feat/m3-fulfillment`、`feat/m4-contract` 或其子分支 `feat/m{1..4}-*` / `fix/m{1..4}-*`）或对齐分支（`contract/align-*`）。
2. **核验写入权限**：查阅 [docs/git-branch-handbook.md](docs/git-branch-handbook.md) 第 2 节的「所有权矩阵」。
   - 只允许修改当前分支对应模块名下的目录。
   - 他人模块代码、`contracts/` 中由他人维护的契约文件、以及未获批准的共享架构文件均为**只读**。
3. **核验业务与进度基线**：
   - 需求与边界以 [docs/baseline/overall-architecture.md](docs/baseline/overall-architecture.md) 为准。
   - 跨模块接口与依赖顺序以 [contracts/README.md](contracts/README.md) 和 [docs/critical-path.md](docs/critical-path.md) 为准。
   - 在 [docs/adr/](docs/adr/) 冻结技术栈之前，严禁擅自锁死未对齐的语言、框架或第三方依赖。
4. **上游未就绪时使用本地 Stub/Mock**：
   - 若本模块依赖的上游接口（如 M2 时间资源锁、M3 统一工单）尚未实现，请依据 `contracts/` 定义在**本模块目录内**实现 Mock/Stub，禁止跨分支或跨目录改动上游代码。
5. **提交前强制越界检查**：
   - 每次 `git commit` 前必须执行 `bash scripts/check-ownership.sh`，确保返回码为 `0`（零越界文件修改）。
