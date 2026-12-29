---
name: home-care-merge
description: 用于 home-care 项目从四模块长期分支迁移到单一 main。整合 M1、M2、M3，处理 M2 独立历史、公共契约重复和真实调用，迁移 M4 开发基线并交付分角色验收单。适用于执行、演练、续跑和审查本次合并。
---

# 居家养老项目主干迁移

目标是让团队尽快在同一个可运行版本上迭代。保留现有业务实现和成员贡献，按原设计修复集成故障。M4 由成员四在新基线上继续开发，不等合同功能完成，不代写 M4。单主干指只有 main 持续接收集成，允许短期任务分支与历史存档。

## 当前目录与已迁移主干判断

截至本次文档重构基线 38cf515，远端 main 已接收 PR #1，main 与 M4 远端同一提交，旧 develop/模块分支保留历史。先执行只读 `git ls-remote --symref origin HEAD 'refs/heads/*'`、`git fetch origin main feat/m4-contract`，核对当前 main 中原 M3 提交祖先、M2 导入清单及实际模块树、M4 与 main 的左右提交数。若迁移已完成，按 [当前 Harness](../../../harness/README.md) 复验并更新交接，不重复导入或推送。运行 inventory.py 仅用于历史拓扑或只读调查。该脚本中的旧物理目录只适用于迁移前提交，当前统一目录见架构文档。

以下阶段命令专用于迁移前隔离副本，使用该旧提交当时的分支手册、docs/baseline、docs/report 与 .agent/skills/home-care-report 工具。现行树的历史路径映射见 [归档索引](../../../archive/README.md)，当前业务入口见 [产品](../../../docs/product.md)、[架构](../../../docs/architecture.md)、[流程](../../../docs/flows.md)；实际联调入口是 `./harness/run verify all`。本 Skill 保留原授权边界与恢复方案，不能据旧流程再次改写已发布 main。

## 1. 确定范围和现场

- 只讨论、检查或制订计划时只读。要求执行时从隔离集成开始，按用户已授予的权限推进。逐项区分本地提交、推送候选、合入 main、切换默认分支、更新 M4 远端和发消息。已授权的步骤不重复确认。没有远端授权也要完成本地可做的工作，交付可恢复的候选和验收单。删除旧分支、改写已发布历史、放宽保护规则须有专门授权。
- 在原仓库运行 `git branch --show-current`、`git status -sb`、`git worktree list`、`git branch -avv`。检查未推送、未跟踪和其他工作树中的独立成果。不要切走用户分支、清理、自动 stash 或覆盖未提交工作。保留 Skill 的绝对路径，旧分支可能没有它。
- 先读 AGENTS.md、docs/git-branch-handbook.md、docs/baseline/overall-architecture.md、contracts/README.md、docs/critical-path.md、docs/adr/ 已冻结决策，以及 docs/baseline/development-design/ 下的 02-cross-module-flows.md、03-integration-guide.md、04-acceptance-plan.md。编码、测试、联调前读并执行 `.agent/skills/home-care-report/SKILL.md`。按分支在动手前建立或续写记录，保留首次失败、修改和复测。
- 旧手册将 main 限于里程碑，并以 develop 为汇合点。确认用户是否已授权改为单主干。未授权时仍可做隔离候选，提交规则变更提案，不能宣布已切换。确认过的迁移范围优先，不能借迁移绕过所有权、评审或服务端保护。

## 2. 锁定输入

在原仓库根目录执行以下命令。先检查远端地址的认证方式，不把凭据写入命令、日志或文档。使用不含凭据的 origin 地址和系统凭据管理器。若用户要求离线，使用本地完整副本并标注引用时效。

```bash
set -e
SKILL="$PWD/.agents/skills/home-care-merge"
RUN="$(mktemp -d)"
git ls-remote --symref origin HEAD 'refs/heads/*' > "$RUN/heads.before"
git clone --no-checkout --branch develop "$(git remote get-url origin)" "$RUN/repo"
cd "$RUN/repo"
git switch --detach origin/develop
python3 "$SKILL/scripts/inventory.py" > "$RUN/inventory.json"
git bundle create "$RUN/before.bundle" --all
git bundle verify "$RUN/before.bundle"
```

