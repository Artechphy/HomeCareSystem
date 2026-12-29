# M1 平台框架全栈交付与交接文档（HANDOFF）

> **更新日期**：2026-12-10  
> **当前分支**：`feat/m1-platform`（已 `rebase` 含 `contract/align-adr` 的最新 `develop`）  
> **当前阶段**：**M1 平台框架全量完成（ADR 冻结 + 公共契约 + PG16 建表与种子 + Spring Boot 3.2.5 / MyBatis-Plus 3.5.6 后端底座与完整 M1 服务 + React 19 前端壳实时 API 联调 + 第 1–8 章报告源文档 + 真实集成与浏览器 E2E 验测）**。

---

## 1. 仓库分支与交付资产索引

### 1.1 分支现状

| 分支 | 状态说明 |
|---|---|
| `develop` | 已合入 `contract/align-adr`（`ADR-001`、`ADR-002`、`contracts/shared/shared-contract.md`、`docker-compose.yml`、`.gitignore`） |
| `feat/m1-platform` | 已完成 M1 全栈底座、后端核心/M1 服务、PG16 SQL、前端壳真实 API 联调、自动化测试及报告第 1–8 章文档；`bash scripts/check-ownership.sh` 零越界通过 |
| `feat/m2-dispatch` / `feat/m3-fulfillment` / `feat/m4-contract` | 待 `feat/m1-platform` 经小组评审合入 `develop` 后，各分支执行 `git rebase develop` 即可零冲突接入前后端底座 |

### 1.2 核心交付物索引

| 类别 | 关键文件 |
|---|---|
| **共享 ADR 与规范** | [ADR-001-tech-stack.md](../../../../docs/decisions/ADR-001-tech-stack.md) · [ADR-002-settlement-ownership.md](../../../../docs/decisions/ADR-002-settlement-ownership.md) · [shared-contract.md](../../../../docs/contracts/shared/shared-contract.md) · [docker-compose.yml](../../../../docker-compose.yml) |
| **M1 对外契约 v1.0** | [platform-contract.md](../../../../docs/contracts/platform/platform-contract.md) · [data-model-alignment.md](../../../../docs/contracts/platform/data-model-alignment.md) |
| **PostgreSQL 16 脚本** | [01_schema.sql](../../../../backend/src/main/resources/db/platform/01_schema.sql)（5 张业务表 + `sys_user_credential` + 序列与索引） · [02_seed.sql](../../../../backend/src/main/resources/db/platform/02_seed.sql)（6 用户含 BCrypt 演示密码 `HomeCare@2026`、5 服务、9 技能） |
| **后端公共底座（零冲突）** | [backend/core/pom.xml](../../../../backend/pom.xml)（`build-helper-maven-plugin` 自动纳管四模块目录） · `com.homecare.core.{api,auth,config,contract,spi}` |
| **M1 后端业务模块** | [backend/modules/m1_platform/](../../../../backend/src/main/java/com/homecare)（`AuthController`、`ServiceController`、`UserController`、`WorkerSkillsController`、`AdminOverviewController`、`M1ModuleDescriptor`、`PlatformFacadeService`） |
| **前端平台壳与 M1 页面** | [frontend/shell/](../../../../frontend)（Vite `/api` 代理、`src/api/client.ts`、`LIVE_API / MOCK_FALLBACK` 自动切换、JWT 登录弹窗、后端 403 实测按钮） · [frontend/modules/m1_platform/](../../../../frontend/src/views/platform) |
| **自动化测试** | [M1PlatformIntegrationTest.java](../../../../backend/src/test/java/com/homecare/spi/platform/M1PlatformIntegrationTest.java) · [M1OfflineWiringTest.java](../../../../backend/src/test/java/com/homecare/spi/platform/M1OfflineWiringTest.java) · [JwtTokenServiceTest.java](../../../../backend/src/test/java/com/homecare/auth/JwtTokenServiceTest.java) · [verify_pg16_constraints.sql](../../../../harness/tests/database/platform/03_verify_constraints.sql) |
| **课程报告源文档（1–8 章）** | [04-product-requirements-prd.md](04-product-requirements-prd.md)（1–4 章） · [03-data-modeling.md](03-data-modeling.md)（第 5 章） · [05-process-modeling.md](05-process-modeling.md)（第 6 章） · [06-feasibility-and-architecture.md](06-feasibility-and-architecture.md)（第 7–8 章） · [02-app-style-guide.md](02-app-style-guide.md) |

---

## 2. 一键本地启动与运行验证指南

```bash
# 1. 启动 PostgreSQL 16（容器 home-care-pg16，127.0.0.1:5432）
docker compose up -d --wait

# 2. 导入 M1 建表与测试种子（演示账号统一密码：HomeCare@2026）
PGPASSWORD=home_care psql -X -h 127.0.0.1 -p 5432 -U home_care -d home_care -v ON_ERROR_STOP=1 -f database/m1_platform/01_schema.sql
PGPASSWORD=home_care psql -X -h 127.0.0.1 -p 5432 -U home_care -d home_care -v ON_ERROR_STOP=1 -f database/m1_platform/02_seed.sql

# 3. 运行 PG16 约束校验与后端集成测试（JDK 21）
PGPASSWORD=home_care psql -X -h 127.0.0.1 -p 5432 -U home_care -d home_care -v ON_ERROR_STOP=1 -f tests/m1_platform/verify_pg16_constraints.sql
JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home mvn -o -f backend/core/pom.xml test

# 4. 启动 Spring Boot 3 后端（127.0.0.1:8080）
JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home mvn -o -f backend/core/pom.xml spring-boot:run

# 5. 启动 React 19 前端壳（127.0.0.1:5173，自动代理 /api -> 8080）
cd frontend/shell && pnpm install && pnpm dev
```

