# M3-01 统一建单、查询与取消

- 开始：2026-12-21T22:17:10+08:00 · feat/m3-fulfillment · 起点 64b0927 （起点干净）
- 分工与计划：成员三（M3 统一工单与双方履约）负责本模块全部交付物；本记录对应任务表 M3-01（OrderCommandService：createAll、find、byOrderId、cancel，按来源幂等建单并初始化四类行），同时覆盖数据库脚本 database/m3_fulfillment/ 的落库与约束自检。依赖 M2/M4 的 ReservationFacade / ContractFacade / TimeResourceFacade（当前无真实 Bean，用内存替身与 fail-closed 兜底）；验收条件为 M3-T01–T03 通过、取消与签到并发至多一个成功、check-ownership 通过。
- 报告位置：实验三 5 8 9
- 需求与设计：用例 F1（M2/M4 来源有效且已双锁 → 校验发生项、建单、初始化履约、写首事件；重放返回原单，内容冲突整批回滚），业务过程 02 的初始状态 `PENDING_VISIT` 与 `CANCELLED` 迁移；实现依据 04-backend-design 写入顺序与 03-data-model 的六张 `m3_*` 表（m3_work_order、m3_work_order_service、m3_fulfillment_record、m3_transition、m3_exception、m3_rating）；契约见 contracts/m3-fulfillment/fulfillment-contract.md 第 2、4、5 节与 shared-contract.md。
- 环境：Windows 11 本地；JDK 21（Temurin 21.0.13.1+2，JAVA_HOME=C:\Users\sunset\tools\jdk21\jdk-21.0.13.1+2）；Maven 3.9.14；PostgreSQL 16 免安装版（127.0.0.1:55432，数据库 home_care，账号 home_care，数据目录独立于本机既有 PG18）；服务端使用 Spring Boot 3 + MyBatis-Plus；测试时钟由 `@Primary MutableClock` 注入，时区 Asia/Shanghai。

## 过程与取舍

在 develop（64b0927）上切出 feat/m3-fulfillment，先用 record.py 建立 M3-01～M3-04 四条记录。数据库脚本 01_schema.sql / 02_seed.sql / 03_verify_constraints.sql 与开发包评审稿保持一致，并在独立库 hc_sqlcheck 按建表 → 种子 → 约束自检顺序用 psql 实际导入验证。

建单实现要点：`OrderCommandService.createAll` 与调用方共用事务；先按幂等键 `sourceType:visitId` 查旧单，命中则比较规范载荷 SHA-256（`PayloadHasher`）摘要，一致返回原单、不一致抛 13009；未命中时依次做来源核对（ReservationFacade.assignment / ContractFacade.occurrence）、时间锁复核（TimeResourceFacade.holds）、M1 参与者/服务/技能校验，再用 `INSERT ... ON CONFLICT (idempotency_key) DO NOTHING` 写入，未插入者重新读取再核摘要；随后写服务名称快照、空履约凭证行与首条 `SYSTEM 建单` 审计。取消仅允许 `PENDING_VISIT -> CANCELLED`，已取消重放幂等成功。

调整与取舍：① `Ids` 生成的带前缀主键最初 33 字符，超出 `varchar(32)`，改为截取 UUID 去横线前 20 位后落库通过；② 对同一预约（RESERVATION）额外检查是否已有另一张未取消工单，命中抛 13009，与部分唯一索引互相兜底；③ `com.homecare.core.contract.visit` 包在 develop 中不存在且 M3 不得改动 backend/core，暂放于 M3 模块源码树并附 PACKAGE-NOTE.txt，合并时由契约对齐保留一份到 core。

- 实现定位：新增 database/m3_fulfillment/（01_schema.sql、02_seed.sql、03_verify_constraints.sql、README.md）；backend/modules/m3_fulfillment/src/main/java/com/homecare/core/contract/visit/{VisitTypes, WorkOrderFacade, FulfillmentFacade, ReservationFacade, ContractFacade, TimeResourceFacade, VisitContactFacade, SettlementQueryProvider}.java；com.homecare.m3.domain.{M3Error, CaseKind, ReviewDecision, Times, Ids, PayloadHasher, ServiceCodeCodec}；entity 6 个、mapper 6 个；service.OrderCommandService（实现 WorkOrderFacade：create/createAll/find/byOrderId/cancel）；config.{M3Configuration, M3UpstreamAutoConfiguration} 与 AutoConfiguration.imports；M3ModuleDescriptor。未实现部分：无（M3-01 范围内功能完整）；M2/M4 真实门面尚不存在，仅以替身和 fail-closed 兜底验证。