若远端已没有 develop，跳过上述克隆命令，改用 main 检查既有迁移。每次新 shell 恢复 RUN、SKILL 和锁定值，先用 pwd 和 git rev-parse --show-toplevel 确认只在新副本操作。记录 RUN 路径，长任务将副本和 bundle 存在可持久保留的私有目录。脚本只读本地 origin 缓存。逐项核对 heads.before 与 JSON 的完整 SHA，检查额外分支和默认分支。远端变化先刷新、复核，不能只相信本地分支名。bundle 不含其他机器未推送内容。续跑先比对已有记录、工作树、已合入的 SHA 和模块树，禁止重复导入。若 develop 已退役或分支改名，先核实 main 中的迁移记录，改做缺项复核，不重建旧拓扑。

记录锁定值，以下变量均指副本的初始远端提交。

```bash
D=$(git rev-parse origin/develop)
M2=$(git rev-parse origin/feat/m2-dispatch)
M3=$(git rev-parse origin/feat/m3-fulfillment)
M4=$(git rev-parse origin/feat/m4-contract)
```

首次观察时 main、M1 已被 D 包含，M2 无共同祖先，M3 领先，M4 与 D 相同。以实际结果为准。main 或 M1 有独有提交时先逐项审阅、保留并在正确分支集成。多共同祖先、意外断史或来源不明时先查清，不能用覆盖整个目录解决。M4 独有工作单独保护，不纳入前三模块的验收前提。

## 3. 在隔离副本逐段集成

仅在全新副本使用本地 develop 作为旧手册规定的阶段基线，绝不推送它。每段从本地 develop 新建对应短分支，先用 `python3 .agent/skills/home-care-report/record.py new M1-MERGE "公共契约集成"` 一类命令建记录，更换模块号和标题。合并操作需要干净索引时先独立提交已填好的计划记录。每次提交前执行以下检查，检查失败先定位，不得关闭脚本。

```bash
git status --short -uall
git diff --cached --stat
git diff --cached --check
git -c core.quotePath=false diff --cached --name-status --no-renames
bash scripts/check-ownership.sh
```

只暂存审核过的文件。若检查器将中文路径引号误判，先确认原始路径确实属于本模块，再在隔离副本设置 `git config --local core.quotePath false` 并重跑，仍要检查重命名两端。报告用 record.py check 校验。提交后再次核对 `git diff --name-status --no-renames develop HEAD` 和所有权。阶段验证通过、工作树干净后保存分支名和 SHA，执行 `git switch develop && git merge --ff-only <本段分支>`。这一步不创建提交。禁止在 develop/main 直接开发，禁止把所有模块的修改放进 release 分支。后续修复从最新阶段基线另开所属模块分支。

### A. fix/m1-visit-contracts

比较 contracts/shared/development-kit/java、M2 的 backend/core/src/main/java/com/homecare/core/contract/visit 和 M3 的 backend/modules/m3_fulfillment/src/main/java/com/homecare/core/contract/visit。用 git show 从锁定提交取文件，归一换行与末尾空白后核对签名、字段、枚举。仅当语义一致时，将共享开发包中的八份 Java 定义放入 core 的上述路径。包括 VisitTypes、SettlementQueryProvider 和 Contract、Fulfillment、Reservation、TimeResource、VisitContact、WorkOrder 六个 Facade。差异涉及契约时转 contract/align-* 提案，不能挑一边覆盖。验证 M1 编译和现有测试。

### B. fix/m3-fulfillment-integration

