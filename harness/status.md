# 项目状态 · 2027-01-01

主干 `main`（`94e5780`）已完成 T06 全项目独立验收与上线准备度分析（见 [T06 全项目验收报告](evidence/full-acceptance-2027-01-01/README.md)），并已基于该基线派生短期集成修复分支 `fix/integration-phase-a-fixes` 完成 Phase A（课程答辩止血包）代码、前端与 E2E 脚本修复（`HC-002`/`004`/`005`/`006`/`014`/`020`/`022`/`025`）；对应文档治理与独立实验报告补齐位于 `contract/align-phase-a-docs`。修复后 `./harness/run verify all`（E1–E7 7/7）、`HC_BROWSER=1` E1/E6 浏览器联动、`frontend_closure_verify.py`（15/15）与 `roles.py` 均全绿通过（见 [Phase A 复验实测](evidence/phase-a-fixes/README.md)）。四模块成员独立验收与 ADR 定稿仍待本人签认（见[成员签认清单](acceptance/member-signoff.md)）。

| 场景 | 最近结果 | 影响与跟进 |
|---|---|---|
| E1 临时预约、E2 长期合同 | 通过 | 已覆盖两条履约和结算链路（含 R/F/L 落库、占用时段撤回拦截、按次结算回写 `FINISHED` 及前端预约/取消/受限上门资料闭环） |
| E3 双轨冲突 | 通过 | 已补齐 M2 异常处理优先级、JDBC 保存点与老人/劳务冲突分流，双组并发抢窗均保持一单两锁、零 500，见 [T01](tasks/T01-m4.md) |
| E4 退单重派 | 通过 | 后端修复签到后退单 `409/12007` 与原指派隐私返回，前端劳务工作台与履约页已接入「申请退单 / 退单重派」，见 [T03](tasks/T03-return-acceptance.md) |
| E5 合同改约 | 通过 | 已确认并实现请假跨改约默认保留，同步修复重叠挪时差集预检及改约后月薪活发生项核对 |
| E6 争议处理、E7 权限隔离 | 通过 | 已接入两轨统一账单 `GET /api/m1/settlements`、受限上门资料按需弹窗（关闭清除）、异常仲裁证据前置核查与管理员禁自停用 |

近期实测证据：[Phase 4 治理与报告校准](evidence/phase4-align/README.md) · [Phase 3 前端闭环](evidence/frontend-closure/README.md) · [Phase 2 M1 只读桥接](evidence/m1-bridges/README.md) · [Phase 1 一致性修复](evidence/p0-consistency/README.md) · [三端首页（T05）](evidence/three-portals/README.md)。[合并复测](evidence/merge-review/README.md)与[第一轮证据](evidence/round1/README.md)保留修复前对照记录。

课程报告九章正文与图表总账已完成四模块版本校准（见[课程报告索引](../report/README.md)与[改稿清单](../report/gap-and-consistency.md)）。剩余人工事项为四模块成员本人签认及 `ADR-001`（`3.2.5` 微调）/`ADR-003`–`006` 评审定稿，见[决策索引](../docs/decisions/README.md)与[成员签认清单](acceptance/member-signoff.md)。

## 历史基线

- [初次迁移](../archive/reports/modules/shared/worklog/20261222-SHARED-MERGE/record.md)、[M2 领域验证](../archive/reports/modules/m2-dispatch/tests/VERIFICATION.md)、[Harness 重构](evidence/refactor-20261222.md)
- [物理统一](evidence/physical-unification/README.md)及[旧偏差清单](../archive/reports/20261222/gap-and-consistency.md)保留为集成前对照记录。
