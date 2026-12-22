# Git Branch 协作工作手册（AI Agent & 四人小组共用）

> **适用仓库**：`home-care`（居家养老服务管理系统）  
> **阅读对象**：四位模块负责人及其使用的 AI 编程 Agent（Antigravity / Codex / Claude Code / Cursor 等）  
> **核心目标**：在模块化单体共用架构下，实现**按分支纵向开发、物理路径互斥、契约先行解耦、联调零覆盖冲突**。

---

## 0. Agent 启动自检协议（Mandatory Boot Protocol）

当任何 AI Agent 被指派执行本仓库任务时，**在修改任何文件之前**，必须按顺序执行以下 5 步自检：

1. **确认所在分支与角色身份**
   ```bash
   git status -sb
   git branch --show-current
   ```
   - 若当前分支为 `main` 或 `develop`：**立即停止编辑**，先切换到对应模块分支（如 `feat/m2-dispatch`）或从最新 `main` 切出新分支。
   - 若用户未指明负责模块：**先向用户确认角色（M1/M2/M3/M4）**，不得猜测。
2. **确认当前分支的读写边界**
   - 核对本文档「第 2 节：目录所有权矩阵」。
   - **允许写入（Allowlist）**：仅限本模块专属目录。
   - **只读引用（Read-Only）**：`docs/baseline/`、他人 `contracts/`、他人模块代码、受保护共享文件。
3. **核对最新基线与上游契约**
   - 必读：[docs/baseline/overall-architecture.md](baseline/overall-architecture.md)（业务范围与禁止扩张项）。
   - 必读：[contracts/README.md](../contracts/README.md) 与所依赖上游的 `contracts/m*/` 文件。
   - 核对 [docs/adr/](adr/)：若 `ADR-001` 尚未冻结技术栈，禁止擅自引入未对齐的框架或改写公共底座。
4. **验证工作区同步状态**
   - 开发新需求前，先确认是否需要从 `main` 同步最新契约与平台底座（见第 4.2 节）。
5. **提交前强制执行越界校验**
   ```bash
   bash scripts/check-ownership.sh
   ```
   - 仅当脚本退出码为 `0` 时，才允许执行 `git commit` / 推送 PR。

---

## 1. 分支拓扑与治理规则

### 1.1 分支结构图

```mermaid
flowchart LR
    MAIN["main（唯一持续集成主干）"]
    M1["feat/m1-* / fix/m1-*"]
    M2["feat/m2-* / fix/m2-*"]
    M3["feat/m3-* / fix/m3-*"]
    M4["feat/m4-* / fix/m4-*"]
    ALIGN["contract/align-*"]
    REL["release/*"]
    MAIN --> M1 & M2 & M3 & M4 & ALIGN & REL
    M1 & M2 & M3 & M4 & ALIGN & REL -->|PR 审核合入| MAIN
```

### 1.2 分支清单与保护级别

| 分支名 / 命名模式 | 维护者 | 生命周期 | 写入规则 | 合入目标 |
|---|---|---|---|---|
| `main` | 全员共治（成员一协调） | 永久 | 唯一持续集成主干；禁止直接提交 | — |
| `develop` | 全员共治 | 历史存档 | 保留旧历史，不再接收开发合入 | — |
| `feat/m1-*`、`fix/m1-*` | 成员一 | 短期 | M1 所有权目录 | `main` |
| `feat/m2-*`、`fix/m2-*` | 成员二 | 短期 | M2 所有权目录 | `main` |
| `feat/m3-*`、`fix/m3-*` | 成员三 | 短期 | M3 所有权目录 | `main` |
| `feat/m4-*`、`fix/m4-*` | 成员四 | 短期 | M4 所有权目录 | `main` |
| `contract/align-*` | 提案人发起、相关成员审阅 | 短期 | 公共契约、ADR、共享规范与工程配置 | `main` |
| `release/*` | 全员联调 | 短期 | 汇总共享报告、SQL 与 E2E 验证 | `main` |

旧长期模块分支作为历史来源保留。后续开发基于最新 `origin/main` 新建所属模块的短期分支。正在开发的 M4 可在完成自己的未提交工作保护后快进到新主干，之后按短期分支流程提交。

---

## 2. 共用架构与绝对所有权矩阵（Zero-Conflict Architecture）

本仓库采用**模块化单体（Modular Monolith）+ 六层纵向隔离**。冲突不是靠“大家合并时小心”解决的，而是通过**互斥目录路径 + 命名空间前缀 + 插件式挂载**在结构上消除。

