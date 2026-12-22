# M1 平台框架对外契约（v1.0 · 已冻结技术栈版）

> **维护分支**：`feat/m1-platform`（成员一）  
> **状态**：**v1.0 正式契约**（已对齐 [ADR-001](../../docs/adr/ADR-001-tech-stack.md)、[ADR-002](../../docs/adr/ADR-002-settlement-ownership.md)、[shared-contract.md](../shared/shared-contract.md) 与 [data-model-alignment.md](data-model-alignment.md)）  
> **消费者**：M2（派单与时间窗口）、M3（双方履约）、M4（长期合同）

---

## 1. 前端模块插件零冲突接入契约（React 19 + Vite）

平台壳工程位于 `frontend/shell/`，通过 Vite `import.meta.glob('../../../modules/*/plugin.{ts,tsx}', { eager: true })` 自动发现已注册模块。  
成员二、三、四只需在各自独占目录新增 `frontend/modules/m{2,3,4}_*/plugin.tsx` 并默认导出 `ModulePlugin`，即可自动替换壳内置的 `MOCK_ADAPTER` 视图，**严禁修改 `frontend/shell/` 任何文件**。

```ts
export type RoleCode = 'ELDER' | 'WORKER' | 'ADMIN';
export type ModuleId = 'm1_platform' | 'm2_dispatch' | 'm3_fulfillment' | 'm4_contract';

export interface ModuleRouteSpec {
  id: string;
  label: string;
  shortLabel?: string;
  description: string;
  allowedRoles: RoleCode[];
  portal: RoleCode | 'SHARED';
  order: number;
  badgeCount?: (ctx: ShellRuntimeContext) => number;
  render: (ctx: ShellRuntimeContext) => React.ReactNode;
}

export interface ModulePlugin {
  id: ModuleId;
  name: string;
  owner: string;
  branch: string;
  mode: 'LIVE' | 'MOCK_ADAPTER';
  summary: string;
  routes: ModuleRouteSpec[];
}
```

前端统一请求约定：通过壳工程提供的统一 HTTP 客户端（自动携带 `Authorization: Bearer <token>` 与 `X-Trace-Id`，开发期 Vite 将 `/api/*` 反向代理至 `http://127.0.0.1:8080`）访问各自 `/api/m{2,3,4}/*` 接口。

---

## 2. 后端模块化单体零冲突接入契约（Java 21 + Spring Boot 3 + MyBatis-Plus + PG16）

依据 [ADR-001](../../docs/adr/ADR-001-tech-stack.md)，`backend/core/pom.xml` 已通过 `build-helper-maven-plugin` 预纳管四模块源码与资源目录，启动类扫描 `com.homecare` 全包与 `com.homecare.**.mapper`。成员二、三、四**严禁修改 `backend/core/`**，按以下约定放入各自独占目录即自动生效：

| 模块 | 独占源码目录 | Java 根包名 | API 路由前缀 | 数据库表前缀 | 错误码段 |
|---|---|---|---|---|---|
| **M1 平台框架** | `backend/modules/m1_platform/src/main/java` | `com.homecare.m1` | `/api/common/*`, `/api/m1/*` | `sys_*`, `m1_*` | `11000–11999` |
| **M2 派单窗口** | `backend/modules/m2_dispatch/src/main/java` | `com.homecare.m2` | `/api/m2/*` | `m2_*` | `12000–12999` |
| **M3 双方履约** | `backend/modules/m3_fulfillment/src/main/java` | `com.homecare.m3` | `/api/m3/*` | `m3_*` | `13000–13999` |
| **M4 长期合同** | `backend/modules/m4_contract/src/main/java` | `com.homecare.m4` | `/api/m4/*` | `m4_*` | `14000–14999` |

### 2.1 模块自注册 SPI（`HomeCareModuleDescriptor`）

