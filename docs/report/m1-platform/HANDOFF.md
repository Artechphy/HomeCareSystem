# M1 平台框架与设计基线交接文档（HANDOFF）

> **交接日期**：2026-12-10  
> **当前分支**：`feat/m1-platform`（基线提交 `6f18c88` 位于 `main` / `develop`；M1 设计与原型增量提交至 `65c127c`）  
> **当前阶段**：**设计阶段完成（M1 分析建模 + 政务适老化交互样张 + 8 类对象 Mock 数据视图 + 第 5 章数据建模 + 完整 PRD v1.0）**；本阶段**尚未实现后端代码**（`backend/` 保持初始空骨架），未开启后端审计。

---

## 1. 仓库状态与提交记录

### 1.1 分支现状

| 分支 | 当前指向 | 状态说明 |
|---|---|---|
| `main` / `develop` | `6f18c88` | 共享架构骨架、Git 分支协作手册、关键路径图、所有权校验脚本 |
| `feat/m1-platform` | `65c127c`（含本交接单提交） | **领先 `develop` 4+ 个提交**：完整前端壳与政务适老化原型、8 类对象 Mock 视图、第 5 章数据建模、M1 SQL 草案、完整 PRD v1.0 |
| `feat/m2-dispatch` / `feat/m3-fulfillment` / `feat/m4-contract` | `6f18c88` | 尚未开始业务开发；待 `feat/m1-platform` 评审合入 `develop` 后，各分支执行 `git rebase develop` 即可获取平台壳与契约基线 |

### 1.2 `feat/m1-platform` 关键提交链

1. `6f18c88` — 共享仓库初始化、目录所有权隔离架构、[Git 分支手册](../../git-branch-handbook.md)、[关键路径图](../../critical-path.md)、[check-ownership.sh](../../../scripts/check-ownership.sh)
2. `13c97a5` — M1 前端壳（React 19 + TypeScript + Vite + pnpm）、零冲突插件注册表、三端入口、403 RBAC 守卫、8 类核心对象响应式 Mock 数据视图与 [platform-contract.md](../../../contracts/m1-platform/platform-contract.md)
3. `334a016` — 基于政务办事 App 适老化参考截图重构风格与交互：[02-app-style-guide.md](02-app-style-guide.md)（政务蓝顶栏、12306 无障碍关怀工具栏、老人/劳务移动 App 视口与固定底部 Tab、2 列大色块卡片、随申办三步预约向导、非自动消失确认弹窗）
4. `f06a623` — 通过 Codex CLI (`gpt-6.2-sol`) 完成第 5 章数据建模：[03-data-modeling.md](03-data-modeling.md)、[data-model-alignment.md](../../../contracts/m1-platform/data-model-alignment.md)、[01_schema.sql](../../../database/m1_platform/01_schema.sql)、[02_seed.sql](../../../database/m1_platform/02_seed.sql)
5. `65c127c` — 导出完整产品需求文档：[04-product-requirements-prd.md](04-product-requirements-prd.md)（覆盖报告第 1–4 章与 M1–M4 功能/用例/非功能/验收标准）

> **本地未跟踪文件提醒**：仓库根目录存在用户本地放入的 `assets/style/`（含 6.2MB 截图参考压缩包与 28 张参考图）。因该路径不在 `feat/m1-platform` 允许写入目录内，**未纳入 Git 提交**；建议后续移出仓库或在对齐分支决定是否加入 `.gitignore`。

---

## 2. 交付资产索引（按使用目的）

| 用途 | 必读文件 |
|---|---|
| **AI Agent 启动规则** | [AGENTS.md](../../../AGENTS.md) · [docs/git-branch-handbook.md](../../git-branch-handbook.md) |
| **排期与关键阻塞点** | [docs/critical-path.md](../../critical-path.md) |
| **完整需求与用例（报告 1–4 章）** | [docs/report/m1-platform/04-product-requirements-prd.md](04-product-requirements-prd.md) |
| **完整数据建模（报告第 5 章）** | [docs/report/m1-platform/03-data-modeling.md](03-data-modeling.md) |
| **App 视觉与适老化规范** | [docs/report/m1-platform/02-app-style-guide.md](02-app-style-guide.md) |
| **跨模块接口与数据契约** | [contracts/m1-platform/platform-contract.md](../../../contracts/m1-platform/platform-contract.md) · [contracts/m1-platform/data-model-alignment.md](../../../contracts/m1-platform/data-model-alignment.md) |
| **M1 独占建表与种子 SQL** | [database/m1_platform/01_schema.sql](../../../database/m1_platform/01_schema.sql) · [database/m1_platform/02_seed.sql](../../../database/m1_platform/02_seed.sql) |
| **前端平台壳与 Mock 数据源** | [frontend/shell/](../../../frontend/shell) · [frontend/modules/m1_platform/](../../../frontend/modules/m1_platform) |

---

## 3. 快速启动与队友接手指南

### 3.1 启动前端平台壳与 Mock 数据视图

```bash
cd frontend/shell
pnpm install
pnpm dev
# 浏览器访问 http://127.0.0.1:5173/
```

- 点击顶部 **「老人端 App / 劳务端 App / 平台后台」** 切换三方角色并体验双端形态与 `403` 权限守卫；
- 点击顶部 **「Mock 数据视图」** 可直接浏览 4 模块挂载状态、8 类核心对象实时数据表、候选主外键表、标准 API JSON 样本，并支持一键导出 `home-care-mock-snapshot.json`。

### 3.2 成员二 / 三 / 四如何零冲突接入本框架

待 `feat/m1-platform` 经小组评审合入 `develop` 后，其他三位成员只需执行：

