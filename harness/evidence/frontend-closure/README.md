# Phase 3 前端业务闭环与体验修复实测 · 2026-12-29

- 分支：`fix/integration-frontend-closure`（基于已合入 Phase 1 & Phase 2 的 `main`）
- 自动化脚本：[frontend_closure_verify.py](../../tests/e2e/frontend_closure_verify.py)（Phase 3 专项 15 项）与 [three_portals_verify.py](../../tests/e2e/three_portals_verify.py)（T05 三端回归 43 项）
- 环境：Harness 管理的隔离 PG16 + Spring Boot 后端 + Vite 前端（测试结束后已执行 `./harness/run down` 清理）

## 1. 修复与闭环内容

1. **真实 M2 插件与离线态隔离**：
   - 新增 [plugin.tsx](../../../frontend/src/views/dispatch/plugin.tsx) 与 [DispatchWorkspaceView.tsx](../../../frontend/src/views/dispatch/DispatchWorkspaceView.tsx)，注册 `m2_dispatch`（`mode: 'LIVE'`）替换 `FALLBACK_MOCK_PLUGINS`；`#/m2-dispatch-view` 按角色挂载真实 M2 预约/日历/管理监管视图。
   - [mockStore.tsx](../../../frontend/src/mock/mockStore.tsx) 在 `LIVE_API` 模式下自动清理 `localStorage` 中的 `home_care_m1_mock_db_v1`，避免演示离线数据残留。
2. **跨模块参数化导航与会话安全**：
   - [domain.ts](../../../frontend/src/types/domain.ts)、[App.tsx](../../../frontend/src/App.tsx)、[FulfillmentView.tsx](../../../frontend/src/views/fulfillment/FulfillmentView.tsx)、[ContractDetail.tsx](../../../frontend/src/views/agreement/ContractDetail.tsx)、[M4ContractView.tsx](../../../frontend/src/views/agreement/M4ContractView.tsx) 支持 `navigate(routeId, params?)`，实现 `orderId` 直达履约工单详情、`{ tab: 'payroll' }` 直达月薪结算页。
   - [client.ts](../../../frontend/src/api/client.ts) 增加已鉴权请求 401/403 全局事件监听（未携带 token 的启动探测不误弹登录窗）；[App.tsx](../../../frontend/src/App.tsx) 与 [PortalSubViews.tsx](../../../frontend/src/views/platform/PortalSubViews.tsx) 补齐退出登录按钮（`POST /api/common/auth/logout`）并在登录成功后清空密码输入态。
3. **三端业务闭环与并发交互修复**：
   - **老人端**（[PortalSubViews.tsx](../../../frontend/src/views/platform/PortalSubViews.tsx)、[FulfillmentView.tsx](../../../frontend/src/views/fulfillment/FulfillmentView.tsx)）：临时预约记录列表支持重试派单、取消预约（原因弹窗调用 `POST /api/m2/reservations/{id}/cancel`）及直达履约工单；服务时长正整数校验与 `12006` 重新核价提示；「我的费用」接入统一两轨账单 `GET /api/m1/settlements`（区分已确认与待确认/待复核）；评价提交后精准刷新对应工单缓存并加 `reqSeqRef` 竞态防抖。
   - **劳务端**（[WorkerDeskView.tsx](../../../frontend/src/views/platform/WorkerDeskView.tsx)、[PortalSubViews.tsx](../../../frontend/src/views/platform/PortalSubViews.tsx)、[FulfillmentView.tsx](../../../frontend/src/views/fulfillment/FulfillmentView.tsx)）：首页保持零内联住址/电话暴露，新增按需「查看上门资料」弹窗（`GET /api/m1/orders/{id}/contact`，`Cache-Control: no-store`，关闭即清空状态）；临时待上门工单新增「申请退单 / 退单重派」（`POST /api/m2/assignments/{id}/return`）；工作日历撤销前二次确认并明示自动接单规则；个人中心接入真实服务技能维护（`GET/PUT /api/m1/workers/{id}/skills`）及清空二次确认。
   - **管理端**（[PortalSubViews.tsx](../../../frontend/src/views/platform/PortalSubViews.tsx)）：基础管理新增服务项目编辑弹窗（`PUT /api/m1/services/{id}`）、启停二次确认、防重复提交锁及禁用管理员自停用；派单监管支持按人员/日期筛选并点击 `orderId` 跳转；异常仲裁弹窗拉取 M3 履约记录与证据、不完整时禁用 `TO_CONFIRM`、409 自动重载；按次复核弹窗展示 M3 履约记录、409 自动重载，并可直达 M4 薪资页。

## 2. 实测记录与结果

| 检查项 | 命令 / 范围 | 结果 | 说明 |
|---|---|---|---|
| 前端构建与类型检查 | `pnpm --dir frontend build` (`tsc --noEmit && vite build`) | PASSED | 0 类型错误，4 个实时模块正常挂载 |
| Phase 3 浏览器闭环 | `uv run --offline --with playwright python harness/tests/e2e/frontend_closure_verify.py` | **15/15 PASSED** | 零 `pageerror`；首轮曾暴露启动未鉴权 401 误弹登录框，修复 `sentAuthToken` 判定后复测全通过 |
| T05 三端首页回归 | `uv run --offline --with playwright python harness/tests/e2e/three_portals_verify.py` | **43/43 PASSED** | 1440×960 三端对照、同单闭环、隐私边界、500 恢复与 320–1440px 共 21 组断点 0 溢出、0 `pageerror` |
| 工程检查 | `./harness/run check` | PASSED | Maven 50 项测试、前端构建、OpenAPI 结构、PG 参考、M2 领域、文档链接、所有权检查全部通过 |
| 全量 HTTP 集成 | `./harness/run verify all` | **7/7 PASSED** | E1–E7 真实 HTTP + PG16 断言全部通过 |
| 环境清理 | `./harness/run down` | PASSED | 已停止托管容器与前后端进程 |

## 3. 关键真实 API 覆盖（脱敏摘要）

- 鉴权与壳层：`POST common/auth/login -> 200`、`POST common/auth/logout -> 200`、`GET common/modules -> 200`
- M1 桥接与管理：`GET m1/orders/{orderId}/contact -> 200`、`GET m1/settlements -> 200`、`GET/PUT m1/workers/U-WORKER-01/skills -> 200`、`PUT m1/services/SVC-01 -> 200`
- M2 派单闭环：`POST m2/availability -> 201`、`DELETE m2/availability/{id} -> 200`、`POST m2/reservations/preview -> 200`、`POST m2/reservations -> 201`、`POST m2/reservations/{id}/cancel -> 200`、`POST m2/assignments/{id}/return -> 200`

## 4. 遗留与后续

- 成员签认（M1–M4 四模块成员及 ADR-001/003–006 评审确认）待 Phase 4 汇总清单并由各成员本人确认。
- Harness `check` 的 OpenAPI 覆盖自动比对、分支所有权校验增强以及课程报告第九章/全稿与交付包重生待 Phase 4（`contract/align-verify-and-report`）推进。
