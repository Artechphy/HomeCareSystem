# M1 平台框架 · 开发入口

[团队导航](../README.md) · [需求与详细用例](01-requirements.md)

**本组交付目标**　把真实的三端入口连接到统一身份、服务和对账查询。

在 `feat/m1-platform` 开发。当前对齐分支只存评审资料。负责 core、shell 和 M1，禁止通过 SQL 修改任何业务模块。

## 第一次动手

先核对 26b07bf 的 M1PlatformFacade、RolePermissionMatrix 与插件注册器，再用两个结算查询替身验证本人过滤，最后切换大厅与工作台的入口。

## 按顺序阅读

1. [需求与详细用例](01-requirements.md)
2. [业务过程与状态](02-business-model.md)
3. [数据模型](03-data-model.md)
4. [后端与接口](04-backend-design.md)
5. [页面与交互](05-frontend-design.md)
6. [测试设计](06-test-design.md)
7. [开发任务](07-development-tasks.md)

## 可直接拿来验证

- [建表](../../../../contracts/shared/development-kit/database/m1_platform/01_schema.sql) · [演示数据](../../../../contracts/shared/development-kit/database/m1_platform/02_seed.sql) · [约束检查](../../../../contracts/shared/development-kit/database/m1_platform/03_verify_constraints.sql)
- [接口包](../../../../contracts/shared/development-kit/README.md) · [HTTP 定义](../../../../contracts/shared/development-kit/openapi/home-care.json) · [客户端](../../../../contracts/shared/development-kit/typescript/client.ts) · [内存替身](../../../../contracts/shared/development-kit/mocks/java/MemoryKit.java)
- [装配步骤](../03-integration-guide.md) · [跨模块顺序](../02-cross-module-flows.md) · [联合验收](../04-acceptance-plan.md)

## 提交前

- [ ] 后端 `com.homecare.m1` 与前端 `m1_platform` 各有一个注册入口。写入仅在本模块，SQL 放入 `database/m1_platform`。
- [ ] 交付任务表中的页面、服务、SQL、独立测试和联调结果，标明 Mock 或真实依赖。
- [ ] 记录 M1-T01 至 M1-T08 的实际结果与失败证据。报告图使用 `m1_fig_` 前缀。
- [ ] 提交前 `bash scripts/check-ownership.sh` 返回 0。
