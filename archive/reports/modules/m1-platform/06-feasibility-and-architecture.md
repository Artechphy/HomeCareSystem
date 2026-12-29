# 第 7–8 章 可行性分析与系统架构模型（Feasibility & System Architecture）

> **归属模块**：M1 平台框架设计（成员一主笔，全员遵循）  
> **对应课程报告章节**：第 7 章（技术、经济、运行可行性分析）与第 8 章（应用架构、技术架构、安全架构、部署与零冲突模块化装配架构）  
> **上游冻结决策**：[ADR-001 技术栈与装配约定](../../../../docs/decisions/ADR-001-tech-stack.md) · [ADR-002 结算表归属](../../../../docs/decisions/ADR-002-settlement-ownership.md) · [公共接口规范](../../../../docs/contracts/shared/shared-contract.md) · [M1 平台契约](../../../../docs/contracts/platform/platform-contract.md)

---

## 第 7 章 可行性分析

### 7.1 技术可行性分析

本项目在技术上采用成熟、低运维成本的**模块化单体（Modular Monolith）**路线，而非面向超大规模分布式的微服务集群，各项核心技术均已在当前仓库完成原型或工具链核验：

| 技术维度 | 选定方案 | 关键技术难点与验证结论 |
|---|---|---|
| **后端应用框架** | Java 21 + Spring Boot 3.2.5 + MyBatis-Plus 3.5.6 | 强类型与注解切面原生支持双层 RBAC 鉴权；MyBatis-Plus 兼顾单表 CRUD 与 M2/M3/M4 复杂约束 SQL；通过 `build-helper-maven-plugin` 与包前缀扫描实现四模块零冲突编译与装配。 |
| **数据库与并发约束** | PostgreSQL 16 (`postgres:16-alpine`) | 完整支持复合角色外键、`CHECK` 约束、部分唯一索引、事务隔离与行级锁，可支撑 M2 时间窗口防重叠/防并发超派与 M3 幂等建单约束；通过 Docker Compose 一键拉起，无环境差异。 |
| **前端三端壳与适老化** | React 19 + TypeScript + Vite 6 + pnpm | 通过 `import.meta.glob` 实现 `frontend/modules/*/plugin.tsx` 插件自动发现，M2/M3/M4 零改动壳工程即可挂载；政务蓝高对比度、无障碍字号/对比度切换、原生 `<dialog>` 非自动消失弹窗与三步预约向导均已通过浏览器实测。 |
| **团队协作工程化** | Git 四分支 + 目录所有权脚本 `check-ownership.sh` | 从物理路径、表前缀、路由前缀与错误码段四层消除合并冲突，已在多轮提交与 `rebase` 中验证零越界。 |

**结论**：所选技术栈均为团队掌握且开源免费的工业级组件，无未知核心技术卡点，技术可行性高。

### 7.2 经济可行性分析

本项目为高校课程工程实践，面向低成本、可复现的软件交付目标：

1. **直接开发与工具成本**：Java 21、Spring Boot 3、MyBatis-Plus、PostgreSQL 16、React/Vite/pnpm、Docker 及 Mermaid 建模工具均为开源或免费社区工具，**软件采购与授权费用为 0 元**。
2. **硬件与运行环境成本**：单台常规个人笔记本电脑即可同时运行 PostgreSQL 16 容器（内存占用 < 100 MB）、Spring Boot 单体进程（内存约 250–400 MB）与 Vite 前端开发服务，无需购买云服务器或独立数据库集群。
3. **协作与维护成本收益**：模块化单体 + 契约先行 + 本地 Mock 消除了团队串行等待和反复合并冲突的时间损耗；统一工单与共享时间资源机制避免了预约与合同两套系统的重复建设，在有限 31 天工期内把工程精力集中在核心业务建模与验证上。

**结论**：经济投入极低而教学与工程产出比高，经济可行性充分。

### 7.3 运行可行性分析