### 2.1 机器可读所有权矩阵（Ownership Matrix）

| 分支前缀 | 允许写入路径（Allowlist，其余路径默认只读） | 命名空间前缀（表 / API / 错误码 / 报告图） |
|---|---|---|
| `feat/m1-*`, `fix/m1-*` | `docs/report/m1-platform/`<br>`contracts/m1-platform/`<br>`database/m1_platform/`<br>`backend/core/`<br>`backend/modules/m1_platform/`<br>`frontend/shell/`<br>`frontend/modules/m1_platform/`<br>`tests/m1_platform/` | 表：`sys_*`, `m1_*`<br>API：`/api/common/*`, `/api/m1/*`<br>错误码：`10000-11999`<br>图表：`m1_fig_*` |
| `feat/m2-*`, `fix/m2-*` | `docs/report/m2-dispatch/`<br>`contracts/m2-dispatch/`<br>`database/m2_dispatch/`<br>`backend/modules/m2_dispatch/`<br>`frontend/modules/m2_dispatch/`<br>`tests/m2_dispatch/` | 表：`m2_*`<br>API：`/api/m2/*`<br>错误码：`12000-12999`<br>图表：`m2_fig_*` |
| `feat/m3-*`, `fix/m3-*` | `docs/report/m3-fulfillment/`<br>`contracts/m3-fulfillment/`<br>`database/m3_fulfillment/`<br>`backend/modules/m3_fulfillment/`<br>`frontend/modules/m3_fulfillment/`<br>`tests/m3_fulfillment/` | 表：`m3_*`<br>API：`/api/m3/*`<br>错误码：`13000-13999`<br>图表：`m3_fig_*` |
| `feat/m4-*`, `fix/m4-*` | `docs/report/m4-contract/`<br>`contracts/m4-contract/`<br>`database/m4_contract/`<br>`backend/modules/m4_contract/`<br>`frontend/modules/m4_contract/`<br>`tests/m4_contract/` | 表：`m4_*`<br>API：`/api/m4/*`<br>错误码：`14000-14999`<br>图表：`m4_fig_*` |
| `contract/align-*` | `contracts/`<br>`docs/adr/`<br>`docs/baseline/`<br>`docs/git-branch-handbook.md`<br>`docs/critical-path.md`<br>`README.md`, `AGENTS.md`, `.gitignore`<br>`.agent/skills/home-care-report/` 下仅限 `SKILL.md`、`report-map.md`、`record-template.md`、`record.py`<br>`.agents/skills/home-care-merge/` 下仅限 [SKILL.md](../.agents/skills/home-care-merge/SKILL.md)、`agents/openai.yaml`、`scripts/inventory.py`<br>`scripts/` 及根目录工程配置（如 `docker-compose.yml`） | 公共规范与跨模块决策 |
| `release/*` | `docs/report/shared/`<br>`database/schema/`<br>`tests/e2e/`<br>`scripts/` | 最终报告总装、全量 SQL 导出与 E2E 联调证据 |

### 2.2 五大零冲突隔离机制

1. **后端模块挂载解耦**：
   - 成员一在 `backend/core/` 提供统一入口、认证鉴权上下文、全局异常处理及**模块自动注册/插槽机制**。
   - 成员二/三/四仅在各自 `backend/modules/m{2,3,4}_*/` 编写 Controller/Service/Repository，并通过约定的导出入口挂载，**不编辑同一个全局路由注册大文件**。
2. **前端三端壳解耦**：
   - 成员一在 `frontend/shell/` 维护「老人端线上大厅 / 劳务人员工作台 / 平台管理后台」三套逻辑导航壳和公共组件。
   - 成员二/三/四仅在各自 `frontend/modules/m{2,3,4}_*/` 导出模块路由表与页面，由壳工程按约定的模块清单自动装配。
3. **数据库按模块分文件与严禁跨写**：
   - 每人仅维护自己目录的建表脚本与测试种子（如 `database/m2_dispatch/01_schema.sql`、`02_seed.sql`）。
   - **禁止跨模块直接 `INSERT/UPDATE/DELETE` 他人业务表**；跨模块数据访问一律通过对方暴露的**模块服务接口或契约只读视图**。
   - 课程要求提交的「完整数据库 SQL 文件」在 M4 阶段由脚本按依赖顺序（`m1` → `m2` → `m3` → `m4`）自动拼装到 `database/schema/`，不手工多人合写同一份大 SQL。
