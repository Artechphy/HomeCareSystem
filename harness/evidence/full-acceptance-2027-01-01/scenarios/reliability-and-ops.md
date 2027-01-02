# 阶段 07 & 08：数据一致性、并发性能、持续运行与故障恢复实测记录

- **受测版本**：`94e578055424bc6e9518a143299cf78181942962`（`main`）
- **实测环境**：macOS arm64（Darwin 25.6.0）、OpenJDK 21.0.12.1、Maven 3.9.16、Node v22.22.3、pnpm 11.5.1、Docker 29.5.2、PostgreSQL 16.16 Alpine（Harness 隔离容器），系统时区 PST / 业务时区 `Asia/Shanghai`（测试日期 `2027-01-02`）。

---

## 一、数据库核心不变量独立 SQL 审计（阶段 07）

| 编号 | 核查不变量 | 并发压测前 | 并发压测后 | 跨测试综合结论 |
|---|---|---|---|---|
| `INV-01` | 同一用户无违规重叠 `LOCKED` 时间槽 | `0` 违规 | `0` 违规 | **通过**（PG16 `btree_gist` 强兜底） |
| `INV-02` | 同一预约至多 1 个有效指派（`ACTIVE`/`FINISHED`） | `0` 违规 | `0` 违规 | **通过**（`uk_m2_current` 部分唯一索引兜底） |
| `INV-03` | 活跃指派均关联有效非取消工单 | `0` 违规 | `0` 违规 | **通过** |
| `INV-04` | 同一按次工单无重复结算 | `0` 违规 | `0` 违规 | **通过**（`UNIQUE(order_id)` 兜底） |
| `INV-05` | 同一合同同月无重复有效月薪账单 | `0` 违规 | `0` 违规 | **通过**（`UNIQUE(contract_id, period_start)` 兜底） |
| `INV-06` | 同一工单至多 1 条未决异常（`decision IS NULL`） | `0` 违规 | `0` 违规 | **通过**（`uk_m3_open_case` 兜底） |
| `INV-07` | 已取消合同发生项无残留 `PENDING_VISIT` 工单 | `0` 违规 | `0` 违规 | **通过** |
| `INV-08` | 已终止（`TERMINATED`）工单是否残留 `LOCKED` 时间槽 | `0`（干净库） | `0`（该库未触发 TERMINATE） | **失败（独立业务实测 `M3-TERMINATE-LOCK-LEAK` 实锤残留 2 条 `LOCKED` 槽位，见 `HC-006`）** |

> **Schema 级缺失不变量**：跨模块引用（`elder_id`/`worker_id`/`service_id`/`order_id`）均无外键；明细表无“至少一行且分钟之和等于主表时长”的 DB 约束；`m2_once_settlement`/`m4_period_settlement`/`m3_work_order`/`m2_assignment` 缺失高频查询索引。

---

## 二、高并发与幂等竞态实测结果（阶段 07）

| 用例 | 并发模型 | 实测响应分布 | 数据库状态与结论 |
|---|---|---|---|
| `CONC-01` 同老人 5 并发冲突预约 | 5 线程 `Barrier` 齐发（不同 `requestId`） | 1×`201/MATCHED`，4×`409/12003`，0×`500` | **通过**：单胜者双锁，零 500。 |
| `CONC-02` 同 `(elderId, requestId)` 5 并发重放 | 5 线程 `Barrier` 齐发完全相同请求 | 1×`201 (R-00000025)`，4×`409/12006`，0×`500` | **部分通过（`HC-024`）**：仅建 1 单不重复，但其余 4 并发未捕获唯一键后重查返原单，误报 `12006` 冲突。 |
| `CONC-03` 2 老人并发抢 1 劳务 | 2 线程 `Barrier` 抢单一可用劳务 | 1×`201/MATCHED`，1×`201/NO_CANDIDATE`，0×`500` | **通过**。 |
| **`CONC-04` 老人取消 vs 劳务退单（10 轮）** | 每轮 2 线程 `Barrier` 对撞 `/cancel` 与 `/return` | **10/10 轮触发 `HTTP 500/10500`**（7 次 `return` 报 500，3 次 `cancel` 报 500） | **失败（`HC-003` P0）**：`backend.log`（`traceId=3df3940483284cabace0957669dcea22`）实锤 `PSQLException: ERROR: deadlock detected`（AB-BA 行锁顺序相反）。 |
| `CONC-05` 5 并发 `close-month` | 5 线程齐发 `C1/2027-01` | 5×`400/14004`（月未结束），0×`500` | **通过**（DB 无异常写入）。 |

---

## 三、有限负载性能基线对比（阶段 07）

