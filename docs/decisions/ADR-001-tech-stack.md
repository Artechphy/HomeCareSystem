> 历史决策记录。物理目录与 Maven 源根约定已由统一工程结构取代，现行结构见 [架构](../architecture.md)。

# ADR-001：系统技术栈、模块化单体装配与本地运行约定

- **状态**：已冻结（Accepted）
- **决策日期**：2026-12-10
- **牵头 / 确认**：成员一（M1 平台框架）牵头，适用于 M1–M4 全员
- **关联文档**：[总体架构基线](../../archive/design/baseline/overall-architecture.md) · [Git 分支手册](../git-branch-handbook.md) · [M1 平台契约](../contracts/platform/platform-contract.md)

---

## 1. 背景与决策驱动

本课程项目要求四人按业务领域纵向并行开发，同时在有限工期内交付真实可运行系统、完整数据库 SQL 与九章分析设计报告。技术选型需满足：
1. **结构性零冲突**：四条模块分支（`feat/m1~m4-*`）严禁编辑同一个全局配置文件或大路由文件；
2. **本地一键可跑**：所有成员在 macOS / Windows / Linux 下均可低成本启动数据库与前后端；
3. **工程成熟度与可追溯性**：契合模块化单体架构、强类型约束与 PostgreSQL 完整约束（`CHECK`、复合外键、排他/唯一索引）。

---

## 2. 冻结的技术栈选型

| 层次 | 冻结选型 | 版本约束 | 选型依据 |
|---|---|---|---|
| **前端框架** | React + TypeScript + Vite + pnpm | React 19 / TS 5 / Vite 6 | 已在 `frontend/shell/` 完成三端壳与政务适老化原型验证，`import.meta.glob` 原生支持插件零冲突自动发现 |
| **后端语言与框架** | Java + Spring Boot 3 | JDK 21 / Spring Boot 3.3.x | 强类型、模块化单体生态成熟、支持组件与注解自动扫描、便于课程架构建模与权限切面隔离 |
| **ORM / 持久层** | MyBatis-Plus（Spring Boot 3 Starter） | MyBatis-Plus 3.5.x | 兼顾单表 CRUD 效率与复杂 SQL（如 M2 时间窗口过滤/排序、M3 幂等建单、M4 周期统计）的完全掌控力 |
| **构建工具** | Apache Maven | Maven 3.9+ | 统一依赖管理；借助 `build-helper-maven-plugin` 在 `backend/core/pom.xml` 中自动纳管 4 个模块源码目录 |
| **关系数据库** | PostgreSQL 16 | PostgreSQL 16 (`postgres:16-alpine`) | 完整支持标准 `CHECK`、复合外键、部分唯一索引、事务隔离级别与行级锁，适配 M2 时间窗口并发防超派与 M3 幂等键约束 |
| **本地数据库编排** | Docker Compose | 根目录 `docker-compose.yml` | 一条 `docker compose up -d` 即可拉起统一 PG16 实例，避免本机环境差异 |

---

## 3. 零冲突模块化单体后端装配机制

为了严格遵守 `harness/scripts/check-ownership.sh` 的目录所有权矩阵（M2/M3/M4 只能写入各自 `backend/modules/m{2,3,4}_*/` 目录，**不得修改 `backend/core/`**），后端采用以下约定：

1. **统一聚合入口位于 `backend/core/pom.xml`（M1 维护）**：
   - `backend/core/pom.xml` 作为 Spring Boot 3 主工程，预配置 `build-helper-maven-plugin` 自动纳入 4 个模块的源码与资源目录：
     - `backend/modules/m1_platform/src/main/{java,resources}`
     - `backend/modules/m2_dispatch/src/main/{java,resources}`
     - `backend/modules/m3_fulfillment/src/main/{java,resources}`
     - `backend/modules/m4_contract/src/main/{java,resources}`
   - 测试目录同样预纳管 `harness/tests/m{1..4}_platform` / `backend/modules/m{1..4}_*/src/test/java`（不存在的目录由 Maven 自动跳过，不报错）。
2. **包名与组件自动扫描隔离**：
   - 公共底座：`com.homecare.core.*`
   - M1 平台框架：`com.homecare.m1.*`
   - M2 派单与窗口：`com.homecare.m2.*`
   - M3 双方履约：`com.homecare.m3.*`
   - M4 长期合同：`com.homecare.m4.*`
   - 主启动类配置 `@SpringBootApplication(scanBasePackages = "com.homecare")` 与 `@MapperScan("com.homecare.**.mapper")`，各模块新增 `@RestController`、`@Service`、`@Mapper` 自动生效，无需编辑全局路由文件。
3. **模块自注册 SPI**：
   - `backend/core` 定义 `HomeCareModuleDescriptor` 接口；各模块注册一个 Spring `@Component` 实现该接口声明模块 ID、路由前缀与状态，`/api/common/modules` 自动汇总展示已挂载的真实模块。
4. **数据库方言与命名约定（PG16）**：
   - 所有物理表位于默认 `public` schema，严格按 `m1_` / `m2_` / `m3_` / `m4_`（及公共 `sys_`）表前缀隔离；
   - 字符集统一 `UTF-8`，业务时区统一 `Asia/Shanghai`，时间戳字段推荐使用 `TIMESTAMPTZ`（或 `TIMESTAMP WITH TIME ZONE`），金额统一 `NUMERIC(10,2)`；
   - 跨模块引用采用同类型稳定字符串 ID（逻辑外键），同模块内使用物理外键与 `CHECK` 约束；
   - 全量导入顺序固定为：`backend/src/main/resources/db/platform/` → `backend/src/main/resources/db/dispatch/` → `backend/src/main/resources/db/fulfillment/` → `backend/src/main/resources/db/agreement/`。

---

## 4. 本地运行方式

```bash
# 1. 启动 PostgreSQL 16 数据库（端口 5432，库名 home_care）
docker compose up -d

# 2. 导入 M1（及后续 M2~M4）建表与测试种子 SQL
psql "postgresql://home_care:home_care@127.0.0.1:5432/home_care" -f backend/src/main/resources/db/platform/01_schema.sql
psql "postgresql://home_care:home_care@127.0.0.1:5432/home_care" -f backend/src/main/resources/db/platform/02_seed.sql

# 3. 启动 Spring Boot 3 后端（默认端口 8080）
cd backend/core
mvn spring-boot:run

# 4. 启动 React 19 前端壳（默认端口 5173，/api 代理至 127.0.0.1:8080）
cd frontend/shell
pnpm install && pnpm dev
```

---

## 5. 后果与约束

- **收益**：M2/M3/M4 只需在各自目录新增 Java 类与 SQL 文件，合入 `develop` 时 `pom.xml`、启动类、路由表零冲突；PG16 为并发锁与约束校验提供强保证。
- **代价与注意**：若某模块确需新增第三方 Maven 依赖，须经小组确认后由 `feat/m1-platform` 或 `contract/align-*` 统一加入 `backend/core/pom.xml`，避免各分支各自引入冲突依赖。
