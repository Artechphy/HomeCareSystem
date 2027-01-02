# M2 派单与时间资源模块深度验收报告

- **受测版本**：`94e578055424bc6e9518a143299cf78181942962`（`main`）
- **模块职责**：劳务可用时段发布与撤回、临时组合服务核价与预约、硬过滤与确定性 `R/F/L` 自动派单、跨轨共享时间锁池（`TimeResourceFacade`）、开工前退单重派、老人取消与无候选重试、临时按次结算与人工复核。
- **综合判定**：**部分通过（存在 P0 并发死锁）**（单线程预约/排序/跨轨双锁/退单重派核心算法正确；但实测暴露 `cancel` vs `giveBack` 100% 并发死锁 500、历史过去日期可预约、全表扫描 10.3 倍性能退化及默认关闭结算调度，**部署演示与试运行均受阻**）。

---

## 1. 功能覆盖与实测矩阵

| 能力项 | 后端接口 / 实现 | 前端入口 | 实测结论 | 核心实证 |
|---|---|---|---|---|
| 可用时段发布、重叠拦截与撤回 | `GET/POST/DELETE /api/m2/availability` | 劳务工作日历（管理端缺展示） | **部分通过（HC-017）** | `M2-ADJACENT-OVERLAP` 验证重叠拒 `409/12003`、相邻两段 `09-10`+`10-11` 合并覆盖 `09-11`（`eligibleCount=1`），E1 验证占用撤回拒 `409/12003`；但 `M2-PAST-DATE` 实测 `2020-01-08` 可用时段竟然 `201` 发布成功；`withdraw` 与 `dispatch` 存在 TOCTOU 竞态。 |
| 组合预约报价与二次核价 | `POST /api/m2/reservations/preview` & `/reservations` | 老人首页快速预约 / 找服务 | **部分通过（HC-011 / HC-017 / HC-024）** | `CE04` 验证中途调价拦截 `409/12006` 且已下单锁价 `55.0`；但 `M2-PAST-DATE` 可预约 `2020-01-08` 直接 `MATCHED` 建单；`CE01` 服务下架后同 `requestId` 重放先核价误报 `400/12001`；`CONC-02` 5 并发同 `requestId` 4 次误返 `409/12006`。 |
| 候选排序与跨轨双锁 | `CandidateRanker` / `TimeResourceService` / `JdbcM2Store` | 找服务 / 管理预约调度 | **部分通过（HC-018）** | E1/E3、`CONC-01`/`CONC-03` 验证 `R/F/L` 落库与单/多人抢窗单胜者两锁零 500；但 `REL-07` 在 331 时段 + 350 槽位下 `preview` 从 `p50 3.54ms` 恶化至 `36.36ms`（10.3 倍），因 `JdbcM2Store` 全表拉取且 `CandidateRanker` 7 日循环扫全表。 |
| 退单重派与老人取消/重试 | `POST /assignments/{id}/return`、`POST /reservations/{id}/cancel` & `/retry` | 劳务台 / 履约页 / 老人找服务 | **失败（HC-003 / HC-011）** | E4 与 `CE05` 验证单线程退单重派、不泄新劳务、无替补回落 `NO_CANDIDATE` 与签到后 `409/12007`；但 **`CONC-04` 10 轮并发 `cancel` vs `giveBack` 10/10 触发 PG 原生死锁（`HTTP 500/10500`, `deadlock detected`）**；`CE01` `retry` 绕过下架校验将下架服务重派为 `MATCHED`；重复退单返 `404/12002` 非 `409/12007`。 |
| 按次结算与异常复核 | `OnceBillingScheduler` / `GET /m2/settlements` / `POST /review` | 管理费用结算（仅 PENDING） | **部分通过（HC-007 / HC-024）** | `OP-02A` 开启调度器 10s 内真实自动生成 `RECORDED|45.00` 并回写 `FINISHED`；但默认 `scheduler-enabled=false` 且无手动触发 API 导致默认部署永不生成按次账单（`CE09` 实测 `0` 条）；同额复核丢失 `reviewer_id/review_note/reviewed_at`；扫描 SQL 每次全扫历史 `ACTIVE`/`FINISHED` 指派重复写库。 |

---

## 2. 关键设计局限与测试盲区

1. **通勤可达性局限（设计取舍，非实现缺陷）**：按 `ADR-003` 紧邻无缓冲语义，`09:00–11:00` 与 `11:00–13:00` 允许分派给同一劳务服务两位不同住址老人，在真实居家上门场景下缺少通勤时间缓冲会导致实际必迟到（并叠加 M3 59 秒签退窗口缺陷引发大面积异常）。
2. **Maven 单元测试盲区**：`backend/src/test/java/` 零 M2 测试类；M2 独立测试 `harness/tests/integration/dispatch/M2Verification.java` 全走纯内存 `InMemory*Store`，未覆盖 `JdbcM2Store` 与 PG16 锁序，导致 AB-BA 死锁与全表扫描长期潜伏。
3. **单机内存 ID 生成器**：`Ids.java` 使用 JVM 内存 `AtomicLong`，多实例或非连续重启部署存在主键冲突风险。

---

## 3. 优先改进建议

1. **P0 立即修复**：统一 `DispatchService.cancel` 与 `giveBack` 的行锁顺序为 `m2_reservation -> m2_assignment -> m3_work_order`，根除 AB-BA 死锁；向 M2 注入 `Clock` 拦截过去日期。
2. **P1 性能与业务闭环**：改造 `JdbcM2Store` 按 `(worker_id, service_date)` 索引查询并补齐 DB 索引；`reserve` 先查幂等再核价并在唯一键冲突后重查返回原单；`retry` 补验服务上架与老人 `ACTIVE`；`OnceBillingScheduler` 仅扫未终结待结算单并提供手动触发入口，同额复核保留审计字段；将 `Ids` 改为 PG 序列。