每个业务模块须注册一个 `@Component` 实现 `com.homecare.core.spi.HomeCareModuleDescriptor`，以便 `GET /api/common/modules` 自动展示真实挂载状态：

```java
package com.homecare.core.spi;

public interface HomeCareModuleDescriptor {
    String id();        // "m1_platform" | "m2_dispatch" | "m3_fulfillment" | "m4_contract"
    String name();      // 中文模块名
    String owner();     // "成员一" .. "成员四"
    String branch();    // "feat/m1-platform" 等
    String apiPrefix(); // "/api/m1" .. "/api/m4"
    String mode();      // "LIVE"
    String summary();   // 一句话职责摘要
}
```

### 2.2 鉴权注解与上下文（`com.homecare.core.auth`）

下游 Controller 可直接声明以下注解，由 `backend/core` 的 `AuthInterceptor` 在进入业务代码前强制校验：

- `@RequireAuth`：要求合法 `Authorization: Bearer <JWT>`，缺失/失效返回 HTTP `401`（`code=10002`）；
- `@RequireRole({RoleCode.ELDER})`：校验角色，不符返回 HTTP `403`（`code=10003`）；
- `@RequirePermission(PermissionCode.M2_RESERVATION_CREATE)`：校验细粒度权限码，不符返回 HTTP `403`（`code=10003`）；
- `@RequireActiveUser`：校验数据库最新 `m1_user.status == 'ACTIVE'`，被暂停账号返回 HTTP `403`（`code=10005`）；
- 获取当前操作者：`UserPrincipal current = AuthContext.requireCurrentUser();`（严禁从请求体读取 `operatorId`/`elderId` 替代登录身份）。

### 2.3 进程内只读服务门面（`M1PlatformFacade`）

M2/M3/M4 严禁跨模块直接查询或修改 `m1_*` 物理表，统一注入 `com.homecare.core.contract.M1PlatformFacade`：

```java
package com.homecare.core.contract;

public interface M1PlatformFacade {
    Optional<UserSummaryDto> findUserById(String userId);
    UserSummaryDto requireUserWithRole(String userId, RoleCode expectedRole);
    Optional<ServiceItemDto> findServiceById(String serviceId);
    List<ServiceItemDto> listActiveServices(String category);
    List<String> listWorkerSkillIds(String workerId);
    List<UserSummaryDto> listActiveWorkersByServiceId(String serviceId);
}
```

---

## 3. 三角色权限矩阵（RBAC）

| 能力域 / 权限码 | `ELDER`（老人） | `WORKER`（劳务人员） | `ADMIN`（平台管理） |
|---|---|---|---|
| 浏览服务大厅目录 (`m1:service:read`) | 允许（仅上架项） | 允许 | 允许（含下架项） |
| 维护服务项目目录 (`m1:service:write`) | 拒绝 (`403`) | 拒绝 (`403`) | 允许 |
| 查询用户列表 (`m1:user:read`) | 拒绝（仅本人档案） | 拒绝（仅本人档案） | 允许（全局只读） |
| 提交临时预约与时间窗口 (`m2:reservation:create`) | 允许（仅本人且 `ACTIVE`） | 拒绝 (`403`) | 只读监管 |
| 维护可用时段与接单 (`m2:availability:write`) | 拒绝 (`403`) | 允许（仅本人） | 只读监管 |
| 工单到达签到与完成签退 (`m3:workorder:checkin`) | 拒绝 (`403`) | 允许（仅指派本人） | 拒绝 (`403`) |
| 工单到达确认、完成确认与评价 (`m3:workorder:confirm`) | 允许（仅本人） | 拒绝 (`403`) | 拒绝 (`403`) |
| 履约异常审核与状态修正 (`m3:exception:resolve`) | 拒绝 (`403`) | 拒绝 (`403`) | 允许 |
| 发起/确认长期合同 (`m4:contract:confirm`) | 允许（仅本人） | 允许（仅本人） | 只读监管 |
| 查看结算记录 (`shared:settlement:read`) | 本人消费视图 | 本人收入视图 | 全局只读对账 |

