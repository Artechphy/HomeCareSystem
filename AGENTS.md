# AGENTS.md — AI Agent 协作启动入口

> 任何 AI 编程助手（Antigravity / Codex / Claude Code / Cursor 等）在本仓库执行修改前，**必须先读取本文件与 [docs/git-branch-handbook.md](docs/git-branch-handbook.md)**。

## 启动自检清单（Mandatory Boot Checklist）

1. **核验当前分支**：运行 `git branch --show-current`。
   - 严禁直接在唯一主干 `main` 或历史分支 `develop` 上修改业务代码。开发分支由最新 `origin/main` 派生，按所属模块用 PR 合入 `main`。
   - 必须位于对应的模块分支（`feat/m1-platform`、`feat/m2-dispatch`、`feat/m3-fulfillment`、`feat/m4-contract` 或其子分支 `feat/m{1..4}-*` / `fix/m{1..4}-*`）或对齐分支（`contract/align-*`）、发布联调分支（`release/*`）。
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

## 编码与报告留痕（项目规则）

- 接到业务分析建模、契约设计、编码、修复、数据库变更、测试、联调或报告整理任务，先读并执行 [home-care-report](.agent/skills/home-care-report/SKILL.md)。直接按路径读取，无需用户重复提醒。纯问答、只读审查和仅维护工具规则时不生成工作记录。
- 模块开发或发布联调时，动手前在自己的报告分片建立或续写任务记录。遇到关键中间结果、失败或可截图的页面时立即保存脱敏证据。修复后追加复测，保留原现象。遵守分支所有权和用户指定的只读范围。
- 每次交接或提交前核查本次记录的章节、需求、实现和验证依据。最终回复注明记录路径、实际验证范围和待补项。缺证据应明确标记，禁止把预期、Mock 或既往记录当成本次真实联调。
