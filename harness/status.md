# 项目状态 · 2026-12-29

本地分支 `fix/integration-frontend-closure`（基于已合入 Phase 1 & Phase 2 的 `main`）已完成 Phase 3 前端业务闭环与体验修复：注册真实 M2 插件、接入两轨统一账单与按需受限上门资料、补齐取消/退单/技能/服务编辑与跨模块深链；Phase 3 浏览器闭环（15/15）、T05 三端回归（43/43）、工程检查（Maven 50 项 + Vite 构建）与 E1–E7 全量验收全部通过。成员尚未签认，本分支尚未合入 `main`。

| 场景 | 最近结果 | 影响与跟进 |
|---|---|---|
| E1 临时预约、E2 长期合同 | 通过 | 已覆盖两条履约和结算链路（含 R/F/L 落库、占用时段撤回拦截、按次结算回写 `FINISHED` 及前端预约/取消/受限上门资料闭环） |
| E3 双轨冲突 | 通过 | 已补齐 M2 异常处理优先级、JDBC 保存点与老人/劳务冲突分流，双组并发抢窗均保持一单两锁、零 500，见 [T01](tasks/T01-m4.md) |
| E4 退单重派 | 通过 | 后端修复签到后退单 `409/12007` 与原指派隐私返回，前端劳务工作台与履约页已接入「申请退单 / 退单重派」，见 [T03](tasks/T03-return-acceptance.md) |
| E5 合同改约 | 通过 | 已确认并实现请假跨改约默认保留，同步修复重叠挪时差集预检及改约后月薪活发生项核对 |
| E6 争议处理、E7 权限隔离 | 通过 | 已接入两轨统一账单 `GET /api/m1/settlements`、受限上门资料按需弹窗（关闭清除）、异常仲裁证据前置核查与管理员禁自停用 |

[Phase 3 实测证据](evidence/frontend-closure/README.md)、[Phase 2 实测证据](evidence/m1-bridges/README.md)与[Phase 1 实测证据](evidence/p0-consistency/README.md)记录近期版本与断言。[合并复测](evidence/merge-review/README.md)与[第一轮证据](evidence/round1/README.md)保留修复前对照记录。

[三端首页实测](evidence/three-portals/README.md)与[Phase 3 前端闭环实测](evidence/frontend-closure/README.md)已覆盖三端首页、M2 真实插件、两轨账单、受限上门资料、退单/取消/技能与管理闭环。后续 Phase 4 将补齐 Harness 自动化防线（OpenAPI 覆盖与分支检查）、ADR/成员签认清单及课程报告交付包更新；业务规则与待评审事项见[决策](../docs/decisions/README.md)，任务清单见[任务](tasks/README.md)。

## 历史基线

- [初次迁移](../archive/reports/modules/shared/worklog/20261222-SHARED-MERGE/record.md)、[M2 领域验证](../archive/reports/modules/m2-dispatch/tests/VERIFICATION.md)、[Harness 重构](evidence/refactor-20261222.md)
- [物理统一](evidence/physical-unification/README.md)及[旧报告](../report/README.md)基于 M4 集成前版本，不能用于判断当前模块是否存在。
