# M3-FIX-MERGE 隔离履约测试夹具

- 开始：2026-12-22 · fix/m3-fixture-integration · 7552d9f
- 分工与计划：保留 M3 独立测试注入方式并明确测试替身优先。
- 报告位置：实验三 6 7 8
- 需求与设计：E1/E4/E7，M3 独立履约测试不依赖 M2 测试库。
- 环境：JDK 21、独立 PG16。

## 过程与取舍

M2 接入后旧 M3 测试夹具与生产 Bean 同时注册，11 个测试因上下文启动失败。
- 实现定位：M3FulfillmentIntegrationTest.StubConfig 的 ReservationFacade 与 TimeResourceFacade 标注 @Primary，限定测试范围。

## 验证

### 2026-12-22 复测
- 场景与版本：M1/M2/M3 源码聚合。
- 步骤与预期：clean verify，原测试全部通过。
- 实际与证据：Surefire 共 21 个测试，0 失败、错误、跳过，BUILD SUCCESS。
- 结果：通过

## 交接

- 实际进度：复测通过。
- 结果分析与讨论：测试场景仍用 M3 夹具，真实跨模块调用另测。
- 报告素材：通过构造明确的测试替身保留独立测试覆盖。
