# Phase A 课程答辩止血修复复验实测（2027-01-01）

针对 [全项目验收报告](../full-acceptance-2027-01-01/README.md) 提出的 Phase A 阻断与高感知缺陷，在短期集成修复分支 `fix/integration-phase-a-fixes`（基于 `main` `94e5780`）完成代码与脚本修复并逐项真机复验。

## 修复与复验矩阵

| 缺陷编号 | 修复内容 | 复验方式 | 复验结果 | 证据 |
|---|---|---|---|---|
| `HC-002` | 新增可配置签退宽限 `homecare.m3.checkout-grace-minutes`（默认 15 分钟），宽限内准点签到签退正常转 `PENDING_CONFIRM`，超宽限才记 `OVERTIME` | Maven `M3FulfillmentIntegrationTest.t07`（+5m 正常、+20m 超时） | **通过** | `backend/src/test/java/.../M3FulfillmentIntegrationTest.java` |
| `HC-006` | `ExceptionService.resolve` 的 `TERMINATE` 分支同事务调用 `TimeResourceFacade.release` 释放 M2 双锁 | Maven 单测 + 独立 HTTP/PG16 复验 | **通过**（`remaining_LOCKED=0`） | `M3FulfillmentIntegrationTest.t09` + 实测日志 |
| `HC-004` | `FulfillmentView.tsx` 老人端 `ElderPanel` 补齐「服务中工单」分组及详情/报异常入口 | Playwright 真机签到后核验 | **通过**（显示 `服务中工单（1）`） | [reverify-hc004-in-service.png](screenshots/reverify-hc004-in-service.png) |
| `HC-005` | 移除 `PortalSubViews.tsx` 内联双栏样式，改由 `.elder-services-grid` 响应 `<1024px` 折叠为单栏 | Playwright 390px 几何测量 + 视觉复核 | **通过**（`sw=390, stacked=True, widths=[360,360]`） | [reverify-hc005-390px.png](screenshots/reverify-hc005-390px.png) |
| `HC-014` | `M4ContractView.tsx` `useEffect([userId])` 改为仅在真正切人时重置，保留首次挂载 `{ tab: 'payroll' }` | Playwright 费用页点击跳转核验 | **通过**（落于 `周期薪资` Tab） | [reverify-hc014-payroll-tab.png](screenshots/reverify-hc014-payroll-tab.png) |
| `HC-020` | `WorkerDeskView.tsx` 改接 `GET /api/m1/settlements` 双轨统一账单并移除过时「M2 待补」提示 | Playwright 劳务首页核验 | **通过** | [reverify-hc020-worker-desk.png](screenshots/reverify-hc020-worker-desk.png) |
| `HC-022` | 绑定 `body` 至 `--portal-body-size`（老人 18px）、`a11yMode` 持久化至 `localStorage`、高对比度覆写硬编码浅蓝渐变、路由改用 `pushState` 且移除状态更新器内 hash 副作用 | Playwright 4 项实测 | **通过**（`18px` / `care-large` 刷新留存 / `rgb(255,255,255)` / `go_back` 返回上一页） | [reverify-hc022-high-contrast.png](screenshots/reverify-hc022-high-contrast.png) |
| `HC-025` | 更新 `visit.py`、`roles.py` 适配新版演示坞与 LIVE M2；修复 `frontend_closure_verify.py` 避开 2027-01 种子周一锁槽 | `./harness/run verify all`、`HC_BROWSER=1 verify E1/E6`、`frontend_closure_verify.py`、`roles.py` | **全部通过**（E1–E7 7/7、E1/E6 浏览器通过、Phase 3 15/15、roles 通过） | Harness 运行日志 |
