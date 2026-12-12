# M1 平台框架 · 后端与接口

[团队导航](../README.md) · [开发入口](00-START-HERE.md) · [页面与交互](05-frontend-design.md)

## 对照 26b07bf

前 19 个 HTTP 操作已有实现，最后两个为新增提案。保留 AuthInterceptor、AuthContext、平台 Facade 和 SPI。权限码沿用 PermissionCode，身份和用户状态由 UserAuthLookup 重新加载。读自己的资料与角色授权分开检查，所有资源 ID 都要再查归属。新增复核写入由 M2/M4 使用 @RequireRole(ADMIN) 与 @RequireActiveUser，不把 shared:settlement:read 当写权限。

### 上门资料

VisitContactService 实现 VisitContactFacade。用 orderId 从 WorkOrderFacade.byOrderId 取得当前订单，仅当登录账号为该 ACTIVE 劳务、当天、状态 PENDING_VISIT 或 IN_SERVICE 时由 UserDirectory 提供 phone/address。响应 Cache-Control: no-store。不得把整份老人档案交给劳务。地址为空提示老人补录，接口返回 11009。读服务独立于 M1PlatformFacade，避免注入环。

### 账单

SettlementReadService 注入 List<SettlementQueryProvider>，按 type 检查两轨各一次，缺轨或重复返回 503。由服务端构造当前主体，提供方先按 elderId 或 workerId 限定，管理员允许全局。聚合端二次验归属，按 (settlementType,settlementId) 确定身份，重复冲突报警。按状态过滤后计算 total，再按 createdAt 降序、类型和 ID 升序稳定分页。PENDING 不计实收。课程数据量用内存归并，禁止直接 UNION 他人表。

### 壳联调缺口

ElderHallView 目前依赖 db 和 actions.createReservation，WorkerDeskView 仍调用 workerCheckIn/Out，AdminConsoleView 的异常数来自演示工单。分别改用 M2 页面、M3 页面与 cases 查询。展示由插件自身请求，避免把敏感资料放进全局 MockDatabase。SettlementRecord 增补 ADJUSTED。LIVE 模式禁止 Mock 写入，离线演示显式标识。

## HTTP 清单

老、劳、管分别代表 ELDER、WORKER、ADMIN。全部表示三角色已登录，仍须校验资源归属。除认证入口外写操作校验 ACTIVE。分页结果含 items、total、page、pageSize。路径和请求体见 [OpenAPI](../../../../contracts/shared/development-kit/openapi/home-care.json)，[客户端类型](../../../../contracts/shared/development-kit/typescript/client.ts) 中 Record 写作 FulfillmentRecord。

| 方法与路径 | 角色 | 用途 | 请求体 | data |
| --- | --- | --- | --- | --- |
| `GET /api/common/health` | 公开 | 检查应用和数据库 | — | Health |
| `GET /api/common/modules` | 公开 | 获取已挂载模块 | — | Module[] |
| `GET /api/common/auth/demo-accounts` | 公开 | 演示账号摘要 | — | Demo[] |
| `POST /api/common/auth/login` | 公开 | 登录 | Login | LoginResult |
| `GET /api/common/auth/me` | 全部 | 本人及权限 | — | Session |
| `POST /api/common/auth/logout` | 全部 | 退出 | — | Logout |
| `GET /api/m1/services` | 全部 | 查询服务 | — | ServicePage |
| `GET /api/m1/services/{serviceId}` | 全部 | 服务详情 | — | Service |
| `POST /api/m1/services` | 管 | 新增服务 | ServiceInput | Service |
| `PUT /api/m1/services/{serviceId}` | 管 | 编辑服务 | ServiceInput | Service |
| `PATCH /api/m1/services/{serviceId}/status` | 管 | 上下架 | ServiceStatus | Service |
| `GET /api/m1/services/{serviceId}/workers` | 全部 | 按技能查询 | — | User[] |
| `GET /api/m1/users` | 管 | 账号筛选 | — | UserPage |
| `GET /api/m1/users/{userId}` | 本人/管 | 档案 | — | Profile |
| `PUT /api/m1/users/me/profile` | 老/劳 | 替换本人档案 | ProfileInput | Profile |
| `PATCH /api/m1/users/{userId}/status` | 管 | 启停账号 | StatusInput | User |
| `GET /api/m1/workers/{workerId}/skills` | 劳本人/管 | 查询技能 | — | Skills |
| `PUT /api/m1/workers/{workerId}/skills` | 劳本人/管 | 替换技能 | SkillInput | Skills |
| `GET /api/m1/admin/overview` | 管 | 统计概览 | — | Overview |
| `GET /api/m1/orders/{orderId}/contact` | 劳 | 当天指派的上门资料 | — | Contact |
| `GET /api/m1/settlements` | 全部 | 双轨对账 | — | BillPage |

## 错误与恢复

| 业务码 / HTTP | 触发条件 | 客户端动作 |
| --- | --- | --- |
| 11001 / 401 | 凭据不匹配 | 重试登录 |
| 11002、11004 / 404 | 用户或服务缺失 | 刷新目录 |
| 11003 / 409 | 重复账号 | 提示修正 |
| 11008 / 400 | 管理员自停 | 禁止操作 |
| 11005–11007 / 400 | 服务下架、角色错误、技能无效 | 重新选择 |
| 11009 / 409 提案 | 缺上门资料 | 提示补齐 |
| 10500 / 503 | 提供方不可用 | 显示不可用并重试 |

通用错误遵循[共享信封](../../../../contracts/shared/shared-contract.md)。401 清理登录态，403 清除敏感缓存，未知写入结果先查原资源和业务键。
