# M2 预约派单与时间窗口 · 开发入口

[团队导航](../README.md) · [需求与详细用例](01-requirements.md)

**本组交付目标**　交付可共享的双人资源锁、临时派单、退单重派与按次结算。

在 `feat/m2-dispatch` 开发。当前对齐分支只存评审资料。M2 是双方时间占用的唯一写手，合同业务也走同一套接口。

## 第一次动手

先独立运行排重用例，再实现 TimeResourceFacade 和 ReservationFacade。用 MemoryKit 的 M1 查询、建单和评价替身独立完成预约，优先交给 M4 真实资源锁。

## 按顺序阅读

1. [需求与详细用例](01-requirements.md)
2. [业务过程与状态](02-business-model.md)
3. [数据模型](03-data-model.md)
4. [后端与接口](04-backend-design.md)
5. [页面与交互](05-frontend-design.md)
6. [测试设计](06-test-design.md)
7. [开发任务](07-development-tasks.md)

## 可直接拿来验证

- [建表](../../../../contracts/shared/development-kit/database/m2_dispatch/01_schema.sql) · [演示数据](../../../../contracts/shared/development-kit/database/m2_dispatch/02_seed.sql) · [约束检查](../../../../contracts/shared/development-kit/database/m2_dispatch/03_verify_constraints.sql)
- [接口包](../../../../contracts/shared/development-kit/README.md) · [HTTP 定义](../../../../contracts/shared/development-kit/openapi/home-care.json) · [客户端](../../../../contracts/shared/development-kit/typescript/client.ts) · [内存替身](../../../../contracts/shared/development-kit/mocks/java/MemoryKit.java)
- [装配步骤](../03-integration-guide.md) · [跨模块顺序](../02-cross-module-flows.md) · [联合验收](../04-acceptance-plan.md)

## 提交前

- [ ] 后端 `com.homecare.m2` 与前端 `m2_dispatch` 各有一个注册入口。写入仅在本模块，SQL 放入 `database/m2_dispatch`。
- [ ] 交付任务表中的页面、服务、SQL、独立测试和联调结果，标明 Mock 或真实依赖。
- [ ] 记录 M2-T01 至 M2-T11 的实际结果与失败证据。报告图使用 `m2_fig_` 前缀。
- [ ] 提交前 `bash scripts/check-ownership.sh` 返回 0。
