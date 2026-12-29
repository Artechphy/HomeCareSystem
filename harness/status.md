# 项目状态 · 2026-12-29

本地合并基线 `e0745ae` 已包含四模块和三端首页。工程检查通过，联合验收仍有两项失败、一项部分通过。成员尚未签认。

| 场景 | 最近结果 | 影响与跟进 |
|---|---|---|
| E1 临时预约、E2 长期合同 | 通过 | 已覆盖两条履约和结算链路 |
| E3 双轨冲突 | 失败 | 并发抢同一时段时未得到预期结果，见 [T01](tasks/T01-m4.md) |
| E4 退单重派 | 失败 | 签到后退单未按约定返回 409/12007，另有无人接替时接口与库状态不一致，见 [T03](tasks/T03-return-acceptance.md) |
| E5 合同改约 | 部分通过 | 已批准的请假日期改约后重新排单，需核对请假保留规则 |
| E6 争议处理、E7 权限隔离 | 通过 | 仅限自动化已列用例，敏感信息回显仍需逐页核查 |

[合并复测](evidence/merge-review/README.md)记录本次版本和断言。[第一轮证据](evidence/round1/README.md)保留详细场景与浏览器验证。

[三端首页实测](evidence/three-portals/README.md)覆盖老人预约、劳务可用时段和管理概览。M2 个人按次账单、受限上门资料、社区筛选仍有缺口。后续工作见[任务](tasks/README.md)，业务规则与待评审事项见[决策](../docs/decisions/README.md)。

## 历史基线

- [初次迁移](../archive/reports/modules/shared/worklog/20261222-SHARED-MERGE/record.md)、[M2 领域验证](../archive/reports/modules/m2-dispatch/tests/VERIFICATION.md)、[Harness 重构](evidence/refactor-20261222.md)
- [物理统一](evidence/physical-unification/README.md)及[旧报告](../report/README.md)基于 M4 集成前版本，不能用于判断当前模块是否存在。
