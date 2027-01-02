# M1 平台框架 · 业务设计

> 原始详细设计整合。规则状态见 [决策](../decisions/README.md)，实际完成情况见 [状态](../../harness/status.md)。具体接口以工程 Controller、Java 契约为准，详细设计中的规划接口见历史设计。

## 已确认的界面与交互设计

[安居照护三端 UI 设计 V1](../design/three-portals.md) · 老人端以浅蓝为主，劳务端用湖水蓝，管理端用深海蓝。统一登录后进入角色门户，正式界面与演示控制分离。跨轨账目按来源区分完整、待核与查询失败，缺失数据不得展示为总额。

## 目标与用例

老人需要直接找到上门服务，劳务需要看到当天任务，管理员需要核查资源与账目。平台统一身份、入口和目录，派单、履约、合同条款由各业务模块裁定。

## 详细用例

| 编号及参与方 | 触发和前置 | 正常操作与结果 | 备选或失败 |
| --- | --- | --- | --- |
| P1 全部 | 打开应用 | 检查健康与模块，登录后取 me 和 permissions，进入本角色首页 | 错密保留账号，切人清旧数据 |
| P2 老人 | 已登录 | 按分类浏览上架项目，查看时长与参考价，转 M2 或 M4 | 下架仅可读历史，拒绝新分配 |
| P3 劳务 | 有本人档案 | 勾选服务技能，保存后读取最终集合，去 M2 发布真实时间 | 任一无效项目整批不写 |
| P4 管理 | 已授权 | 检索用户，启停账号，维护目录，查看模块状态 | 禁止暂停自己，拒绝跨角色改档案 |
| P5 劳务 | 当天已指派 | 按工单核验归属后读必要地址与联系方式 | 改派、非当天或已签退时拒绝 |
| P6 全部 | 从首页进入账单 | 按本人或全局范围合并两轨，查看来源与状态 | 任一轨缺失时提示数据不全并拒绝生成完整账单 |

## 质量要求

切换身份后旧地址、旧账单不可回显。任一业务模块缺席时平台仍可启动，缺失功能明确显示不可用。

实现时以本人身份和资源归属为准。列表默认每页 20 条，最大 100。金额按元保留两位。错误可追踪，日志排除凭据、服务码及详细住址。功能与异常分别映射到[验收](../../harness/acceptance/README.md)。

## 业务流程与状态

## 三端分流

```mermaid
flowchart LR
  A[健康与模块探测] --> B[登录并加载本人权限]
  B --> C[老人大厅]
  B --> D[劳务工作台]
  B --> E[管理后台]
  C --> F[预约及合同]
  D --> G[技能和可用时段]
  E --> H[目录账号与例外审核]
  C & D & E --> I[授权后的工单与结算]
```

## 认证与账号

```mermaid
stateDiagram-v2
  [*] --> Anonymous
  Anonymous --> SignedIn: 登录成功
  SignedIn --> ReadOnly: 账号 PAUSED
  ReadOnly --> SignedIn: 账号 ACTIVE
  SignedIn --> Anonymous: 过期或退出
  ReadOnly --> Anonymous: 过期或退出
```

JWT 用于辨认身份。每次请求重新查角色和状态，敏感读与业务写要求 ACTIVE。暂停后不自动取消历史工单，平台从当日待办协调。切换账号重新拉取 me、菜单和受限列表。目录从上架切换下架仅阻止新分配，保留历史快照。

## 数据模型与约束

[完整 DDL](../../harness/tests/contracts/database/m1_platform/01_schema.sql) · [种子](../../harness/tests/contracts/database/m1_platform/02_seed.sql)

示例 U-WORKER-01 通过技能映射拥有 SVC-01、02、03。可用时间文字不作为排班证据。用户与角色组合唯一，档案固定角色常量，反向技能索引支持按服务找人。

```mermaid
erDiagram
  m1_user ||--o| m1_elder_profile : elderly
  m1_user ||--o| m1_worker_profile : worker
  m1_user ||--o| sys_user_credential : login
  m1_worker_profile ||--o{ m1_worker_skill : offers
  m1_service_item ||--o{ m1_worker_skill : requires
```

具体字段、物理约束与索引应以 [实际 SQL](../../backend/src/main/resources/db/platform/) 为准；原始字段字典保存在 [历史设计](../../archive/design/baseline/development-design/m1-platform/03-data-model.md)。

## 执行规则与依赖

## 对照 26b07bf