4. **跨模块依赖的 Mock/Stub 隔离**：
   - 例如：M3 阶段成员四开发长期合同时，需要调用 M2 的「时间窗口资源锁」和 M3 的「统一工单创建」。
   - 若 M2/M3 真实代码尚未合入 `main`，成员四必须在 `backend/modules/m4_contract/mocks/`（或对应测试夹具目录）依据 `contracts/m2-dispatch/` 与 `contracts/m3-fulfillment/` 实现本地 Mock，确保本分支随时可独立运行测试；待上游合入 `main` 后再通过依赖注入切换为真实实现。
5. **课程九章报告分片协作**：
   - 按 [报告留痕 Skill](../.agent/skills/home-care-report/SKILL.md) 在编码时同步记录实验过程和项目报告素材。各模块只写自己报告目录的 `worklog/`，发布分支在 `docs/report/shared/worklog/` 记录联调和交付。对齐分支维护公共规范，不能代写各模块的实测结果。
   - 报告文字、Mermaid 源码与实测截图按模块放入 `docs/report/m{1..4}-*/`。
   - 图片命名强制带模块前缀（如 `m3_fig_state_machine.png`），彻底杜绝图片文件名覆盖与大文档冲突；M4 阶段统一汇总排版并自动生成目录。

---

## 3. 跨模块契约与共享对象协作协议

根据基线文档第 11 节，以下 4 类共享边界必须严格按契约执行，严禁私下约定或直接改他人代码：

| 共享边界 | 提供方（唯一写手） | 消费方 | 必须对齐的最小契约内容 |
|---|---|---|---|
| **用户 / 角色 / 服务项目** | 成员一 (`contracts/m1-platform/`) | M2、M3、M4 | 当前用户 ID、角色枚举（`ELDER`/`WORKER`/`ADMIN`）、服务项目 ID 与基础时长/分类、鉴权中间件接口 |
| **共享时间窗口与资源占用** | 成员二 (`contracts/m2-dispatch/`) | M4（合同排期）、M3 | 窗口语义（左闭右开/起止时刻）、冲突检测接口、原子占用与释放接口（支持来源标记 `TEMP_RESERVATION` / `LONG_CONTRACT`） |
| **统一服务工单与履约凭证** | 成员三 (`contracts/m3-fulfillment/`) | M2（临时工单）、M4（合同工单与薪资依据） | 统一建单接口（含幂等键 `idempotency_key`、来源类型 `source_type`、来源 ID `source_id`）、工单状态机枚举、履约结果与评价查询接口 |
| **结算记录规范** | M1 协调，M2/M4 通过 `ADR-002` 对齐 (`contracts/shared/`) | M1、M2、M4 | 明确结算单统一结构与写入隔离：M2 负责按次报酬结算规则，M4 负责合同周期薪资规则，避免双写冲突 |

### 契约变更流程（Contract Change SOP）

1. **提出需求**：消费方在变更前与提供方对齐字段/行为差异（或在对应契约目录下提 Issue / 讨论记录）。
2. **契约分支修改**：由提供方（若涉及公共规范则由牵头人）从最新 `main` 切出 `contract/align-<topic>`，更新 `contracts/` 与 `docs/adr/`。
3. **双签合入**：相关消费方确认无歧义后合入 `main`。
4. **全员同步**：其他三条分支执行 `git rebase main` 获取新契约并更新本地 Mock 或适配层。

---

## 4. 标准 Git 操作剧本（Agent Runnable SOP）

### 4.1 首次拉取与切换个人分支

```bash
# 查看所有分支
git branch -a

# 切换到自己的长期模块分支（以成员三为例）
git fetch origin
git switch -c feat/m3-checkin-state-machine origin/main
```

### 4.2 同步上游契约与底座（推荐每日或每次对齐后执行）

```bash
# 若已绑定远端 origin
git fetch origin
git rebase origin/main

# 若在纯本地联调环境
git rebase main
```

> **冲突处理铁律**：
> - 由于所有权目录互斥，正常开发下不会出现业务代码冲突。
> - 若 rebase 发生冲突，**只允许保留/调整本模块目录代码**；如果冲突出现在他人目录或 `contracts/shared/`，**立即中止**（`git rebase --abort`）并向人类汇报，严禁擅自用 `ours/theirs` 覆盖他人变更。