```bash
git checkout feat/m2-dispatch   # 或 m3-fulfillment / m4-contract
git rebase develop
```

1. **前端接入（零修改 `frontend/shell/`）**：在各自独占目录 `frontend/modules/m{2,3,4}_*/` 下新增 `plugin.tsx` 并默认导出 `ModulePlugin`（格式见 [platform-contract.md](../../../contracts/m1-platform/platform-contract.md)）。平台壳的 `moduleRegistry.ts` 会通过 `import.meta.glob` 自动用你的真实页面替换内置 `MOCK_ADAPTER` 视图。
2. **数据库建表**：参照 [03-data-modeling.md](03-data-modeling.md) 第 5.4 节与 [data-model-alignment.md](../../../contracts/m1-platform/data-model-alignment.md)，在各自目录 `database/m{2,3,4}_*/` 编写 `01_schema.sql` 与 `02_seed.sql`（严格使用 `m2_` / `m3_` / `m4_` 表前缀，跨模块采用逻辑外键）。
3. **提交前必检**：每次 `git commit` 前运行 `bash scripts/check-ownership.sh`，确保零越界文件修改。

### 3.3 持久化 Codex 会话接续信息（供成员一后续使用）

- **工具路径**：`~/.gemini/config/plugins/agy-coder/scripts/codex_runner.py`
- **`impl` 会话 ID**：`01a25f0a-5105-7dc2-b78a-c390b08d4682`（已锁定模型 `gpt-6.2-sol`，工作区 `/Users/artechphy/Documents/作业/大三上/系统分析与设计/大作业/home-care`）
- **最近一次日志**：`~/.gemini/antigravity/plugin_data/agy-coder/logs/home-care-ce19833278/20261210T082040Z-impl.jsonl`
- 后续进入后端或数据层续接时，直接调用 `--slot impl` 复用该会话缓存，无需重传全仓背景。

---

## 4. 已验证证据与已知边界

### 4.1 本轮已通过的真实检验

- **前端构建**：`cd frontend/shell && pnpm build`（`tsc --noEmit && vite build`）通过，零类型/打包错误。
- **浏览器交互实测（`http://127.0.0.1:5173/`）**：验证了老人端 App 壳与服务码卡片、2 列大色块入口、随申办三步预约向导、冲突拦截后的非自动消失模态弹窗、12306 无障碍工具条、劳务端/管理后台切换、越权 `403` 路由拦截、以及 8 类实体 Mock 数据视图，零控制台报错。
- **M1 SQL 完整性检验**：在内存 SQLite 中导入 `01_schema.sql` + `02_seed.sql`，`integrity_check = ok`、`foreign_key_check = 0` 违规；20 组约束反例（角色错挂、非法枚举、负时长、重复手机号/技能等）均被拒绝；与前端 6 用户、5 服务、9 技能及 90 个类型字段 100% 映射核对通过。
- **Mermaid 图表语法**：第 5 章 3 张 `erDiagram` 经 Mermaid 12.3.0 解析通过；PRD 7 张流程图/时序图/状态机图全部通过格式核验。

### 4.2 已知 Mock 样张边界（下游建表与联调前须知）

1. **历史工单引用缺口**：Mock 结算记录 `SET-2026-02` 引用历史工单 `WO-2026-098`，但当前 `workOrders` 列表未包含该历史单；M2/M3 编写联调种子 SQL 前需共同补齐或更正。
2. **多服务单窗口时长语义**：合同 `CTR-2026-01` 包含 `SVC-01`（120m）+ `SVC-02`（60m）= 180m，但约定窗口为 `09:00–11:00`（120m）；须由 `ADR-003` 明确组合服务的时长校验口径。
3. **快照时间范围差异**：`WO-2026-101` / `104` 在 `timeWindowSlots` 中无同日历史占用，`SLOT-005` / `006` 为 12 月 14 日未来合同占用且尚未生成对应工单；M2/M3/M4 联调时需对齐历史释放与未来滚窗策略。

---

## 5. 下一步待办与待拍板清单（按优先级）

1. **小组 Align 1 / M2 拍板（优先，决定能否解封后端实现）**：
   - 创建 `contract/align-adr` 分支，在 [docs/adr/](../../adr/README.md) 正式落盘以下 4 项决策：
     - `ADR-001`：冻结后端语言/框架、数据库引擎（如 MySQL 8 / PostgreSQL）与本地运行方式；
     - `ADR-002`：确认结算表拆分方案（推荐 `m2_once_settlement` + `m4_period_settlement` + 统一只读 DTO）；
     - `ADR-003`：确认时间窗口左闭右开语义、缓冲时间与多服务单窗口时长校验规则；
     - `ADR-004`：确认服务码签到、到达确认与迟到/补签异常处理边界。
2. **将 `feat/m1-platform` 合并至 `develop`（Align 1 Gate）**：
   - 先处理根目录未跟踪的 `assets/`（移出仓库或走对齐分支更新 `.gitignore`），确保 `bash scripts/check-ownership.sh` 洁净通过；
   - 合并 `feat/m1-platform` → `develop`，通知 M2/M3/M4 执行 `git rebase develop` 同步平台壳、PRD 与数据建模基线。
3. **推进课程报告第 6 章过程建模（如继续留在设计阶段）**：
   - 依据 PRD 用例与第 5 章数据模型，补充上下文 DFD、功能分解图、事件图、系统 DFD 与数据结构定义。
4. **进入 M3 后端实现时的提醒**：
   - 仅在 `ADR-001` 冻结后启动 `backend/core/` 与 `backend/modules/m1_platform/` 实现，并可继续复用上述 `agy-coder` 的 `impl` 会话。