---

## 4. M1 HTTP 接口清单（`/api/common/*` 与 `/api/m1/*`）

所有接口均返回 [shared-contract.md](../shared/shared-contract.md) 定义的统一 `ApiResponse<T>` 信封。

| 方法与路径 | 鉴权要求 | 说明 |
|---|---|---|
| `GET /api/common/health` | 公开 | 返回应用与 PostgreSQL 16 连通健康状态 |
| `GET /api/common/modules` | 公开 | 返回已自动注册的模块清单（`HomeCareModuleDescriptor`） |
| `GET /api/common/auth/demo-accounts` | 公开 | 返回演示账号脱敏摘要（不含密码），供前端快速体验登录 |
| `POST /api/common/auth/login` | 公开 | 按 `account`（`userId` 或 `phone`）+ `password` 校验 BCrypt，签发 JWT 与权限列表 |
| `GET /api/common/auth/me` | `@RequireAuth` | 返回当前登录用户的最新档案（含老人/劳务扩展与技能）与权限列表 |
| `POST /api/common/auth/logout` | `@RequireAuth` | 退出当前会话 |
| `GET /api/m1/services` | `m1:service:read` | 服务目录查询；`ELDER` 强制仅见 `isActive=true`，`ADMIN` 可筛选上下架/分类/关键字 |
| `GET /api/m1/services/{serviceId}` | `m1:service:read` | 按 ID 查询单个服务（已下架项仍保留只读可查，保障历史工单与合同追溯） |
| `POST /api/m1/services` | `m1:service:write` + `ACTIVE` | 管理员新增服务项目（分类/正时长/非负单价校验） |
| `PUT /api/m1/services/{serviceId}` | `m1:service:write` + `ACTIVE` | 管理员编辑服务项目 |
| `PATCH /api/m1/services/{serviceId}/status` | `m1:service:write` + `ACTIVE` | 管理员上架/下架服务项目 |
| `GET /api/m1/users` | `m1:user:read` (`ADMIN`) | 管理员按 `role`/`status` 查询三类用户清单 |
| `GET /api/m1/users/{userId}` | `@RequireAuth` | `ADMIN` 查任意用户；`ELDER`/`WORKER` 仅可查本人，查他人返回 `403` |
| `PUT /api/m1/users/me/profile` | `@RequireAuth` + `ACTIVE` | 老人更新 `age`/`address`/`emergencyNote`；劳务更新 `availableSummary` |
| `PATCH /api/m1/users/{userId}/status` | `ADMIN` + `ACTIVE` | 切换目标账号 `ACTIVE`/`PAUSED`（禁止暂停本人） |
| `GET /api/m1/workers/{workerId}/skills` | `@RequireAuth` | 本人或 `ADMIN` 查询劳务人员技能集合 |
| `PUT /api/m1/workers/{workerId}/skills` | `WORKER`(本人)/`ADMIN` + `ACTIVE` | 事务原子替换劳务技能集合，校验所有 `serviceId` 均合法存在 |
| `GET /api/m1/services/{serviceId}/workers` | `@RequireAuth` | 查询具备该服务技能且 `status=ACTIVE` 的劳务列表（供 M2 派单消费） |
| `GET /api/m1/admin/overview` | `ADMIN` | 平台管理概览：分角色用户数、上架服务数、技能覆盖数与模块挂载状态 |

### M1 请求与返回字段