1. **老人端易用性与可接受度**：针对老年用户容易因字小、误触、报错 Toast 闪退而弃用的痛点，系统遵循政务办事 App 适老化与 `T/NIFA 27-2023` 建议，提供大字关怀版与超高对比度模式、≥48px 触控热区、首页直达服务码蓝卡、≤3 步预约向导与需手动确认的模态提示弹窗；同时坚守“私人时间默认自由、服务时间窗口例外”原则，降低心理排斥。
2. **劳务人员与平台管理运行适配**：劳务人员通过同一工作台承接临时单与合同单，签到签退流程统一，无需学习两套操作；平台管理员通过宽屏中台统一监管服务目录、三方账号状态与履约异常队列。
3. **边界合规性**：明确排除医疗诊疗、实时定位追踪、人脸识别、真实支付清算与现实劳动关系认定，规避课程场景下无法承担的法律、隐私与监管风险。

**结论**：交互模式、业务边界与三方操作习惯契合度高，具备良好的运行可行性。

---

## 第 8 章 系统架构模型

### 8.1 应用架构（Application Architecture）

系统以单一 Web 应用壳承载三套逻辑门户与四大纵向业务领域：老人端与劳务端默认呈现移动 App 形态（顶部状态栏 + 柔和色块大卡 + 固定底部 Tab），平台管理后台呈现宽屏政务中台形态；四大业务模块通过统一契约交互，共享时间资源与统一工单两条核心中枢。

```mermaid
flowchart TB
    subgraph PORTALS["应用表现层：单一壳工程承载三套逻辑入口 (frontend/shell)"]
        P_ELDER["老人端 · 线上服务大厅<br/>(移动适老化 App 形态)"]
        P_WORKER["劳务端 · 统一工作台<br/>(移动 App 形态)"]
        P_ADMIN["平台管理后台<br/>(宽屏政务中台形态)"]
    end

    subgraph MODULES["业务模块层：四大纵向业务领域 (Modular Monolith)"]
        M1["M1 平台框架 (/api/common, /api/m1)<br/>认证鉴权 · 服务目录 · 用户与技能 · 运营监管"]
        M2["M2 派单与时间窗口 (/api/m2)<br/>预约管理 · 硬软约束匹配 · 共享时间锁 · 按次结算"]
        M3["M3 双方履约 (/api/m3)<br/>统一工单引擎 · 7态状态机 · 服务码打卡 · 异常审结"]
        M4["M4 长期合同 (/api/m4)<br/>合同生命周期 · 周期排期版本 · 幂等生单 · 周期薪资"]
    end

    subgraph SHARED["公共支撑与持久化层"]
        CORE["公共底座 (backend/core)<br/>JWT/RBAC 拦截 · 统一信封/异常 · 模块 SPI · M1只读门面"]
        PG["PostgreSQL 16 (home_care)<br/>sys_* / m1_* ｜ m2_* ｜ m3_* ｜ m4_* 物理前缀隔离"]
    end

    P_ELDER --> M1
    P_ELDER --> M2
    P_ELDER --> M3
    P_ELDER --> M4
    P_WORKER --> M1
    P_WORKER --> M3
    P_WORKER --> M4
    P_ADMIN --> M1
    P_ADMIN --> M3

    M2 -->|"调用只读契约"| M1
    M3 -->|"调用只读契约"| M1
    M4 -->|"调用只读契约"| M1
    M2 -->|"统一建单 (RESERVATION)"| M3
    M4 -->|"共享时间锁校验/占用"| M2
    M4 -->|"统一建单 (CONTRACT)"| M3

    M1 --> CORE
    M2 --> CORE
    M3 --> CORE
    M4 --> CORE
    CORE --> PG
```

**图 8-1（`m1_fig_app_arch`）居家养老服务管理系统应用架构图**

### 8.2 技术架构与零冲突模块装配（Technical Architecture）

技术架构采用前后端分离、后端模块化单体架构，并通过“前端 Vite `import.meta.glob` 自动发现 + 后端 Maven `build-helper` 多目录纳管与 Spring 组件/Mapper 自动扫描”实现四分支物理零冲突。

