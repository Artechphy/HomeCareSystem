# 项目状态 · 2026-12-29

本地分支 `fix/integration-m1-bridges`（基于已合入 Phase 1 的 `main`）已完成 Phase 2 跨模块读桥接（受限上门资料与两轨统一账单），OpenAPI 59/59 全覆盖，工程检查（Maven 50 项）与 E1–E7 全量验收全部通过。成员尚未签认，本分支尚未合入 `main`。

| 场景 | 最近结果 | 影响与跟进 |
|---|---|---|
| E1 临时预约、E2 长期合同 | 通过 | 已覆盖两条履约和结算链路（含 R/F/L 落库、占用时段撤回拦截、按次结算回写 `FINISHED` 及受限上门资料 `no-store` 实测） |
| E3 双轨冲突 | 通过 | 已补齐 M2 异常处理优先级、JDBC 保存点与老人/劳务冲突分流，双组并发抢窗均保持一单两锁、零 500，见 [T01](tasks/T01-m4.md) |
| E4 退单重派 | 通过 | 已修复签到后退单 `409/12007`、退单响应仅返回原 `RETURNED` 指派（保护新劳务隐私）与真实退单原因落库，见 [T03](tasks/T03-return-acceptance.md) |
| E5 合同改约 | 通过 | 已确认并实现请假跨改约默认保留，同步修复重叠挪时差集预检及改约后月薪活发生项核对 |
| E6 争议处理、E7 权限隔离 | 通过 | 已补齐两轨统一账单 `GET /api/m1/settlements` 与受限上门资料跨角色/跨账号隔离实测；前端三端页面闭环待 Phase 3 |

[Phase 2 实测证据](evidence/m1-bridges/README.md)与[Phase 1 实测证据](evidence/p0-consistency/README.md)记录近期版本与断言。[合并复测](evidence/merge-review/README.md)与[第一轮证据](evidence/round1/README.md)保留修复前对照记录。

[三端首页实测](evidence/three-portals/README.md)覆盖老人预约、劳务可用时段和管理概览。后端两轨账单与受限上门资料已就绪，前端 M2 真实插件、取消/退单/技能界面及社区筛选维度待 Phase 3 接入。后续工作见[任务](tasks/README.md)，业务规则与待评审事项见[决策](../docs/decisions/README.md)。

## 历史基线

- [初次迁移](../archive/reports/modules/shared/worklog/20261222-SHARED-MERGE/record.md)、[M2 领域验证](../archive/reports/modules/m2-dispatch/tests/VERIFICATION.md)、[Harness 重构](evidence/refactor-20261222.md)
- [物理统一](evidence/physical-unification/README.md)及[旧报告](../report/README.md)基于 M4 集成前版本，不能用于判断当前模块是否存在。
