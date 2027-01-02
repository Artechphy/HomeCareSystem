# M1 平台管理与身份模块深度验收报告

- **受测版本**：`94e578055424bc6e9518a143299cf78181942962`（`main`）
- **模块职责**：统一身份认证与权限基线、三角色档案与启停管控、服务目录管理、劳务技能维护、受限上门资料隐私窗口（`VisitContactFacade`）、两轨账单只读聚合（`GET /api/m1/settlements`）及平台运营概览。
- **综合判定**：**部分通过**（课程演示主流程可用；存在账号全生命周期空白、登出与停用权限撤销不彻底、密钥重启失效及前端入口口径漂移，**暂不可用于真实试运行**）。

---

## 1. 功能覆盖与实测矩阵

| 能力项 | 后端接口 / 实现 | 前端入口 | 实测结论 | 核心实证 |
|---|---|---|---|---|
| 统一登录与 JWT 签发 | `POST /api/common/auth/login` (`AuthService`) | 演示控制坞登录弹窗 | **通过（仅存量账号）** | 支持 `userId`/`phone` + BCrypt（cost 12），含防时序枚举 `dummyHash`；默认 TTL 8h。 |
| 首个管理员与开户/改密 | **无实现**（`M1Error.USER_CONFLICT` 死码） | 无 | **失败（HC-001）** | `OP-01` 纯空库（27 表 0 用户）启动后 `/health=200`、`/demo-accounts=[]`、`/register=404`，系统完全无法初始化与开户。 |
| 退出登录与会话吊销 | `POST /api/common/auth/logout` | 演示面板 / 个人中心 | **失败（HC-009 / HC-019）** | `M1-LOGOUT-JWT` 实测 `logout=200` 后持旧 JWT 调 `/me` 仍 `200`；前端个人中心退出仅弹提示不弹登录窗、背景残留老人住址且后续 401 被屏蔽。 |
| 账号启停与停用边界 | `PATCH /api/m1/users/{id}/status` | 管理端基础管理 | **部分通过（HC-009）** | 禁管理员自停用（`400/11008`）与禁跨角色写通过；但 `M1-PAUSED-ACCESS` 实测 `PAUSED` 账号仍可登录（`200`）并读全部非写接口（含 `/m1/settlements`、停用管理员可读 `/m1/users`），且停用不联动下游在途工单/合同。 |
| 个人档案与统计同步 | `PUT /api/m1/users/me/profile` / `GET /m1/users/{id}` | 个人中心（管理端缺详情） | **部分通过（HC-021）** | 老人/劳务修改自身基础字段有效；但 `CE09` 实测完单+5星评价后 `m1_worker_profile` 仍为 `4.90|128` 纹丝未动（全库无写入逻辑）；管理端未接 `GET /m1/users/{id}`。 |
| 服务目录增改上下架 | `/api/m1/services*` (`CatalogService`) | 老人找服务 / 管理基础管理 | **部分通过（HC-011）** | 新增（序列号 `SVC-xx`）、编辑、上下架与老人列表隐藏均正常；但 `M1-DISABLED-SVC-DETAIL` 实测老人 `GET /api/m1/services/SVC-10` 仍返回 `200 (isActive=false)`。 |
| 劳务技能维护 | `GET/PUT /api/m1/workers/{id}/skills` | 劳务个人中心（管理端缺失） | **部分通过（HC-026）** | `M1-SKILLS-DISABLED` 实测保存已下架服务拦截 `400/11005`；但 `GET /m1/services/{id}/workers` 前端零调用，管理端无查看/代管入口。 |
| 受限上门资料隐私窗口 | `GET /api/m1/orders/{id}/contact` | 劳务工作台弹窗（任务页缺失） | **部分通过（HC-026）** | `M1-CONTACT-LIVE` 实测当日指派劳务返回 `200` 且带 `Cache-Control: no-store`，非指派劳务 `403`，首页无内联暴露；但劳务「我的任务」（`FulfillmentView`）缺少查看按钮。 |
| 两轨账单只读聚合 | `GET /api/m1/settlements` (`SettlementReadService`) | 老人费用 / 劳务收入（首页与管理端未接） | **部分通过（HC-020）** | E7 与单测验证三角色隔离、防同 ID 覆盖、缺轨 `503` 均通过；但采用全量拉入 JVM 内存合并排序分页；劳务首页仍用旧 M4 接口且显示过时「M2 待补」提示；管理结算页未接入导致无法查已入账按次单。 |
| 平台运营概览 | `GET /api/m1/admin/overview` | 管理首页未接入 | **部分通过（HC-020）** | 后端接口可用，但 `AdminConsoleView` 未使用该接口而改用 5 个 `pageSize=100` 列表前端硬算，超 100 条将静默截断 KPI。 |

---

## 2. 独立运行限制与安全隐患

1. **演示数据耦合生产接口**：`GET /api/common/auth/demo-accounts` 免鉴权公开返回 6 个硬编码演示账号，无 profile/配置关闭开关；前端构建产物硬编码 `DEMO_PASSWORD = 'HomeCare@2026'` 并在无 Token 时自动登录 `U-ELDER-01`。
2. **重启会话全灭**：`application.yml` 默认 `HOMECARE_JWT_SECRET` 为空，`JwtTokenService` 进程内随机生成密钥。`OP-03A` 实测重启后旧 Token 立即 `401`；配置环境变量 `HOMECARE_JWT_SECRET` 后 `OP-03B` 验证重启存活。
3. **CORS 写死本机**：`WebConfig.java:30` 硬编码仅允许 `http://127.0.0.1:5173` 与 `http://localhost:5173`，脱离本机开发端口部署必遇跨域阻断。

---

## 3. 跨模块影响与优先改进建议

- **跨模块影响**：M1 账号停用（`PAUSED`）和服务下架（`isActive=false`）目前为纯表状态修改，未与 M2/M3/M4 在途单据做前置校验或阻断联动，直接引发 `CE01`（下架仍派单/签生效）、`CE02`（合同期停用解约死锁）、`CE03/CE03B`（待确认期停用死胡同或被激活）。
- **优先改进**：① 补齐首个管理员引导、管理员开户、修改/重置密码与登录防爆破；② `m1_user` 增 `token_version` 使登出与停用即时吊销 JWT，`login` 拦截 `PAUSED`；③ 生产 profile 强制固定 `HOMECARE_JWT_SECRET`、关闭 `/demo-accounts`、外部化 CORS；④ 修复劳务首页与管理概览接口接入、补齐 `m1_worker_profile` 统计同步。