全部 21 个平台 HTTP 操作（含受限上门资料与两轨统一只读账单）均已实现。保留 AuthInterceptor、AuthContext、平台 Facade 和 SPI。权限码沿用 PermissionCode，身份和用户状态由 UserAuthLookup 重新加载。读自己的资料与角色授权分开检查，所有资源 ID 都要再查归属。复核写入由 M2/M4 使用 @RequireRole(ADMIN) 与 @RequireActiveUser，不把 shared:settlement:read 当写权限。

### 上门资料

VisitContactService 实现 VisitContactFacade。用 orderId 从 WorkOrderFacade.byOrderId 取得当前订单，仅当登录账号为该 ACTIVE 劳务、当天、状态 PENDING_VISIT 或 IN_SERVICE 时由 UserDirectory 提供 phone/address。响应 Cache-Control: no-store。不得把整份老人档案交给劳务。地址为空提示老人补录，接口返回 11009。读服务独立于 M1PlatformFacade，避免注入环。

### 账单

SettlementReadService 注入 List<SettlementQueryProvider>，按 type 检查两轨各一次，缺轨或重复返回 503。由服务端构造当前主体，提供方先按 elderId 或 workerId 限定，管理员允许全局。聚合端二次验归属，按 (settlementType,settlementId) 确定身份，重复冲突报警。按状态过滤后计算 total，再按 createdAt 降序、类型和 ID 升序稳定分页。PENDING 不计实收。课程数据量用内存归并，禁止直接 UNION 他人表。

### 壳联调缺口

ElderHallView 目前依赖 db 和 actions.createReservation，WorkerDeskView 仍调用 workerCheckIn/Out，AdminConsoleView 的异常数来自演示工单。分别改用 M2 页面、M3 页面与 cases 查询。展示由插件自身请求，避免把敏感资料放进全局 MockDatabase。SettlementRecord 增补 ADJUSTED。LIVE 模式禁止 Mock 写入，离线演示显式标识。

接口语义由 [共享契约](../../harness/tests/contracts/openapi/home-care.json) 与 [模块源码](../../backend/src/main/java/com/homecare/) 交叉确认；接口表为原设计参考，实际接口以源码为准。

## 错误与恢复

| 业务码 / HTTP | 触发条件 | 客户端动作 |
| --- | --- | --- |
| 11001 / 401 | 凭据不匹配 | 重试登录 |
| 11002、11004 / 404 | 用户或服务缺失 | 刷新目录 |
| 11003 / 409 | 重复账号 | 提示修正 |
| 11008 / 400 | 管理员自停 | 禁止操作 |
| 11005–11007 / 400 | 服务下架、角色错误、技能无效 | 重新选择 |
| 11009 / 409 | 缺上门资料 | 提示补齐 |
| 10500 / 503 | 提供方不可用 | 显示不可用并重试 |

通用错误遵循[共享信封](../contracts/shared/shared-contract.md)。401 清理登录态，403 清除敏感缓存，未知写入结果先查原资源和业务键。

## 页面与交互

## 主路径线框

```text
[登录 / 切人] → [我的首页]               [退出]
老人    今日服务     临时预约   长期合同    我的账单
劳务    今日任务     编辑技能   发布时段    收入
管理    账号 · 目录 · 派单 · 异常 · 合同 · 对账
```

| 角色和页面 | 组件与数据 | 操作、校验及跳转 | 空态或冲突处理 |
| --- | --- | --- | --- |
| 全部 登录 | LoginDialog · login/me | 账号与密码必填，成功后清空密码 | 身份失效回登录 |
| 老人 大厅 | ElderHallView · services/orders | 点服务带 serviceId 到预约，合同入口转协商 | 无目录显示刷新，未挂载禁用 |
| 劳务 工作台 | WorkerDeskView · skills/orders | 勾选技能整体替换，打开 M2 日历和 M3 工单 | 清空技能前确认 |
| 老/劳 档案 | ProfileEditor · me/editProfile | 按角色回填再全量提交，地址最多 255 字 | 不完整提示先补齐 |
| 管理 目录与账号 | AdminConsoleView · users/services/overview | 筛选，编辑正时长及非负时薪，启停二次确认 | 自停禁用，下架保留历史 |
| 全部 账单 | SettlementList · bills | 按轨道和状态展示来源，详情跳对应模块 | 无账目与缺少提供方分开提示 |

共用交互见 [产品](../product.md)。

## 验收依据

联合场景见 [验收入口](../../harness/acceptance/README.md)，模块原始测试矩阵见 [历史测试设计](../../archive/design/baseline/development-design/m1-platform/06-test-design.md)。