## 验证

### 2026-12-21T22:39:00+08:00 首次
- 场景与版本：feat/m3-fulfillment，HEAD 64b0927 + 工作区改动；真实 PostgreSQL 16（127.0.0.1:55432）内为每个测试类创建隔离 schema 并导入 M1+M3 脚本；测试角色 U-ELDER-01、U-WORKER-01、U-ADMIN-01（统一演示口令，已脱敏）；来源与时间锁为内存替身，时钟为可控 MutableClock；无 Mock 替代写入。
- 步骤与预期：设置 `PG_HOST=127.0.0.1 PG_PORT=55432 PG_USER/PG_PASSWORD/PG_DATABASE=home_care` 后执行 `mvn -f backend/core/pom.xml test`。预期：t01 以 A1（RESERVATION）与 V1（CONTRACT）建单各产生唯一工单、服务快照、空凭证行与首事件并返回来源快照；t02 同键重放返回原单、改日期重放报 13009 且批次无残留；t03 伪造来源或缺一侧锁报 13005 且零新增；t10 并发取消与签到至多一个成功。
- 实际与证据：surefire 报告（2026-12-21 22:39）：JwtTokenServiceTest 2 例、M1PlatformIntegrationTest 7 例、M1OfflineWiringTest 1 例、M3FulfillmentIntegrationTest 11 例，合计 21 例，Failures 0、Errors 0、Skipped 0。其中 M3 的 t01_createAllWritesUnifiedOrderSnapshotsAndAudit、t02_idempotentReplayAndContentConflictRollsBackWholeBatch、t03_forgedSourceOrMissingLockRejectedWithoutResidue、t10_ratingUniqueAndConcurrentCancelVersusCheckIn 均通过；日志中 M3UpstreamAutoConfiguration 以 fail-closed 兜底上线且未影响 M1 上下文启动。另在独立库 hc_sqlcheck 以 `psql -X -v ON_ERROR_STOP=1 -f` 依次执行 01/02/03 成功，种子落库 5 工单、10 服务快照、5 凭证、8 审计、1 评价；用 PayloadHasher 复算 O1 的 SHA-256 与种子 payload_hash 前缀 58e601ff 一致。
- 结果：通过

### 2026-12-21T22:39:00+08:00 接口层复核
- 场景与版本：同一次构建与工作区；对照源码复核 04-backend-design 的 HTTP 清单、错误码 13001–13009 与 shared-contract 信封约定；未启动完整 Web 服务发真实 HTTP 请求。
- 步骤与预期：逐项核对 OrderCommandService 与 m3_work_order 等表列名/约束、部分唯一索引与事务边界是否与 SQL 一致。
- 实际与证据：六张表字段与实体一一对应；`m3_work_order` 的幂等键唯一、`(source_type, visit_id)` 唯一、同一预约未取消唯一、服务码仅待上门阶段存在；建单、快照、凭证、首事件在同一 `@Transactional` 内；拒绝路径在写入前抛出 13005/13009，t03 断言新增行数为 0。
- 结果：通过

## 交接

- 实际进度：截至 2026-12-21T22:40+08:00，M3-01 完成（数据库脚本、统一建单/查询/取消、对应测试）；较计划无阻塞，剩余 M3-02～04 已在本分支继续完成并各留记录。下游影响：M2/M4 可通过 `WorkOrderFacade.createAll/create/cancel/find/byOrderId` 接入；未合入 develop 前契约包位置见 PACKAGE-NOTE.txt。
- 结果分析与讨论：遇到并解决两个偏差：主键长度超 varchar(32) 导致插入失败（截取 UUID 20 位解决）；幂等键并发插入触发 `ON CONFLICT DO NOTHING` 返回 0 行后需重读并核对摘要，已按设计实现。未验证范围：与 M2/M4 真实 Bean 的跨模块联调、多实例并发下的幂等竞争压测；在 12 月 30 日前真实依赖合入后需按验收表 E1、E2、E3 复测。
- 报告素材：可写入项目第 5 章（数据建模）六张 m3 表的主外键、可空与部分唯一约束；第 8 章（架构）“统一工单以幂等键 + 载荷摘要实现来源无关的防重建单，并以 fail-closed 兜底避免上游未接入时伪造成功”；第 9 章（实现）建单时序：查幂等键 → 核来源 → 核时间锁 → 校验参与者与技能 → 冲突插入 → 快照/凭证/首事件。事实句：双来源（临时预约 A1 与合同发生项 V1）建单后均生成唯一履约行与首条审计，重复建单在同载荷下返回原单、异载荷返回 13009 且整批回滚。