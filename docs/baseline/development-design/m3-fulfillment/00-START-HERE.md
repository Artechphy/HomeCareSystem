# M3 统一工单与双方履约 · 开发入口

[团队导航](../README.md) · [需求与详细用例](01-requirements.md)

**本组交付目标**　让所有真实上门经过同一套可验证的签到、签退、确认与异常处理。

在 `feat/m3-fulfillment` 开发。当前对齐分支只存评审资料。不挑选劳务、不计算工资。对 M2/M4 先交付 WorkOrderFacade 和 FulfillmentFacade。

## 第一次动手

用 R1/A1 和 C1/P1/V1 两组来源写参数化测试。先实现按键建单与取消，再接服务码与异常页。提供记录读取能力，保证其他两人不依赖工单表。

## 按顺序阅读

1. [需求与详细用例](01-requirements.md)
2. [业务过程与状态](02-business-model.md)
3. [数据模型](03-data-model.md)
4. [后端与接口](04-backend-design.md)
5. [页面与交互](05-frontend-design.md)
6. [测试设计](06-test-design.md)
7. [开发任务](07-development-tasks.md)

## 可直接拿来验证

- [建表](../../../../contracts/shared/development-kit/database/m3_fulfillment/01_schema.sql) · [演示数据](../../../../contracts/shared/development-kit/database/m3_fulfillment/02_seed.sql) · [约束检查](../../../../contracts/shared/development-kit/database/m3_fulfillment/03_verify_constraints.sql)
- [接口包](../../../../contracts/shared/development-kit/README.md) · [HTTP 定义](../../../../contracts/shared/development-kit/openapi/home-care.json) · [客户端](../../../../contracts/shared/development-kit/typescript/client.ts) · [内存替身](../../../../contracts/shared/development-kit/mocks/java/MemoryKit.java)
- [装配步骤](../03-integration-guide.md) · [跨模块顺序](../02-cross-module-flows.md) · [联合验收](../04-acceptance-plan.md)

## 提交前

- [ ] 后端 `com.homecare.m3` 与前端 `m3_fulfillment` 各有一个注册入口。写入仅在本模块，SQL 放入 `database/m3_fulfillment`。
- [ ] 交付任务表中的页面、服务、SQL、独立测试和联调结果，标明 Mock 或真实依赖。
- [ ] 记录 M3-T01 至 M3-T11 的实际结果与失败证据。报告图使用 `m3_fig_` 前缀。
- [ ] 提交前 `bash scripts/check-ownership.sh` 返回 0。