---

## 3. 成员二 / 三 / 四零冲突接入指南

待 `feat/m1-platform` 合入 `develop` 后，队友执行 `git rebase develop`：

1. **后端零冲突接入（不改 `backend/core/`）**：
   - 在 `backend/modules/m{2,3,4}_*/src/main/java/com/homecare/m{2,3,4}/` 下编写 Controller / Service / MyBatis-Plus Mapper；
   - 注册一个 `@Component` 实现 `com.homecare.core.spi.HomeCareModuleDescriptor`，`/api/common/modules` 自动展示；
   - 直接注入 `com.homecare.core.contract.M1PlatformFacade` 获取只读用户、服务目录与劳务技能，使用 `@RequireAuth` / `@RequireRole` / `@RequirePermission` / `@RequireActiveUser` 与 `AuthContext.requireCurrentUser()`。
2. **前端零冲突接入（不改 `frontend/shell/`）**：
   - 在 `frontend/modules/m{2,3,4}_*/plugin.tsx` 默认导出 `ModulePlugin`，自动替换壳内 `MOCK_ADAPTER` 占位；直接复用 `@shell/api/client` 发起携带 JWT 的 `/api/m{2,3,4}/*` 请求。
3. **提交前必检**：运行 `bash scripts/check-ownership.sh` 确保退出码 `0`。

---

## 4. 本轮已验证的真实证据

1. **PostgreSQL 16.16 约束实测**：`01_schema.sql` + `02_seed.sql` 干净导入，[verify_pg16_constraints.sql](../../../../harness/tests/database/platform/03_verify_constraints.sql) 全部 **13 项** 负向约束（复合角色外键、非法枚举、负时长、负单价、重复手机号/技能、无效技能外键、凭证级联删除）均被数据库层准确拦截并回滚。
2. **后端集成测试（实库 PG16）**：`mvn -o -f backend/core/pom.xml test` 共 **10 项测试全部通过**（`M1OfflineWiringTest`: 1、`M1PlatformIntegrationTest`: 7、`JwtTokenServiceTest`: 2；首次实测暴露并修复了 MyBatis 默认 `session` 级一级缓存在同事务混用 `jdbc.update` 时的旧状态读取问题，已调整 `local-cache-scope: statement` 并复测全绿）。
3. **前端构建**：`cd frontend/shell && pnpm build`（`tsc --noEmit && vite build`）零错误通过。
4. **Chrome 浏览器端到端真联调（`http://127.0.0.1:5173/` → `127.0.0.1:8080` → `PG16`）**：
   - 冷启动自动检测 `/api/common/health`（`application=UP, database=UP`）与 `/api/common/modules`（`m1_platform LIVE`），自动完成演示 JWT 登录并进入 `Spring Boot 3 + PG16 实时联调中`（首次实测发现并修复了前端 `HealthData` 字段名对齐问题，冷启动复测通过，控制台 0 报错）；
   - 错密登录返回真实 `HTTP 401 / code=11001`；
   - 管理员登录持久化下架 `SVC-05` 后切换至老人端大厅立即可见数量降为 4 项（服务端强制过滤），恢复上架后同步恢复 5 项；
   - 老人身份访问受限路由触发 `403` 守卫，点击「实测后端接口 403 拦截」收到真实 `HTTP 403 / code=10003` 与 `TraceId`。

---

## 5. Codex 持久化会话记录与后续待办

- **`impl` 会话 ID**：`01a25f0a-5105-7dc2-b78a-c390b08d4682`（`gpt-6.2-sol`，工作区 `home-care`）
- **最近两次后端运行日志**：
  - 主实现：[20261210T124309Z-impl.jsonl](file:///Users/artechphy/.gemini/antigravity/plugin_data/agy-coder/logs/home-care-ce19833278/20261210T124309Z-impl.jsonl)（`input_tokens: 8,643,480`，`cached_input_tokens: 8,333,440`）
  - 缓存作用域修复：[20261210T130129Z-impl.jsonl](file:///Users/artechphy/.gemini/antigravity/plugin_data/agy-coder/logs/home-care-ce19833278/20261210T130129Z-impl.jsonl)（`input_tokens: 9,717,391`，`cached_input_tokens: 9,400,576`）
- **后续收口提醒**：
  1. 在下次 `contract/align-*` 分支中，将 [ADR-001-tech-stack.md](../../../../docs/decisions/ADR-001-tech-stack.md) 中 `Spring Boot 3.3.x` 文字微调为实际锁定的 `3.2.5`（与 `backend/core/pom.xml` 完全一致），并由 M2/M3 牵头补齐 `ADR-003` 与 `ADR-004`；
  2. 将 `feat/m1-platform` 合并至 `develop`（Align 2 Gate），通知 M2/M3/M4 执行 `git rebase develop` 启动并行开发；
  3. 第 9 章实现截图在 M4 联调定稿阶段与其他模块统一采集汇总。
