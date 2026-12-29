# M3-03 异常登记与平台裁决

- 开始：2026-12-21T22:17:11+08:00 · feat/m3-fulfillment · 起点 64b0927 （起点有工作区改动）
- 分工与计划：成员三负责；本记录对应任务表 M3-03（ExceptionService 与审核页：cases、resolve、transition，及缺勤扫描任务）与测试 M3-T08–T09（并覆盖 T07 的偏差落异常事实）。依赖平台管理员权限、履约凭证完整性；验收条件为同单最多一条未决异常、凭证不完整只能终止且不补造时长。
- 报告位置：实验三 3 8 9
- 需求与设计：用例 F5（平台核实原始证据、填写理由、恢复确认或终止；缺少有效签退不能直接完成）；业务模型 02 的 `EXCEPTION -> PENDING_CONFIRM / TERMINATED` 迁移与「平台不代替老人确认、首版不补造历史时刻」；后端设计 04 的 ExceptionService 规则（同单最多一条未决异常、异常期间禁止普通签到签退、未签到且已过结束时刻由定时扫描登记 ABSENT、TO_CONFIRM 需完整原始履约、TERMINATE 保留已有记录、迟到与超时并存主类优先 OVERTIME）；页面依据 05 的管理端「异常队列 → 证据时间线 → 退回确认/终止」。契约见 contracts/m3-fulfillment/fulfillment-contract.md 第 3.2、3.3 节。
- 环境：同 M3-01（Windows 11、JDK 21.0.13.1+2、Maven 3.9.14、PostgreSQL 16 本地 55432，隔离 schema 导入 M1+M3 脚本）；测试用内存来源/时间锁替身与可控时钟；前端为 Vite 6.4.6 构建的 frontend/modules/m3_fulfillment 插件。

## 过程与取舍

`ExceptionService.report`：校验参与方身份（老人/劳务仅限本人工单、管理员任意），工单处于可登记状态，同单已有未决异常则拒绝（13007，与 `m3_exception` 的部分唯一索引兜底一致）；插入异常事实（kind 为 LATE/ABSENT/MISSED/OVERTIME/INCOMPLETE/DISPUTE 之一，reason 去空白非空）并把工单转 `EXCEPTION`、写审计事件。异常期间普通签到/签退被状态机拒绝。`ExceptionService.sweepAbsent()`：扫描已过约定结束时刻且仍为 `PENDING_VISIT` 的工单，登记 `ABSENT` 异常并转 `EXCEPTION`；由 `M3AbsentSweepJob` 以 `@Scheduled` 周期调用，默认关闭（`homecare.m3.scheduler-enabled=true` 才装配，周期 `homecare.m3.absent-sweep-ms` 默认 60000），避免测试或本地演示时被后台任务改动数据。`ExceptionService.resolve`：仅 `ADMIN` 且具备 `m3:exception:resolve`；锁异常单与工单行，裁决说明 `note` 必填并写审计；选 `TO_CONFIRM` 时必须同时存在签到时刻、签退时刻、实耗分钟与非空服务说明，否则返回 13007；选 `TERMINATE` 时保留已有凭证、状态转 `TERMINATED`，不补造任何历史时刻或时长；裁决四字段（decision、reviewerId、reviewNote、reviewedAt）同时写入。实际记录不可被裁决覆盖：`report` 与 `resolve` 均不改动 `m3_fulfillment_record` 的已发生时刻。

前端管理端（AdminPanel）：KPI 概览（未决异常、异常处理中、待老人确认、已完成）、异常队列表（工单号、类别、事实说明、登记人/时间、裁决状态）、裁决弹窗（打开时并行读取工单与凭证，凭证完整才允许选择「退回待确认」，否则默认并锁定「终止工单」，裁决说明必填）、全部工单筛选栏（状态/服务日期/来源）、详情弹窗（服务内容、凭证、仅追加事件时间线）。老人端与劳务端亦提供「登记异常」弹窗（异常类别 + 事实说明）。

