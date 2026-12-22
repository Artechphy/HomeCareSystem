# M2-01 共享时间资源锁与日历（本轮含 M2-01~04 领域实现）

- 开始：2026-12-12T17:48:53+08:00 · feat/m2-dispatch · 起点 77a37a6 （起点干净）
- 分工与计划：成员二 M2 派单与时间窗口；本轮由 AI Agent 在 feat/m2-dispatch 分支实现 M2-01~04 领域逻辑并用契约替身独立验证。里程碑 M3（12/23–01/01），依赖 M1 平台契约与 M3 工单契约（本轮用 development-kit 的 MemoryKit 替身）。验收条件：T01–T11 全绿。
- 报告位置：实验三 5 6 7
- 需求与设计：用例 D1–D6（m2-dispatch/01-requirements）；时间资源 ADR-003、派单算法 ADR-005、结算归属 ADR-002；数据模型见 m2-dispatch/03-data-model 与 contracts/shared/development-kit/database/m2_dispatch/01_schema.sql（已接受契约）。
- 环境：Windows 11；JDK 25.0.1（javac --release 21）；Python 3.13.12；Git 2.55。数据/时钟：Asia/Shanghai，替身默认 2027-01-04，R1=2026-12-07 组合服务。未使用 Docker/psql/Maven（本机不可用），故本轮为契约替身级验证，非实库、非真实浏览器。

## 过程与取舍

本轮起点是 ZIP 归档导入的设计基线：backend/core 与 frontend/shell 仅含 .gitkeep（M1 骨架未就绪），contracts/shared/development-kit 提供契约接口、MemoryKit 替身与 Smoke 基线。因分支手册禁止 M2 写入 backend/core，采用"领域逻辑纯 Java 实现 + 替身独立验证"路线：仅在 backend/modules/m2_dispatch、tests/m2_dispatch、database/m2_dispatch、docs/report/m2-dispatch 内写入。先以 JDK25 --release 21 编译运行 development-kit 的 Smoke 基线（PASS），确认契约地基可用，再实现领域类。ZIP 无 .git，故新建 develop 基线分支并切 feat/m2-dispatch；首轮因中文提交信息导致 commit 未落地、分支 ref 悬空，已重建仓库修正。

验证中据失败证据作两处修正：T03 初次用 9:00–10:59 作基准导致"10:59 相接"被误判为冲突，改为 9:00–11:00 基准后符合 ADR-003（10:59 重叠拒绝、11:00 相接可锁）；T07 退单重派仅释放本地锁，M3 替身仍持老人旧锁导致重派 12003，增加 releaseSink 同步释放替身锁后通过。T09 原用无异常履约直接入账 RECORDED，无法复核改额，改为带 LATE 异常走 PENDING 再复核，符合"异常改额"场景。

- 实现定位：新增 com.homecare.m2.domain（Ids、M2Exception、SlotRecord、Availability、ReservationRecord）与 com.homecare.m2.service（TimeResourceService 实现 TimeResourceFacade，CandidateRanker、QuoteService、DispatchService、OnceBillingService）。核心规则：双方各锁一行、ownerId+时间排他、[start,end)、已释放 key 不复活（ADR-003）；score=50R+30F+20L 且同分按负载与 workerId 确定性排序（ADR-005）；按次 Σ(分钟×时薪)/60 HALF_UP，异常 PENDING 复核（ADR-002）。未实现：HTTP Controller、三端页面、MyBatis Mapper 与真实 PG16 排他约束（待 M1 core 骨架与上游合入后接入）；当前为领域层与替身验证。

## 验证

### 2026-12-12T18:20:00+08:00 首次（契约替身级）
- 场景与版本：M2-T01~T11；feat/m2-dispatch 工作区（含新增领域类与 tests/m2_dispatch/M2Verification.java，无提交）；角色 老人 E=U-ELDER-01、劳务 W1~W3、管理员 U-ADMIN-01；MemoryKit 替身（M1 查询/建单/履约/评价），非实库非浏览器。
- 步骤与预期：以 JDK25 javac --release 21 编译契约接口+reference+MemoryKit+M2 源码+M2Verification，java -ea 运行；预期 T01 报价 86.67 仅 W1 入选、T02 NO_CANDIDATE 无锁无单、T03 边界相接、T04 并发冲突、T05 跨来源冲突、T06 时长校验 12001、T07 退单重派换新劳务、T08 幂等 12006、T09 唯一结算与改额、T10 硬过滤、T11 撤回被占时段拒绝。
- 实际与证据：编译 EXIT=0；运行 EXIT=0，25 项断言全 PASS（PASS=25 FAIL=0）。T01 报价 86.67、入选 U-WORKER-01；T07 重派至 U-WORKER-02 且新指派键；T09 异常入 PENDING、原报价 45.00、复核改额 40 且依据"服务缩水"、二次改额 12007。运行日志见 tests/m2_dispatch/VERIFICATION.md（UTF-8 整理版）。
- 结果：通过

## 交接

- 实际进度：截至 2026-12-12 18:20，M2-01~04 领域逻辑完成并替身级验证全绿；database/m2_dispatch 已放入 schema/seed/verify。HTTP 层、前端、真实数据库校验、与 M1/M3 真实接口联调未做（上游骨架未就绪，非本轮阻塞）。计划偏差：关键路径 M2 契约应 12/22 冻结、12/30 真实锁接口合入 develop；本轮提前实现领域逻辑可支撑按时交付。
- 结果分析与讨论：失败—修正两处（T03 基准窗口、T07 替身锁同步）均已复测通过；未做任何越界写入（未改 backend/core、contracts/shared、他人模块）。下一轮待 M1 core 骨架与 M3 建单接口合入 develop 后，为 Service 挂 Spring 注解与 MyBatis Mapper，用 PG16 排他约束替换内存锁，并跑 postgres.sh 与真实 E2E。
- 报告素材：可用于"系统实现—派单与时间窗口"小节的实测句：在契约替身环境下，M2 预约派单模块 T01–T11 共 25 项断言全部通过，覆盖组合报价 86.67 元、边界相邻时段（10:59 冲突、11:00 可锁）、并发占用互斥、退单重派换人、幂等提交（12006）、按次结算异常复核（改额 40 元留依据）与合同/临时跨来源冲突拦截。图表候选：m2_fig_dispatch_sequence（派单时序）、m2_fig_slot_exclusion（时间排他示意）——本轮未生成图源。
