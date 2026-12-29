# 2026-12-29 Phase 2 M1 跨模块只读桥接与调度收口实测（`fix/integration-m1-bridges`）

基于合入 Phase 1 后的本地 `main`，在隔离 PG16（Harness 管理）完成 T04（M1 受限上门资料、两轨账单统一只读聚合、下架技能拦截及三模块调度开关统一配置）。成员签认另行完成，本分支未推送、未合入 `main`。

## 实现范围

- **受限上门资料（`GET /api/m1/orders/{orderId}/contact`）**：
  - 新增 `VisitContactService`（实现 `VisitContactFacade`，独立于 `M1PlatformFacade` 避免注入环）与 `VisitContactController`。
  - 严格限定当次有效指派的 `ACTIVE` 劳务在服务当天（Asia/Shanghai）且工单状态为 `PENDING_VISIT` 或 `IN_SERVICE` 时读取老人电话与住址；响应强制 `Cache-Control: no-store`；缺地址或电话返回 `409 / 11009`。
- **两轨账单统一只读聚合（`GET /api/m1/settlements`）**：
  - 修复 M2 `OnceBillingService.OnceSettlement` 与 `JdbcM2Store` 持久化并透传真实 `created_at`（不再伪造当前时间）。
  - 新增 `SettlementReadService` 与 `SettlementController`，注入 `List<SettlementQueryProvider>`：校验 `ONCE_ORDER` 与 `CONTRACT_PERIOD` 两轨各恰有 1 个提供方（缺轨或重复返回 `503 / 10500`）；由服务端 `AuthContext` 构造主体并二次核验归属；按 `(settlementType, settlementId)` 识别跨轨同 ID 与冲突；按 `status` 过滤并以 `createdAt DESC, settlementType ASC, settlementId ASC` 稳定分页。
- **M1 边界与调度配置统一**：
  - `WorkerSkillsService.replace` 拦截下架服务（`400 / 11005`）。
  - `application.yml` 统一暴露 `homecare.m2/m3/m4.scheduler-enabled` 环境变量开关（默认 `false` 保持隔离测试无背景干扰，生产可按需开启）。

## 隔离实测结果

- **OpenAPI 覆盖度**：`59 / 59` 端点 **100% 匹配**（0 缺失、0 偏移）。
- `./harness/run check`：PASSED（`20261229T062120Z-6aa81b-check`，Maven 50 项含新增 `M1BridgesUnitTest` 覆盖缺轨 503、重复轨 503、跨轨同 ID、越权过滤、非当天/已签退/非本人/暂停/缺地址 11009）。
- `./harness/run verify all`：PASSED（`20261229T062208Z-6244b9-verify-all`，E1–E7 全部通过，含 E1 实库验证 `GET /api/m1/orders/{id}/contact` `Cache-Control: no-store`、非指派/老人/签退后 403 拒绝，以及 E7 验证老人/劳务/管理员统一读两轨账单与非参与方 0 泄露）。
- `bash harness/scripts/check-ownership.sh`：PASS。
- `./harness/run down`：PASSED。
