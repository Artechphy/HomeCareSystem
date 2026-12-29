# T04 平台资料与账目
- 目标：查清 M1 受限上门资料及两轨授权账目缺口，按业务设计接入。
- 依据：[平台](../../docs/business/platform.md)、ADR-002。
- 范围：M1 公共底座和壳，跨模块只读契约先对齐。
- 完成条件：当次有效劳务才查看必要资料；两轨账缺轨明确不可用，严格角色隔离并保留 PENDING/ADJUSTED。
- 验证：Harness check，真实授权/缺轨/同 ID 跨轨隔离检验。
- 进展：Phase 2（`fix/integration-m1-bridges`）已实现受限上门资料（`GET /api/m1/orders/{orderId}/contact`，含 `11009` 与 `Cache-Control: no-store`）及两轨统一只读账单聚合（`GET /api/m1/settlements`，含缺轨 503、跨轨同 ID 与 M2 真实 `createdAt`）；Phase 3（`fix/integration-frontend-closure`）已在劳务工作台接入按需「查看上门资料」弹窗、在老人/劳务端接入统一两轨账单并通过 15 项浏览器闭环实测；成员签认见[成员签认清单](../acceptance/member-signoff.md)与[当前结果](../status.md)。