- 实现定位：backend/.../m3/service/ExceptionService.java、service/M3AbsentSweepJob.java、web/M3Controller.java（`POST /api/m3/orders/{orderId}/exceptions`、`GET /api/m3/exceptions`、`POST /api/m3/exceptions/{caseId}/resolve`）、web/CaseView.java、entity/M3ExceptionEntity.java、mapper/ExceptionMapper.java；config/M3Configuration.java 的 `@EnableScheduling`；frontend/modules/m3_fulfillment/FulfillmentView.tsx 中 AdminPanel、ResolveDialog、ReportDialog、DetailDialog。未实现部分：异常队列分页目前一次取 100 条，数据量大时需补分页控件（后端接口已支持 page/pageSize）；跨模块「来源方退单触发取消」由 M2 调用 WorkOrderFacade.cancel 完成，不在本模块页面内。
- 差异说明：`m3_exception` 的「裁决四字段同空或同非空」由表约束保证；`M3Controller` 路由与权限码与 HTTP 清单一致，管理端越权由 `@RequireRole(ADMIN)` 与权限拦截器在进入业务代码前拒绝。

## 验证

### 2026-12-21T22:39:00+08:00 首次
- 场景与版本：feat/m3-fulfillment，HEAD 64b0927 + 工作区改动；真实 PostgreSQL 16 隔离 schema（导入 M1+M3 脚本）；U-ELDER-01、U-WORKER-01、U-ADMIN-01 等演示账号（口令脱敏）；来源与时间锁为内存替身、时钟为 MutableClock。
- 步骤与预期：`mvn -f backend/core/pom.xml test`。预期 t08：老人在待确认时登记异议 → 工单转 EXCEPTION → 管理员核对完整凭证后裁决 TO_CONFIRM → 老人再次确认完成并可评价一次，最终可查异常记录；若凭证不完整选 TO_CONFIRM 应被 13007 拒绝。t09：缺勤扫描登记 ABSENT 后工单进入 EXCEPTION，管理员试图直接确认/退回确认只能终止，终止后凭证中实际分钟与时刻保持为空，不产生假时长。t07：迟到且超时并存时主类为 OVERTIME，reason 同时包含两项偏差。
- 实际与证据：surefire 报告（2026-12-21 22:39）M3FulfillmentIntegrationTest 11 例全部通过，含 t07_lateAndOvertimeRecordedAsFactsThenException、t08_disputeResolvedToConfirmThenElderConfirmsAndRatesOnce、t09_absentSweepOnlyAllowsTerminateWithoutFabricatedMinutes；与 M1 共 21 例 0 失败。
- 结果：通过

### 2026-12-21T22:40:00+08:00 定时调度与页面手工回归
- 场景与版本：`M3AbsentSweepJob` 仅在 `homecare.m3.scheduler-enabled=true` 装配，默认关闭；本次测试通过直接调用 `ExceptionService.sweepAbsent()` 验证扫描逻辑，未在长时运行的应用中等待调度触发；管理端页面仅完成 TypeScript 严格检查与 vite build，未做浏览器点按。
- 步骤与预期：启动应用并设置 `homecare.m3.scheduler-enabled=true`、把 `homecare.m3.absent-sweep-ms` 调小，准备一张已过期未签到的 PENDING_VISIT 工单，预期一个周期内出现 ABSENT 异常；随后以管理员登录在异常队列点按「裁决」完成一次退回确认或终止并截图。
- 实际与证据：未执行；需在应用可启动后补测并补拍 m3_fig_ 前缀截图。
- 结果：未验证

## 交接

- 实际进度：截至 2026-12-21T22:40+08:00，异常登记、缺勤扫描服务方法、平台裁决、前端管理端审核页及对应测试完成；浏览器回归与调度长时验证待补。对下游影响：结算读取方通过 `FulfillmentFacade.evidence / contractEvidence` 获取 `exceptionKinds` 与状态，TERMINATED 工单不得按正常完成结算。
- 结果分析与讨论：同单最多一条未决异常由服务层校验与部分唯一索引双重保证；裁决 TO_CONFIRM 的凭证完整性校验放在服务层，使前端禁用只是提示而非唯一防线。迟到与超时并存时只落一条 OVERTIME 异常并在 reason 保留两项偏差，保证「主类唯一、事实不丢」。未解决：扫描任务在多实例部署时需改为分布式锁或单实例执行，当前未处理。
- 报告素材：第 3 章异常处理流程图（异常登记 / 缺勤扫描 → EXCEPTION → 平台核对证据 → TO_CONFIRM 或 TERMINATED）；第 4 章 F5 详细用例；第 8 章说明「平台不可代替老人确认、不可补造时长」的约束落在状态机与凭证完整性校验两处；第 9 章管理端「异常队列 → 裁决弹窗 → 事件时间线」步骤（截图待补）。事实句：裁决退回待确认要求签到、签退、实耗与说明四项完整，否则 13007；终止保留已有记录且不写入任何虚构时长。