```mermaid
flowchart LR
    subgraph FE["前端工程 (React 19 + TS + Vite 6 + pnpm)"]
        SHELL["frontend/shell/<br/>路由守卫 · 无障碍工具条 · 统一 HTTP 客户端"]
        REG["moduleRegistry.ts<br/>import.meta.glob 自动装配"]
        FE_MODS["frontend/modules/<br/>m1_platform / m2_dispatch / m3_fulfillment / m4_contract"]
        SHELL --> REG --> FE_MODS
    end

    subgraph BE["后端单体 (JDK 21 + Spring Boot 3.2.5 + MyBatis-Plus 3.5.6)"]
        ENTRY["backend/core/<br/>HomeCareApplication · pom.xml(build-helper)<br/>TraceIdFilter · AuthInterceptor · GlobalExceptionHandler"]
        SPI["HomeCareModuleDescriptor SPI<br/>+ M1PlatformFacade 只读门面"]
        BE_MODS["backend/modules/<br/>com.homecare.m1 / m2 / m3 / m4<br/>Controller -> Service -> MyBatis-Plus Mapper"]
        ENTRY --> SPI --> BE_MODS
    end

    subgraph DB["数据存储层 (Docker Compose)"]
        PG16[("PostgreSQL 16<br/>home_care<br/>CHECK / 复合FK / 唯一索引 / 行锁")]
    end

    FE -->|"REST JSON (/api/common/*, /api/m{1..4}/*)<br/>Authorization: Bearer JWT"| ENTRY
    BE_MODS -->|"JDBC / MyBatis-Plus"| PG16
```

**图 8-2（`m1_fig_tech_arch`）系统技术架构与模块化单体零冲突装配图**

**关键技术分层职责（表 8-1）**：

| 层次 | 所在目录 | 核心技术组件 | 约束原则 |
|---|---|---|---|
| 壳与公共前端层 | `frontend/shell/` | React 19、`api/client.ts`、`ModalDialog`、CSS Design Tokens | 仅 M1 维护；支持 `LIVE API` 与 `MOCK` 双模式切换 |
| 业务前端插件层 | `frontend/modules/m{1..4}_*/` | `plugin.tsx` 默认导出 `ModulePlugin` | 各成员独占目录，自动覆盖对应 Mock 占位页 |
| 后端公共底座层 | `backend/core/` | Spring Boot Web、MyBatis-Plus 分页插件、HMAC-SHA256 JWT、`AuthInterceptor`、`GlobalExceptionHandler` | 仅 M1 维护；对外暴露稳定注解与 `M1PlatformFacade` |
| 业务后端模块层 | `backend/modules/m{1..4}_*/` | `@RestController`、`@Service`、`@Mapper`、`HomeCareModuleDescriptor` | 仅写本模块表；跨模块通过 Facade 或契约只读接口交互 |
| 数据库脚本层 | `database/m{1..4}_*/` | PostgreSQL 16 `01_schema.sql`、`02_seed.sql` | 按 `m1 → m2 → m3 → m4` 顺序导入，严禁跨写他表 |

### 8.3 安全架构与双层 RBAC 鉴权设计（Security Architecture）

依据 `NFR-SEC-01`，系统严禁仅依赖前端隐藏菜单或按钮做权限控制，而是构建**前端路由守卫 + 后端拦截器/注解 + 资源归属与账号状态实时核验**三道防线：