- 登录优先使用 `{account, password}`，也可用 `{userId, password}` 或 `{phone, password}`。每个请求填写一个账号字段。成功返回 `{token, expiresAt, user, permissions}`，`me` 返回 `{user, permissions}`。`logout` 返回 `{loggedOut: true}`，客户端随后清除无状态令牌。令牌默认有效 8 小时，可用 `HOMECARE_JWT_TTL` 配置。联调实例可配置至少 32 字节的 `HOMECARE_JWT_SECRET` 保持重启前后签名一致，否则启动时生成进程内密钥。
- 目录及用户列表使用 `page`、`pageSize`（默认 `1`、`20`，每页最多 `100`），返回共享 `PageResult`。新增与编辑服务提交 `category`、`name`、`defaultDurationMin`、`hourlyRate`、`description`。新增返回 HTTP `201`，由数据库序列分配 `SVC-` 编号且默认上架。服务上下架提交 `{isActive}`，账号状态提交 `{status}`。
- 档案 `PUT` 完整替换本角色的可编辑字段，省略的字段保存为空。技能 `PUT` 提交 `{serviceIds}`，重复项合并，空数组清空。技能读取与更新返回 `{workerId, serviceIds, serviceItems}`。劳务候选查询返回 `{userId, role, name, status}` 摘要，派单消费方还须校验目录上架状态和 M2 时间条件。
- 概览返回 `users`（按角色的 `total`、`active`、`paused`）、`services`（`total`、`active`、`inactive`）、`skills`（`totalMappings`、`workersWithSkills`、`perService`）和 `modules`。

### M1 专属错误码（`11000–11999`）

| 错误码 | HTTP 状态 | 含义 |
|---|---|---|
| `11001` | `401` | 账号或密码错误 |
| `11002` | `404` | 用户不存在 |
| `11003` | `409` | 手机号或用户标识已存在 |
| `11004` | `404` | 服务项目不存在 |
| `11005` | `400` | 服务项目已下架，不可用于新预约或新合同 |
| `11006` | `400` | 用户角色与目标操作或档案类型不匹配 |
| `11007` | `400` | 存在无效的服务项目 ID，无法保存劳务技能 |
| `11008` | `400` | 管理员不可暂停当前登录的本人账号 |

---

## 5. 八类核心对象跨模块归属总览

> M1 仅对 `m1_user`、`m1_elder_profile`、`m1_worker_profile`、`m1_service_item`、`m1_worker_skill` 及 `sys_user_credential` 拥有写权限；其余 6 类对象由对应负责人维护（详细约束见 [03-data-modeling.md](../../report/chapters/m1-platform/03-data-modeling.md) 与 [data-model-alignment.md](data-model-alignment.md)）。

| 序号 | 实体名 | 维护者 | 稳定主键 | 跨模块引用规则 |
|---|---|---|---|---|
| 1 | `User`（含老人/劳务档案与技能） | **M1** | `userId` (`m1_user.user_id`) | 下游通过 `M1PlatformFacade` 或 `/api/m1/*` 只读核验 |
| 2 | `ServiceItem` | **M1** | `serviceId` (`m1_service_item.service_id`) | 新分配须校验 `isActive=true`，历史单保留原 ID 可读 |
| 3 | `TimeWindowSlot` | M2 | `slotId` | M4 经 M2 资源锁契约共享校验与原子占用 |
| 4 | `Reservation` | M2 | `reservationId` | 逻辑外键引用 `elderId`/`serviceId`/`assignedWorkerId` |
| 5 | `ServiceContract`（含周期计划） | M4 | `contractId` | 逻辑外键引用 `elderId`/`workerId`/`serviceId` |
| 6 | `WorkOrder` | M3 | `orderId` | 来源互斥（`RESERVATION`/`CONTRACT`）+ `idempotencyKey` 唯一防重 |
| 7 | `FulfillmentRecord` | M3 | `recordId` | 同模块物理外键 1:1 关联 `orderId` |
| 8 | `SettlementRecord` | M2/M4（[ADR-002](../../docs/adr/ADR-002-settlement-ownership.md)） | `(settlementType, settlementId)` | 物理拆表 `m2_once_settlement` / `m4_period_settlement`，统一输出 `SettlementRecordDTO` |
