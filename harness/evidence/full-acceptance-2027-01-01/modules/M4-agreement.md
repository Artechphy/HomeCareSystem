# M4 长期合同与薪资模块深度验收报告

- **受测版本**：`94e578055424bc6e9518a143299cf78181942962`（`main`）
- **模块职责**：有限期周期合同提议与全期排程预览、双方确认全期原子锁槽建单、协商变更（`AMEND/PAUSE/RESUME/LEAVE/TERMINATE`）、请假跨改约保留、期满归档与续约、自然月固定月薪核算与异常月人工复核留痕。
- **综合判定**：**部分通过（核心正常/冲突/改约/争议复核扎实，但存在多项跨模块边界与调度缺陷）**（E2/E3/E5/E6 主路径全通过；但实测暴露待确认激活不校验停用/下架、发起方无法撤回提案、停用解约死锁、当日解约遇争议 409 阻塞、月薪批处理写死每月 1 日零点、前端薪资深链 100% 失效）。

---

## 1. 功能覆盖与实测矩阵

| 能力项 | 后端接口 / 实现 | 前端入口 | 实测结论 | 核心实证 |
|---|---|---|---|---|
| 合同提议、预览与跨年/短月 | `POST /api/m4/contracts/preview` & `/contracts` | `M4ContractView`（发起签约 Tab） | **部分通过（HC-023 / HC-026）** | `M4-CROSS-YEAR-EXACT` 验证 `2027-12-20~2028-01-15` 正确展开 4 个周一；但 `M4-IDEMP-DIFF-PAYLOAD` 实测同 `requestId` 改月薪 `1000->9999` 静默返回旧合同未校载荷；`M4-SHORT-MONTH-EXACT` 止日 `2027-02-10` 仍误报 `skippedMonths=['2027-02']`；前端实锤选人依赖「平台演示用户目录」（`screenshots/09b-elder-m4-preview.png`）。 |
| 双签原子排程与拒签 | `POST /api/m4/changes/{id}/decision` (`ActivationService`) | `M4ContractView`（表决确认卡） | **失败（HC-010 / HC-011 / HC-012）** | E2/E3/E7 验证全期锁槽、冲突整批回滚 `14003` 与权限隔离通过；但 **`CE01` 实测服务下架后确认仍 `200` 激活**，**`CE03B` 实测老人停用后劳务同意仍 `200` 激活**，**`M4-INITIATOR-WITHDRAW` 实测发起方无法撤回自己提交的 `PENDING` 提案（`409/14002`）**。 |
| 改约、请假、暂停、恢复与解约 | `POST /contracts/{id}/changes` & `GET /changes/{id}/preview` | `ContractDetail` / `ChangeModal` | **部分通过（HC-010 / HC-013 / HC-023）** | E5 验证重叠挪时差集预检与获批请假跨改约保留通过；但 **`CE02` 实测合同期劳务停用后解约彻底死锁**；**`CE08B` 实测首单处 `EXCEPTION` 时当日生效解约返 `409` 无法取消后续排程**；`CE08A` 未来日变更在默认关调度下不落地；代码核实未来日 `RESUME` 落地若冲突会吞异常形成永久卡死；前端发生项 `pageSize=100` 截断超百次合同。 |
| 到期归档与续约 | `MaintenanceService.runDaily` / `renewedFrom` | 续约入口 | **部分通过（HC-007）** | Maven 单测覆盖到期与续约逻辑；但真实环境 `m4.scheduler-enabled=false` 且无手动到期触发口；`PENDING_CONFIRM` 合同永不过期。 |
| 自然月月薪核算与人工复核 | `GET /m4/settlements` / `POST /close-month` / `POST /review` | `PayrollPanel`（跨页深链失效） | **部分通过（HC-007 / HC-014 / HC-023）** | E2/E5/E6 验证正常月 `2800` 唯一入账、争议未决拒复核（`409/14005`）、裁决后复核 `2600` 留痕与防重通过；但 **`MaintenanceService.java:78` 写死 `dayOfMonth==1`**，1 日零点停机错过永不补跑上月；`assertNoUnresolved` 漏拦截残留 `PENDING_VISIT`；**前端 `UI-M4-PAYROLL-DEEPLINK` 实测所有跳往薪资页的入口 100% 落回「我的合同」Tab**。 |

---

## 2. 跨模块协同与财务口径评价

- **优势**：M4 是四个模块中业务不变量设计最严密的一块——PG16 `btree_gist` 防版本日期重叠、`uk_m4_pending` 防并行冲突变更、`uk_m4_live_day` 防同日重复排程、异常月坚持只记差异不自动扣款并通过 `m4_adjustment` 单次留痕，核心财务原则非常清醒。
- **短板**：对外部模块状态变化（M1 账号停用/服务下架、M3 争议工单与漏扫缺勤、调度器停机错过 1 日零点）的防御耦合不足，导致异常组合下容易出现“卡死”或“绕过校验激活”。

---

## 3. 优先改进建议

1. **P0/P1 修复**：① `ActivationService.decide` 激活前通过 `M1PlatformFacade` 校验双方 `ACTIVE` 与全部服务 `isActive`；② 允许发起方撤回尚未被对方表决的 `PENDING` 变更，并对 `PENDING_CONFIRM` 合同加超时过期；③ `TERMINATE` 仅取消未开始（`PENDING_VISIT`）发生项，不因历史争议单阻塞解约；④ 改写 `MaintenanceService` 扫描所有已结束未结算的自然月（不限 1 日零点），并在 `assertNoUnresolved` 拦截残留 `PENDING_VISIT`；⑤ 修复 `M4ContractView.tsx:135-136` Hook 顺序使 `{ tab: 'payroll' }` 生效；⑥ 合同选人接入 `GET /api/m1/services/{id}/workers` 并为发生项补齐分页。
