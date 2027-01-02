# M3 统一工单与履约模块深度验收报告

- **受测版本**：`94e578055424bc6e9518a143299cf78181942962`（`main`）
- **模块职责**：双轨幂等统一建单（`WorkOrderFacade`）、一次性 6 位服务码签发与核码签到、签退与偏差检测、老人完工确认与单次评价、异常登记/缺勤扫描与管理员裁决、不可变审计轨迹与只读凭证（`FulfillmentFacade`）。
- **综合判定**：**失败（存在 3 项直接阻断真实使用的 P0 缺陷）**（服务码安全摘要、5 次错码独立计数、防重确认与评价、缺凭证禁 `TO_CONFIRM` 扎实；但实测暴露 **59 秒签退窗口导致晚 1 分钟签退强判异常**、**管理员 `TERMINATE` 泄漏 M2 双锁**、**老人端「我的日程」遗漏 `IN_SERVICE` 工单** 及多个非终态死胡同）。

---

## 1. 功能覆盖与实测矩阵

| 能力项 | 后端接口 / 实现 | 前端入口 | 实测结论 | 核心实证 |
|---|---|---|---|---|
| 跨轨幂等建单与取消 | `WorkOrderFacade` (`OrderCommandService`) | 上游 M2/M4 调用 | **部分通过（HC-011）** | E1/E2/E4 验证幂等键、规范 SHA-256 摘要、双锁反查通过；但建单不校验服务 `isActive` 与参与方 `ACTIVE`；`cancel()` 不校验逾期窗口，缺勤扫描前上游取消/退单可掩盖旷工。 |
| 6 位服务码签发与核码签到 | `POST /orders/{id}/code` & `/check-in` | 老人首页/日程，劳务台/任务 | **部分通过（HC-008）** | `M3-5-WRONG-CODES` 实测连续 5 次错码均返 `400/13004`，随后正确码亦被拒，DB 验证 `failed_attempts=5` 且 `code_digest=NULL`；`M3-CHECKIN-EARLY-CO` 验证重签废旧码与正常签到 `200`；但 `OP-03A` 实测未配 `HOMECARE_M3_CODE_SECRET` 时重启后端导致未过期服务码全失效（`400/13004`），配置固定密钥后 `OP-03B` 存活。 |
| 劳务签退与偏差检测 | `POST /orders/{id}/check-out` | 劳务台 / 我的任务 | **失败（HC-002）** | 提前签退拦截 `409/13006` 通过；但 **`M3-59SEC-CHECKOUT-BUG` 实测工单 `O57b8b588cdf44c68b32d (12:07-12:08)` 准点签到后，仅在 `12:09`（晚 1 分钟）签退即被强判 `EXCEPTION(OVERTIME|签退晚于约定结束 1 分钟)`**——真实业务中劳务结束填写总结超过 59 秒即进异常队列，严重不可用。 |
| 老人完工确认与单次评价 | `POST /orders/{id}/confirm` & `/rating` | 老人首页 / 我的日程 | **部分通过（HC-004 / HC-010 / HC-021）** | `CE09` 验证确认防重 `409/13007`、评价防重 `409/13008`；但无超时自动确认，老人被停用后彻底死胡同（`CE03`）；评价不更新 `m1_worker_profile`；前端老人端「我的日程」漏渲染 `IN_SERVICE` 工单（`UI-ELDER-IN-SERVICE-MISSING` 实证消失）。 |
| 异常登记、缺勤扫描与裁决 | `POST /orders/{id}/exceptions` / `M3AbsentSweepJob` / `POST /exceptions/{id}/resolve` | 三端异常入口 / 管理异常页 | **失败（HC-006 / HC-007）** | 缺签退凭证禁 `TO_CONFIRM`（`409/13007`）与开启调度后 66s 自动扫 `ABSENT`（`OP-02B`）通过；但 **`M3-TERMINATE-LOCK-LEAK` 实测管理员裁决 `TERMINATE` 后 `m2_time_window_slot` 残留 2 条 `LOCKED` 槽位**，直接阻塞双方后续预约；默认调度关闭无手动扫缺勤入口。 |

---

## 2. 非终态死胡同（无继续处理入口审计）

| 非终态 | 正常下一步责任人 | 卡死触发条件 | 实际后果 |
|---|---|---|---|
| `PENDING_VISIT` | 老人出码 + 劳务签到 | 默认 `m3.scheduler-enabled=false` 下劳务爽约过期未签到 | 既无自动扫 `ABSENT` 也无手动扫描入口，永久滞留 `PENDING_VISIT`，且 M4 `close-month` 复核未拦截此状态。 |
| `IN_SERVICE` | 劳务签退 | 劳务忘记签退、失联或中途被管理员停用（`PAUSED`） | `M3AbsentSweepJob` 不扫描 `IN_SERVICE`；老人端「我的日程」还隐藏了 `IN_SERVICE` 工单，只能靠人工报异常后被迫 `TERMINATE`。 |
| `PENDING_CONFIRM` | 老人确认 | 老人长期忘操作或被管理员停用（`PAUSED`） | 无超时自动确认机制，管理员被严禁代确认（`403/10003`），即使报异常裁决 `TO_CONFIRM` 仍退回死胡同，只能被迫 `TERMINATE` 抹杀已履约事实（`CE03`）。 |

---

## 3. 优先改进建议

1. **P0**：① 在 `FulfillmentService.checkOut` 引入合理的签退宽限窗口（例如允许约定结束时间后 15 分钟内正常签退转 `PENDING_CONFIRM`，超宽限才记 `OVERTIME`）；② 在 `ExceptionService.resolve` 的 `TERMINATE` 分支注入 `TimeResourceFacade` 同事务释放 M2 双锁；③ 在前端 `FulfillmentView.tsx` `ElderPanel` 补齐 `IN_SERVICE` 分组展示与异常入口；④ 在 `application.yml` 声明并在 prod 强制校验 `HOMECARE_M3_CODE_SECRET`。
2. **P1**：增加 `PENDING_CONFIRM` 超时自动确认（如 48–72 小时）与 `IN_SERVICE` 长期未签退自动告警/扫描；开启调度器并补齐管理员手动触发缺勤扫描入口；`cancel()` 拒绝已过 `endTime` 的旷工工单静默取消。