### 4.3 开发、自检与规范提交

```bash
# 1. 运行模块自测（按 M2 冻结的技术栈命令执行）

# 2. 强制执行分支所有权边界校验
bash scripts/check-ownership.sh

# 3. 暂存并按 Conventional Commits 规范提交
git add <本模块路径>
git commit -m "<type>(<scope>): <简明中文或英文说明>"
```

**提交信息规范（Commit Convention）**：
- `type`：`feat`（新功能）、`fix`（修复）、`docs`（文档/报告/建模）、`contract`（契约变更）、`test`（测试与验收数据）、`chore`（脚手架与配置）
- `scope`：`m1` / `m2` / `m3` / `m4` / `shared` / `release`
- 示例：
  - `docs(m2): 补充预约派单流程图与时间窗口数据模型`
  - `contract(m3): 冻结统一工单创建接口与幂等键字段`
  - `feat(m4): 实现周/月周期计划展开与本地Mock测试`

### 4.4 合入主干与里程碑

- 个人模块分支、对齐分支或发布分支通过 PR 合入 `main`，保留贡献历史。合并前须通过所有权检查、模块测试及实际受影响的集成验证。
- 发现跨模块问题时在对应模块短期分支修复，避免合并 PR 混入未经审核的其他模块代码。
- 所有权脚本默认基于 `origin/main`（纯本地时使用 `main`）；检查无共同祖先的分支会失败。历史独立分支先按迁移清单保存有效增量。
- 仅本次主干迁移的 `contract/align-main-trunk` 可使用 `bash scripts/check-ownership.sh --migration-base <已核实阶段起点完整SHA>`；迁移前后分段提交仍按原规则逐一复核。
- Align 1/2/3 和最终交付的业务验收要求仍适用。里程碑通过后在实际受验收的主干提交打相应标签；M4 未完成前不标记完整系统验收通过。

---

## 5. AI Agent 硬性约束清单（Hard Guardrails）

任何 AI Agent 在本仓库工作时，以下行为被视为**违规操作**：

1. **禁止直接向 `main` 或历史分支 `develop` 提交业务代码**。
2. **禁止 `git push --force` / `--force-with-lease` 到 `main` 或 `develop`**（仅允许在个人短命特性分支 rebase 后谨慎同步）。
3. **禁止越界“顺手修复”**：即使在阅读他人模块代码时发现 bug 或字段不一致，也**不得直接编辑他人目录**；应记录问题（写清文件路径、现象与建议修复）交由对应成员分支处理。
4. **禁止越权冻结未定事项**：技术栈、时间窗口精确语义、算法权重、打卡验证方式、结算归属属于基线第 13 节「尚待研究」项，未经对应 `docs/adr/` 确认不得擅自拍板写死。
5. **禁止虚构运行证据**：课程报告要求的系统实现截图、测试通过数据、SQL 导入结果必须来自真实执行；未实现功能须如实记录在报告说明中。
6. **禁止绕过校验脚本**：不得修改 `scripts/check-ownership.sh` 来放宽自己的分支权限。

---

## 6. 常见异常与一键恢复剧本

### 场景 A：不小心在 `main` 或 `develop` 上改了文件（尚未 commit）
```bash
# 将当前未提交改动暂存，切回自己的分支再弹出
git stash push -u -m "wip-wrong-branch"
git checkout feat/m2-dispatch
git stash pop
bash scripts/check-ownership.sh
```

### 场景 B：不小心把改动提交到了错误的分支（已 commit，未 push）
```bash
# 1. 记录误提交的 commit hash
git log -1 --oneline

# 2. 切到正确分支并挑拣该提交
git checkout feat/m2-dispatch
git cherry-pick <commit-hash>

# 3. 切回误提交的分支并安全回退（仅限未 push 的本地提交）
git checkout develop
git reset --hard HEAD~1
```

### 场景 C：误改了他人目录文件（`check-ownership.sh` 报错）
```bash
# 将被误改的他人文件恢复为 main 基线版本
git checkout main -- <被误改的文件路径>
bash scripts/check-ownership.sh
```

## 文档与 Harness 重构授权（过渡）

在 contract/align-* 分支实施经授权的文档、Harness、历史归档及 E2E 验证工具重构。新增 docs/、harness/、report/、archive/、tests/e2e/ 与项目 report/acceptance Skill 路径权限。业务实现仍按模块所有权保护，其他工作树不受影响。