先查 M3 独有变更。如均在所有权范围内且尚未合入，使用 `git merge --no-ff --no-commit "$M3"` 保留原提交历史。在该次提交前只移除已核对的 M3 临时契约副本和对应 PACKAGE-NOTE.txt。检查冲突、暂存树和生产源码，确保每个全限定类只有一个定义。M3 已在基线时只处理残留问题。有越界文件时拆分审阅，不能把无关改动一起带入。验证 M3 在没有 M4 时合同来源拒绝建单。

### C. fix/m2-dispatch-integration

若 M2 已同源，按 B 的历史保留方式审查合入。无共同祖先时禁止整树合并、直接挑拣整仓同步提交或使用三点差异。先审阅 inventory.json 的 module_changes 和 review_separately。两个树间的缺失文件不能直接解释为有意删除。检查旧提交、二进制、脚本、个人信息和历史报告。确认 D 与当前阶段间 M2 路径未被并发修改。以下命令只生成候选补丁。

```bash
git diff --binary --no-renames "$D" "$M2" -- \
  backend/modules/m2_dispatch frontend/modules/m2_dispatch database/m2_dispatch \
  contracts/m2-dispatch docs/report/m2-dispatch tests/m2_dispatch > "$RUN/m2.patch"
git apply --stat "$RUN/m2.patch"
git apply --check --index "$RUN/m2.patch"
```

逐文件确认后再 `git apply --index "$RUN/m2.patch"`。有误删或覆盖时按明确文件清单重新生成并核对。新增工作记录不能被迁移覆盖。保留原作者、原始提交 SHA、导入清单和排除理由，多作者按来源分别注明。逐项核对导入后与原树的差异，避免遗漏。初次预检为 52 项模块内变更、11 项待审，数量会变化。

- core 八份契约归 A。frontend/shell/vite.config.ts 的 8080 → 18080 需与运行配置核实，不能照搬个人端口。
- scripts/check-ownership.sh 保留可执行位。docs/baseline/development-design/m2-dispatch/02-business-model.md 交对齐分支评审，不能因路径含 m2 就当模块私有文件。
- M2 前端若仍只有 .gitkeep，列出页面缺口，先走真实 HTTP 验证。未获开发授权不补写整套页面。

## 4. 验证候选并准备下游验收

从当前阶段基线开 release/main-validation，先建立 shared 记录。按实际 ADR、配置和模块说明确定命令。使用独立 PostgreSQL 16 临时库、合成账号、空闲端口和可控测试时钟。检查测试配置覆盖、脚本内硬编码库名和清库语句，确认只连接临时库再运行。不要改系统时间。按依赖顺序执行 M1、M2、M3 建表和种子，逐文件启用 psql 的 ON_ERROR_STOP，记录约束与初始行数，避免重复导入。

- JDK 21 下运行 `mvn -f backend/core/pom.xml clean verify`，核对 Surefire 实际执行、失败和跳过数。单独检查 docs/report/m2-dispatch/tests 下未纳入 Maven 的测试入口。审阅后在隔离环境运行适用脚本。前端在 frontend/shell 运行 `pnpm install --frozen-lockfile` 与 `pnpm build`。启动实际后端、前端并检查代理、登录、插件挂载、已有页面和真实请求。模块阶段也按此环境运行适用子集。
- 查运行时 Bean 与持久化效果。ReservationFacade、TimeResourceFacade 必须来自 M2，WorkOrderFacade、FulfillmentFacade 来自 M3。排除内存替身抢先注册、重复 Bean 和假成功。M4 缺席时 ContractFacade 可拒绝合同来源，不能返回假成功。
- 按 04-acceptance-plan.md 跑 E1 临时预约到履约结算。检查 assignmentId 对应 visitId、双锁一单、120 分钟、86.67 元及重复请求不增账。E4 检查退单释放双锁、旧码失效、重派新键和唯一有效单。E7 检查越权、未签先退、暂停账号拒写。用真实身份、HTTP、数据库前后记录交叉验证。E2/E3/E5/E6 和 E7 中依赖合同的部分登记待 M4，不能计通过。
- 先保留失败再修复。集成故障回对应模块分支，基于更新后的基线复测。已有业务缺口单列，未通过项不得签为通过。严格区分候选可供测试、业务链路通过和组员验收。共享记录仅提交允许的联调材料。若需返回模块修复，先保存本轮记录并按第 3 节推进基线，下一轮另开发布分支。