每接口执行 **4 并发 × 20 样本**（错误率均为 `0%`，PG 活跃连接 `11`，JVM RSS 稳定在 `260–276 MB`）：

| 接口 | 基线数据量（小数据） p50 / p95 / max | 中等合成数据（331 时段 + 350 槽位） p50 / p95 / max | 退化倍数与诊断 |
|---|---|---|---|
| `GET /api/m1/services` | `3.94 / 7.40 / 7.62 ms` | `3.60 / 5.98 / 6.14 ms` | `0.9x`（稳定） |
| `GET /api/m1/settlements` | `3.92 / 4.38 / 4.54 ms` | `4.10 / 4.67 / 4.68 ms` | `1.0x`（结算表行数未增；代码核实为全量内存聚合） |
| `GET /api/m3/orders` | `4.12 / 5.50 / 5.62 ms` | `4.56 / 6.03 / 6.26 ms` | `1.1x`（稳定） |
| **`POST /api/m2/reservations/preview`** | **`3.54 / 5.31 / 5.42 ms`** | **`36.36 / 49.77 / 50.70 ms`** | **`10.3x` 严重线性退化（`HC-018`）**：实证 `JdbcM2Store` 全表扫描 + `CandidateRanker` 7 日循环扫全表！ |
| `POST /api/m4/contracts/preview` | `29.03 / 41.30 / 41.63 ms` | `25.65 / 30.65 / 30.88 ms` | `0.9x`（按日期范围查锁，表现稳健） |

> 注：本机隔离环境有限负载数据仅用于暴露算法与查询退化趋势，不直接推算生产集群容量上限。

---

## 四、持续运行、调度、中断恢复与部署产物实测（阶段 08）

所有实验均在独立派生的 `backend.jar` 进程与临时隔离库（`t06_empty`/`t06_sched`/`t06_restore`）中执行，未修改系统时间、未触碰非归属服务，结束后全部清理。

| 用例 | 实验内容 | 实测结果 | 判定 |
|---|---|---|---|
| `OP-01` | 纯空库（仅 4 份 `01_schema.sql`，27 表 0 用户）启动独立 `backend.jar` | `/health=200`、`/demo-accounts=200(len=0)`、`login=401`、`/register=404`；**无首个管理员引导与开户能力**。 | **失败（`HC-001`）** |
| `OP-02A` | 启动独立 `backend.jar` 并开启 `m2.scheduler-enabled=true` | 10 秒内真实 `@Scheduled` 自动将已完成单 `O-SCH-1` 落库为 `m2_once_settlement(RECORDED|45.00)` 并回写 `m2_reservation=FINISHED`。 | **通过** |
| `OP-02B` | 同期开启 `m3.scheduler-enabled=true` | 66 秒内真实 `@Scheduled`（`initialDelay=60s`）自动将过期未签到单 `O-ABS-1` 标为 `EXCEPTION(ABSENT)`。 | **通过** |
| `OP-03A` | **默认配置**（未设固定密钥）重启独立 `backend.jar` | 重启后旧 JWT 调 `/me` 立即 **`401`**（全员掉线）；重启前签发且未过期的 6 位服务码核验签到失败 **`400/13004`**。 | **失败（`HC-008`）** |
| `OP-03B` | **配置固定环境变量** `HOMECARE_JWT_SECRET` + `HOMECARE_M3_CODE_SECRET` 后重启 | 重启后旧 JWT `/me=200` 存活，重启前签发的服务码核验签到 `200` 成功。 | **通过** |
| `OP-04` | 对专属隔离 PG16 容器 `docker pause` 3 秒再 `unpause` | 暂停期间 `/health` 不可达/超时；恢复 1.5 秒后 HikariCP 自动重连，`/health=200` 且业务单读取 `200` 零数据丢失。 | **通过** |
| `OP-05` | 对 `t06_sched` 执行 `pg_dump`（62,179 B）并导入全新空库 `t06_restore` | 27 张表逐表行数比对 **0 差异**，100% 完整恢复。 | **通过** |
| `OP-06` | 运行前端生产构建产物 `pnpm exec vite preview` | 静态页面可达，但 `/api/common/health` 无反向代理返回异常（仓库无 `preview.proxy` / Nginx / Dockerfile）。 | **失败（`HC-016`）** |

> **未实测的时间事件说明**：本次不修改系统时钟，因此 `M4MaintenanceJob` 跨月 1 日零点 cron（`0 0 0 * * *`）与跨年午夜切日未做真实时钟等待，而是结合静态代码（`MaintenanceService.java:78` 写死 `dayOfMonth == 1`）与现有 `M4ContractIntegrationTest`（`MutableClock`）给出确定性风险结论。