```mermaid
sequenceDiagram
    participant C as 前端壳 (React Shell)
    participant F as TraceIdFilter
    participant I as AuthInterceptor
    participant L as UserAuthLookup (M1/PG16)
    participant B as 业务 Controller / Service

    C->>F: HTTP 请求 + Authorization: Bearer <JWT>
    F->>I: 生成/透传 X-Trace-Id
    I->>I: 校验 JWT HMAC-SHA256 签名与过期时间
    alt Token 缺失、伪造或过期
        I-->>C: HTTP 401 (code=10002, 未登录或令牌失效)
    else Token 合法
        I->>L: 按 userId 查询最新角色与 status
        I->>I: 校验 @RequireRole / @RequirePermission
        alt 角色或权限码不匹配
            I-->>C: HTTP 403 (code=10003, 无权执行该操作)
        else 账号已 PAUSED 且命中 @RequireActiveUser
            I-->>C: HTTP 403 (code=10005, 当前账号已暂停)
        else 鉴权通过
            I->>B: 写入 AuthContext (ThreadLocal)
            B->>B: 校验资源归属 (如 elderId==currentUserId)
            alt 越权访问他人数据
                B-->>C: HTTP 403 (code=10003)
            else 校验通过
                B-->>C: HTTP 200 ApiResponse(code=0, data, traceId)
            end
            I->>I: afterCompletion 清理 AuthContext 防止线程污染
        end
    end
```

**图 8-3（`m1_fig_security_arch`）请求鉴权、实时账号状态核验与资源归属拦截时序图**

**安全控制清单（表 8-2）**：

| 安全维度 | 实现机制 | 对应风险防线 |
|---|---|---|
| **口令存储** | `sys_user_credential` 独立存储 `BCryptPasswordEncoder` 加盐哈希 | 与 `m1_user` 业务查询表物理分离，防止 DTO 序列化意外泄露口令哈希 |
| **令牌防篡改** | HMAC-SHA256 签名 JWT（可配置密钥 `HOMECARE_JWT_SECRET` 与有效期） | 防止客户端篡改 `userId` 或 `role` 提权 |
| **实时状态生效** | 每次鉴权通过 `UserAuthLookup` 回查数据库最新 `status` | 管理员暂停违规账号（`PAUSED`）后立即生效，无需等待旧 JWT 过期 |
| **身份不可伪造** | 写入/私有查询的操作者均取自服务端 `AuthContext.requireCurrentUser()` | 防止前端篡改请求体中的 `userId` / `elderId` 冒充他人下单或改档 |
| **错误防信息泄露** | `GlobalExceptionHandler` 统一收敛未捕获异常为 `10500` 通用提示 | 不向前端暴露 SQL 语句、表名或 Java 堆栈 |
| **数据库层兜底** | 复合外键 `(user_id, user_role)`、`CHECK` 约束、唯一约束 | 即使绕过业务层直接写库也无法将管理员错挂为老人档案或写入负时长 |

### 8.4 部署与开发运行架构（Deployment Architecture）

课程交付采用单机容器化数据库 + 本地单体前后端运行形态，兼顾演示稳定性与零运维负担：

```mermaid
flowchart LR
    USER["演示浏览器<br/>(Chrome / 移动视口 + 宽屏中台)"]
    VITE["前端服务<br/>Vite Dev / 静态构建<br/>127.0.0.1:5173<br/>(/api 反向代理)"]
    BOOT["后端单体进程<br/>Spring Boot 3 (JDK 21)<br/>127.0.0.1:8080"]
    DOCKER["Docker 容器 home-care-pg16<br/>PostgreSQL 16 Alpine<br/>127.0.0.1:5432"]
    VOL[("持久化卷<br/>home_care_pg16_data")]

    USER -->|"HTTP :5173"| VITE
    VITE -->|"Proxy /api/* -> :8080"| BOOT
    BOOT -->|"JDBC :5432"| DOCKER
    DOCKER --- VOL
```

**图 8-4（`m1_fig_deploy_arch`）单机开发与课程答辩部署架构图**

- **启动顺序**：`docker compose up -d`（PG16 健康检查通过）→ 导入 `database/m{1..4}_*/01_schema.sql` 与 `02_seed.sql` → `cd backend/core && mvn spring-boot:run` → `cd frontend/shell && pnpm dev`。
- **前后端同源联调**：`frontend/shell/vite.config.ts` 配置 `/api` 代理转发至 `http://127.0.0.1:8080`，开发期免跨域 Cookie/CORS 困扰，同时后端 `WebConfig` 保留受控 CORS 配置支持直连调试。
