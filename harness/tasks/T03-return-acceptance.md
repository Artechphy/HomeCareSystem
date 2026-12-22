# T03 退单重派独立验收
- 目标：核查旧指派退单后释放两条锁、新键、唯一有效工单以及旧码拒绝。
- 依据：[E4](../acceptance/E4.md)、[派单](../../docs/business/dispatch.md)、[履约](../../docs/business/fulfillment.md)。
- 范围：只读受测源码和独立验收库；验收者不修改业务实现。
- 完成条件：真实 HTTP 和 PG16 实测，按 E4 断言，另列已签到/并发及无候选未覆盖项。
- 验证：`./harness/run verify E4`，输出证据；回查 DispatchService、M3 OrderCommandService。
- 实际结果：主干迁移时 E4 自动化通过；成员独立验收未签认。
- 遗留：真实并发与 M2 UI 待验。
