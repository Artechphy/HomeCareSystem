# 6 过程建模

本章采用结构化过程建模方法，从外部交互边界、功能层次结构、业务事件响应、内部数据流转与数据字典五个维度描述系统的数据处理逻辑，并保证 0 层上下文数据流图与 1 层系统数据流图的输入输出严格平衡，且数据存储分组与第 5 章 27 张数据表一一对应。

## 6.1 上下文数据流图

图 6-1 给出了系统的上下文数据流图（0 层 DFD），将整个“Home-Care 居家养老服务管理系统（0）”抽象为单一处理框，刻画其与三类外部实体（老人、劳务人员、平台管理员）之间的全部顶层输入输出数据流。外部实体均不直接访问内部数据存储，全部交互均通过核心系统处理后返回结构化结果或状态凭证。

![图 6-1 系统上下文数据流图（0 层 DFD）](../assets/diagrams-img/fig-6-1-context-dfd.png)

**图 6-1 系统上下文数据流图（0 层 DFD）**（图源：`report/assets/diagrams-src/fig-6-1-context-dfd.mmd`）

## 6.2 功能分解图

图 6-2 给出了系统的功能分解图（FDD），采用规范的两级编号（`1.0` 至 `4.0` 对应四大业务域，`1.1` 至 `4.3` 对应子功能处理），与第 4 章用例（UC-01 至 UC-11）及第 6.4 节 1 层系统 DFD 的处理框编号完全一致。

![图 6-2 系统功能分解图（FDD）](../assets/diagrams-img/fig-6-2-fdd.png)

**图 6-2 系统功能分解图（FDD）**（图源：`report/assets/diagrams-src/fig-6-2-fdd.mmd`）

## 6.3 事件图

图 6-3 以事件驱动视角展示了系统响应的 8 类核心外部与时间事件（涵盖预约提交、退单请求、合同双签、服务码签发与核验、完工签退与确认、异常上报与裁决、以及自然月结/超时缺勤定时扫描），清晰呈现每个事件的触发源、对应处理过程与产生的核心输出流。

![图 6-3 系统核心业务事件图](../assets/diagrams-img/fig-6-3-event-diagram.png)

**图 6-3 系统核心业务事件图**（图源：`report/assets/diagrams-src/fig-6-3-event-diagram.mmd`）

## 6.4 系统数据流图

图 6-4 展示了 1 层系统数据流图（System DFD），将顶层系统分解为 `1.0 平台身份与目录管理`、`2.0 预约派单与时间资源管理`、`3.0 统一工单履约管理`、`4.0 长期合同与周期薪资管理` 四个主处理框，并关联四个与第 5 章严格对应的数据存储：`D1 账号目录与技能库（m1_*/sys_*）`、`D2 预约派单与时间锁库（m2_*）`、`D3 统一工单与履约证据库（m3_*）`、`D4 长期合同与月薪库（m4_*，设计态）`。

**上下层输入输出平衡性核对**：
- 0 层中“老人”向系统输入的登录/预约/合同表决/服务码/完工确认/异议数据流，在 1 层中分别进入 `1.0`、`2.0`、`4.0`、`3.0`，无遗漏也无凭空新增；
- 0 层中“劳务”与“管理员”的全部输入输出流均与 1 层各处理框外部流一一守恒；
- 1 层内部新增的处理间数据流（如 `2.0/4.0 → 3.0` 的规范化 `Visit` 建单请求、`4.0 → 2.0` 的批量双锁占用、`3.0 → 2.0/4.0` 的只读履约凭证与历史评分）均位于系统边界内部，符合 DFD 平衡规则。

![图 6-4 系统数据流图（1 层 DFD）](../assets/diagrams-img/fig-6-4-system-dfd.png)

**图 6-4 系统数据流图（1 层 DFD）**（图源：`report/assets/diagrams-src/fig-6-4-system-dfd.mmd`）

## 6.5 数据结构定义

表 6-1 按结构化数据字典符号（`=` 定义、`+` 顺序组合、`{}` 重复、`[]` 互斥选择、`()` 可选）定义了跨模块与核心业务处理中的 6 组关键数据结构，字段语义与 `docs/flows.md` 及 `docs/contracts/shared/shared-contract.md` 保持一致。

**表 6-1 系统核心数据结构定义表**

| 数据结构名 | 组成定义（结构化数据字典） | 关键类型与约束 | 关联处理与存储 |
| :--- | :--- | :--- | :--- |
| **组合预约请求** | `elderId + requestId + serviceDate + startTime + endTime + 1{ serviceId + minutes }N + (note)` | `startTime < endTime < 24:00`；`sum(minutes) = windowMinutes`；`(elderId, requestId)` 防重 | 老人 → `2.0` → `D2` |
| **统一上门建单载荷（Visit）** | `sourceType[RESERVATION\|CONTRACT] + sourceId + visitId + (planId) + elderId + workerId + serviceDate + startTime + endTime + 1{ serviceId + minutes }N + payloadHash` | `idempotencyKey = sourceType:visitId`；`payloadHash` 为排序后 UTF-8 JSON 数组 SHA-256 | `2.0`/`4.0` → `3.0` → `D3` |
| **双方时间锁条目（Slot）** | `slotId + ownerId + ownerRole[ELDER\|WORKER] + sourceType + sourceId + visitId + serviceDate + startTime + endTime + status[LOCKED\|RELEASED]` | 同 `ownerId` 在 `LOCKED` 下按 `[start, end)` GiST 排他 | `2.0`/`4.0` ↔ `D2` |
| **服务码核验凭证** | `orderId + code6Digits + (issuedAt + expiresAt) + failedAttempts` | 6 位含前导零数字；仅签发响应含明文，库内仅存 HMAC `code_digest`；错 5 次失效 | 老人/劳务 ↔ `3.0` ↔ `D3` |
| **统一履约证据（Evidence）** | `orderId + sourceType + visitId + status + (checkinAt + checkoutAt + actualMinutes + summary + confirmedAt) + 0{ exceptionKind }M + (rating)` | `actualMinutes = floor((checkout - checkin)/60)`；`rating` 为 1–5 整数 | `3.0` → `2.0`/`4.0` |
| **统一只读账单（SettlementDTO）** | `settlementType[ONCE_ORDER\|CONTRACT_PERIOD] + settlementId + refId + elderId + workerId + periodLabel + baseOrQuotedAmount + amount + status[PENDING\|RECORDED\|ADJUSTED]` | 金额 `numeric(10,2)` 非负；`PENDING` 不计入实收；由 M1 聚合后按角色过滤 | `D2`/`D4` → `1.0` → 三端 |
