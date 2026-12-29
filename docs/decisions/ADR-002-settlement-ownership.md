> 历史 ADR 中的工程路径沿用决策当时的记录。现行公共读取接口位于 `com.homecare.contract`，见 [架构](../architecture.md)。

# ADR-002：结算记录的物理表归属与统一只读聚合规范

- **状态**：已冻结（Accepted）
- **决策日期**：2026-12-10
- **牵头 / 确认**：成员一（M1）协调，成员二（M2）与成员四（M4）按写入边界执行
- **关联文档**：[跨模块数据对齐契约](../contracts/platform/data-model-alignment.md) · [公共契约](../contracts/shared/shared-contract.md) · [第 5 章数据建模](../../archive/reports/modules/m1-platform/03-data-modeling.md)

---

## 1. 背景

系统同时存在两类结算事实：
1. **临时预约按次报酬**：来源为 M2 临时预约派单 + M3 统一工单完成凭证；
2. **长期合同周期薪资**：来源为 M4 有效合同约定 + 结算周期内 M3 履约与异常凭证。

若由 M2 与 M4 共同写入同一张物理表 `settlement`，会导致多分支 DDL 冲突、唯一约束相互干扰以及“同一事实双维护者”问题。

---

## 2. 决策结论

采用 **物理分表写入隔离 + 共享只读 DTO 统一聚合**：

1. **写入隔离（单写手原则）**：
   - **M2（`feat/m2-dispatch`）** 独占维护 `m2_once_settlement` 表（定义于 `backend/src/main/resources/db/dispatch/`），以 `order_id` 唯一键保证同一临时工单仅生成 1 条按次结算记录。
   - **M4（`feat/m4-contract`）** 独占维护 `m4_period_settlement` 表（定义于 `backend/src/main/resources/db/agreement/`），以 `(contract_id, period_start, period_end)` 唯一键保证同一合同在同一结算期仅生成 1 条周期薪资记录。
   - M1 与 M3 **不直接写入**任何结算物理表。
2. **展示与对账统一（共享只读契约）**：
   - 公共契约 [docs/contracts/shared/shared-contract.md](../contracts/shared/shared-contract.md) 定义统一只读 `SettlementRecordDTO`，通过 `settlementType`（`ONCE_ORDER` / `CONTRACT_PERIOD`）与 `(settlementType, settlementId)` 复合键区分来源。
   - 后端由 `backend/core` 或共享读服务通过只读接口聚合 M2/M4 返回的 `SettlementRecordDTO` 列表，按角色隔离返回：
     - `ELDER`：仅本人消费视图；
     - `WORKER`：仅本人收入视图；
     - `ADMIN`：全局只读对账视图。
3. **可选数据库汇总视图（M4 总装阶段）**：
   - 若 M4 课程报告或 SQL 验收需要数据库层统一查询，可在 `release/m4-delivery` 汇总脚本中追加只读视图 `v_shared_settlement_summary`（`UNION ALL`），不影响 M2/M4 各自建表与独立迁移。

---

## 3. 后果与验证要点

- **零冲突**：M2 与 M4 在各自目录与分支独立演进按次/周期计费规则，不触碰对方表结构。
- **幂等防重**：两张物理表各自持有精确业务唯一键，重复触发结算任务产生 0 条冗余记录。
- **跨轨对账一致**：前端三端结算列表统一消费 `SettlementRecordDTO`，无需为两类结算编写割裂展示组件。
