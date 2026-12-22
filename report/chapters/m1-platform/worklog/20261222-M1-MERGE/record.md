# M1-MERGE 公共契约集成

- 开始：2026-12-22 · fix/m1-visit-contracts · 64b0927
- 分工与计划：将公共 Visit 接口唯一装配到 core，核对 M2、M3 原始实现并验证 M1。
- 报告位置：实验三 5 6 7 8
- 需求与设计：E1、E4、E7；共享开发包及 02-cross-module-flows.md。
- 环境：macOS ARM64、JDK 21、Maven、独立 Docker PG16 库。

## 过程与取舍

逐文件比较共享开发包、M2 1f31170 和 M3 b159fc5 的八个接口，归一换行及行尾空白后全部一致。
- 实现定位：backend/core/src/main/java/com/homecare/core/contract/visit。

## 验证

### 2026-12-22 首次
- 场景与版本：M1 公共接口与现有测试。
- 步骤与预期：mvn -f backend/core/pom.xml clean verify。
- 实际与证据：首轮 Maven 因 JAVA_HOME 配置错误未启动。
- 结果：失败

### 2026-12-22 复测
- 场景与版本：相同源码，独立 PG16。
- 步骤与预期：设置 JDK 21 的 JAVA_HOME 后执行 clean verify。
- 实际与证据：10 个测试，0 失败、0 错误、0 跳过，BUILD SUCCESS。
- 结果：通过

## 交接

- 实际进度：接口核对与构建通过。
- 结果分析与讨论：M3 临时代码副本需在 M3 阶段移除。
- 报告素材：共享接口由公共底座统一维护。
