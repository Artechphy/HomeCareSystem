# 项目状态 · 2026-12-29

主干 `main`（提交 `002bbc2`，已同步 `origin/main`）已合入 Phase 1–3 全部前后端实现与修复；当前分支 `contract/align-verify-and-report` 已完成 Phase 4（Harness 检验补强、ADR 评审索引与四成员签认清单、九章课程报告校准及 `report/dist/` 三件套重生）。增强后的 `./harness/run check`（含 OpenAPI 59/59 自动覆盖与真实分支所有权校验）与 `./harness/run verify all`（E1–E7 7/7）全部通过；四模块成员独立验收与 ADR 定稿仍待本人签认（见[成员签认清单](acceptance/member-signoff.md)）。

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
