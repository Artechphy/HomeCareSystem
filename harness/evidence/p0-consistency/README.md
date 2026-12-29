# 2026-12-29 Phase 1 后端一致性修复实测（`fix/integration-p0-consistency`）

在隔离 PG16（Harness 管理）上完成 Phase 1（M2 + M4 后端 P0/P1 一致性修复及 E2E 回归校准）。成员签认另行完成，本分支未推送、未合入 `main`。

## 修复范围

- **M2（派单、时间锁、退单与按次结算）**：
  - `M2ExceptionHandler` 补 `@Order(Ordered.HIGHEST_PRECEDENCE)`，恢复 `12001–12007` 映射至 400/404/409（修复全部退化为 `500/10500`）。
  - `DispatchService` + `JdbcM2Store` 补齐候选级 JDBC 保存点（`PROPAGATION_NESTED`）与 PG `23P01` 精准捕获，按 `(serviceDate, ownerId, startTime, visitId)` 全局排序加锁，区分老人自冲突（`409/12003`）与劳务占用冲突（换候选/`NO_CANDIDATE`）。
  - `M2Controller.withdraw` 修正占用重叠判定取反并加行锁；`publish` 补技能前置校验与 `AV-` 序列推进；`reserve` 拒绝重复项目（`12001`）、核验变价（`12006`）并统一汇总取整；持久化 R/F/L 评分与解释。
  - `M2Controller.giveBack` 遵守隐私与 OpenAPI 契约返回原 `RETURNED` 指派（含真实 `endReason`，不泄露替代劳务），并加行锁与 M3 `13007 -> 12007` 翻译。
  - `OnceBillingScheduler` 单单事务写账并回写 `FINISHED`，加 `homecare.m2.scheduler-enabled` 开关（消除 M3 独立单测缺失 `m2_assignment` 报错）；移除 `M2MemoryState` 生产 `@Component`。
- **M4（改约、月薪核对与事务安全）**：
  - `ActivationService.executeAmend` 与 `ChangeService.previewAmend` 排除已获批 `LEAVE` 日期（E5 闭环）。
  - `PayrollService.computeDifferences` 分离活发生项与 `CANCELLED` 行，避免改约日期上旧取消行覆盖活工单；`computeBaseAmount` 同日替换优先 `EFFECTIVE` 版本。
  - `ConfirmationMapper.insertConfirmationIdempotent`（`ON CONFLICT DO NOTHING`）消除 `markSystem` 的 PG `25P02` 事务中止风险；`allocateAndCreate` 仅对 `M2Exception(12003)` 翻译为 `14003` 并直接透出冲突日，不再吞死锁/断连等运行异常。
  - 多版本 `AMEND`/`PAUSE` 截断所有未来 `EFFECTIVE` 计划；`M4ContractFacade.occurrence` 接入双签核验（含 `RESUME`）；`previewAmend` 对重叠挪时改用差集区间预检；`propose` 补齐并发重放与 `renewedFrom` 原合同状态校验。

## 隔离实测结果

- `./harness/run doctor`：PASSED（`20261229T051353Z-a8320f-doctor`）
- `./harness/run check`：PASSED（`20261229T061427Z-dd165d-check`）— Maven 48 项全过且 M3 独立夹具日志中 `m2_assignment` 缺表报错为 `0`；四域 SQL 约束与单文件导出通过；前端构建、8 份公共 Java 契约、TS 客户端、OpenAPI 结构、参考 PG、M2 独立 25 断言、链接与所有权策略测试全部通过。
- `./harness/run verify all`：PASSED（`20261229T061516Z-5da7cf-verify-all`）— **E1–E7 全部通过（7/7 PASS，0 FAILED，0 PARTIAL）**：
  - **E1**：通过（含持久化 R/F/L 分数 > 0、占用时段撤回 `409/12003` 拦截、结算后回写 `FINISHED`）
  - **E2**：通过
  - **E3**：通过（含老人自冲突 `409/12003`、劳务独占 `NO_CANDIDATE`、同老人并发抢窗 `409/12003` vs `200/0` 与跨老人同劳务并发保存点回滚 `NO_CANDIDATE` vs `200/0`，均为一单两锁零 500）
  - **E4**：通过（含返回原 `RETURNED` 指派不泄新劳务、持久化退单原因、签到后退单 `409/12007`、无人接替 `RETURNED` + 库态 `NO_CANDIDATE`、并发签到/退单串行化）
  - **E5**：通过（含重叠挪时差集预检精准报第三方冲突、改约预览与落库均保留已批请假、改约后月结差异核对准确检出活发生项）
  - **E6 / E7**：通过
- `bash harness/scripts/check-ownership.sh`：PASS（全部改动文件在 `fix/integration-*` 白名单内）
- `./harness/run down`：PASSED（`20261229T061633Z-5dbb6e-down`）