## 5. 切换主干与 M4

1. 从最后通过验证的本地 develop 派生 contract/align-main-trunk，提交已获授权的规则变更。同步 AGENTS.md、分支手册、关键路径、README、所有权脚本及报告工具中实际依赖 develop 的入口。长期基线切到 main，保留模块边界和直接写 main 的限制。验证旧 develop 仍存在时也检查正确基线，测试合法模块、跨模块、中文路径、受保护分支和历史断裂。规则切换前先用原检查器验证旧规则允许的路径；新 Skill 的精确白名单和手册增量先单独审查，在相应规则生效后再引入三个文件。规则切换提交还要用上一版检查器复核，并用新检查器跑正反例。新检查器在迁移分支应能明确指定已核实的本段起点，迁移完默认以 origin/main 为基线，不能用新脚本给自身放行。若本 Skill 仅存在于发起工作树，按授权将其三个文件与对应手册和白名单增量一并带入，保留其他对齐任务的修改。
2. 固定候选 SHA，重新从干净副本验证最终树。核对原 main、D、M3 的祖先关系与 M2 来源清单。再次查询远端 heads 与默认分支，对照快照处理新增提交。仅在授权和验收条件满足时推送明确的候选分支并按仓库规则走 PR 到 main，保留提交历史。若 PR 合并需他人操作，交付链接与待办。禁止强推、批量推送或覆盖并发提交。合入后核验远端 main 的实际 SHA、树和检查结果；授权后再切默认分支，并以 git ls-remote --symref origin HEAD 验证。旧分支先保留，单主干不要求删除历史。
3. M4 必须基于实际合入后的 main。重新 fetch 并比较 `git rev-list --left-right --count origin/main...origin/feat/m4-contract`。右侧为零时无须重放提交，可从 main 开短期 feat/m4-*，如已授权更新原分支则只做快进。右侧非零时先备份旧 tip，在新的本地短分支上重放核实过的 M4 独有提交；确认旧基点后使用 `git rebase --onto origin/main <旧基点> <新短分支>`。有合并提交、断史或混入他人改动时先审阅提交图，单独迁移有效增量。冲突不明执行 git rebase --abort，保留原分支。用 range-diff、所有权检查、编译及 M4 适用测试复核。发布时优先新分支，不改写已发布历史。
4. 对成员四本地未推送工作，交付同样的检查和备份步骤。先确认工作区与本地独有提交，再从备份分支迁移；远端同步不能证明成员本机已同步。main 未合入时只能基于候选演练，不能报告已完成变基。
5. 每个阶段记录恢复点。发布前可从上一个通过的 SHA 新建分支重试。发布后发现回归，用独立修复或经审阅的 revert PR 恢复，保留现场和证据，不把共享 main 重置到旧 SHA。

## 6. 交接输出

交付版本 SHA、分支关系、原作者与迁移清单、实际命令和结果、失败与复测、报告路径、原始快照位置、未授权或未验证项目。续跑时指出第一个未完成步骤。生成三份可直接转发的验收单，未经明确授权不代发。

| 收件人 | 复核内容 |
|---|---|
| M2 | E1 预约与派单、时间锁、E4 退单重派、重复请求 |
| M3 | E1 建单与履约、结算凭证、E4 旧码失效、E7 权限 |
| M4 | 新主干同步、独有工作保护、共享接口编译与接入条件，后续合同用例 |

每单写明固定版本、启动方式、角色、输入、预期状态与行数、禁止发生的写入、证据位置和反馈方式。使用通过、失败、阻塞、未验证四种状态。区分真实页面、真实 API、测试替身和历史记录。验收可以与下一轮迭代并行，反馈必须指向实际受测版本。
