# M4-ALL 长期合同与周期薪资模块实现

- 开始：2026-12-22T17:17:36+08:00 · feat/m4-contract · 起点 9fc20cf （起点干净）
- 分工与计划：成员四负责 M4（长期合同与周期薪资）；本记录覆盖开发任务 M4-01–M4-05（AgreementService 与条款页、ScheduleExpander 与预览、ActivationService、ChangeService 与日历、PayrollService 与复核）和测试 M4-T01–M4-T11，并包含 backend/modules/m4_contract、frontend/modules/m4_contract、database/m4_contract、contracts/m4-contract/contract-payroll.md 与 docs/report/m4-contract 证据。计划顺序：条款模型与校验 → 日历展开与预览 → 签约激活与冲突回滚 → 变更、到期与续约 → 月末核算、复核与查询提供方 → 前端插件 → 实库集成与浏览器联调。依赖 M1 用户/服务、M2 时间资源占用与释放、M3 工单与履约门面；验收条件为 M4-T01–T11 实库通过、前端严格类型检查与生产构建通过、真实浏览器走通“签约—表决—生效—月结反馈”。
- 报告位置：实验三 实验四 5 6 8 9
- 需求与设计：用例取自 docs/baseline/development-design/m4-contract/06-test-design.md：M4-T01 双签并重放、T02 月 31 日跨 2027-02 跳过、T03 末日冲突整批回滚、T04 建单第二项失败回滚、T05 条款变更冲突保留旧版与旧单、T06 暂停恢复只重排未来、T07 请假、解除、到期与续约、T08 正常月与重复核薪唯一、T09 缺勤、部分月或争议待核、T10 管理员复核 2600 与调整留痕、T11 伪造确认人或旧版本零写入。模型落在 database/m4_contract/01_schema.sql 的 9 张 m4_ 表（service_contract、recurring_plan、recurring_plan_weekday、contract_service、change、confirmation、occurrence、period_settlement、adjustment）；接口与规则见 [contract-payroll.md](../../../../../../docs/contracts/agreement/contract-payroll.md) 与 [database/m4_contract/README.md](../../../../../../backend/src/main/resources/db/agreement/README.md)（12 条 /api/m4 接口、错误码 14001–14005、状态机、Java 门面与 CONTRACT_PERIOD 结算查询提供方、表约束与配置），为本次交付基线，非提案。
- 环境：Windows 11 本机；JDK 21（tools/jdk-21.0.2）、Maven 3.9.9、PostgreSQL 16.10（tools/pg16，127.0.0.1:5432，角色/库 home_care）；Node、Vite 6.4.6、TypeScript 5.8.3、React 19；浏览器联调为 playwright-core 1.66.1 驱动本机 Edge 无头。集成测试在 PostgreSQL 隔离 schema 中通过 JDBC 导入 M1–M4 脚本并装配真实 M1/M2/M3 Bean（无 Mock 替身），时间由可控 Clock 注入并固定在 Asia/Shanghai；演示联调写入 public schema（仓内演示账号，口令脱敏，数据为合成）。

## 过程与取舍

后端按契约拆成 AgreementService（签约与变更提议、表决、视图装配）、ScheduleExpander（纯函数日历展开）、ActivationService（批准后的展开、占用、建单与生命周期落地）、ChangeService（变更提议校验与生效日规则）、PayrollService（月末核算、复核、可见性）、MaintenanceService（每日补齐）与 M4ContractFacade（对 M2/M3 暴露 occurrence/contract）。写操作在单事务内完成：校验角色、参与方、状态、条款版本与 requestId 幂等 → 展开或取消发生项 → 调用 M2 占用时间槽并调用 M3 批量建单回填 order_id → 更新状态与写审计；任一项冲突由领域异常 14003 携带 data.conflicts 触发整批回滚。

日历与校验取舍：周规则按 ISO 周几（1–7，去重排序），月规则按 1–31 日；条款版本生效区间取半开 [effectiveFrom, effectiveTo)，合同期两端含；月规则遇短月（2 月无 30/31 日）整月跳过且不挪到月末，窗口内零次上门时预览给出提示而非报错；occurrence.visitId 由计划与日期稳定生成，重放不新增；TermsValidator 的 14004 规则覆盖周期与周几/月日互斥、窗口起止时刻合法（开始早于结束且结束不晚于 23:59）、项目分钟数之和等于窗口分钟数、服务不重复、月薪非负且至多两位小数。

签约与生命周期：签约需老人与劳务各投一票，管理员不代投；第二票批准时一次性展开全部发生项、占用时间槽并建单；重放同一 requestId 或重复表决不产生第二份数据（T01、T11）。AMEND 生成新计划版本，冲突时旧版本、旧工单与旧锁全部保留（T05）。PAUSE、RESUME、LEAVE、TERMINATE 只作用于未来未完成发生项并取消对应未来工单、释放时间槽，历史完成记录保留（T06、T07）。批准时若生效日晚于当天，PAUSE、RESUME、TERMINATE 仅置 ACCEPTED，由每日维护在生效日落地；落地时写一条 actor_id='SYSTEM' 的确认行作内部标记，对外 votes 过滤该行，避免污染双方票数。到期由 expireDue 将合同置 EXPIRED；续约另建合同（新 ID），renewedFrom 指向原合同且起始日晚于原结束日。

月末核算与复核：close-month 按自然月对照每个发生项与 M3 履约凭证计算差异，类别含 PARTIAL_MONTH、TERMS_CHANGED、PAUSE、RESUME、LEAVE、TERMINATION、EVIDENCE_MISSING、ABSENT、UNSETTLED、EXCEPTION、TERMINATED、ORDER_CANCELLED、NO_OCCURRENCE；无差异直接 RECORDED，否则 PENDING 并列差异，金额固定为 baseAmount 不自动扣减；周期未结束、不在合同期或状态不符返回 14005，重复核算（含补跑）不产生第二张账单。review 仅 ADMIN、仅 PENDING，期间存在 IN_SERVICE、PENDING_CONFIRM 或 EXCEPTION 凭证时拒绝 14005，每张只允许一次并写入 m4_adjustment（原额、新额、理由、操作人）；金额等于 baseAmount 记 RECORDED，否则记 ADJUSTED。SettlementQueryProvider 以 type()=CONTRACT_PERIOD 与其他模块区分：ADMIN 全量，其余角色仅 elder_id 或 worker_id 等于本人；PENDING 账单按待核金额不计收入展示。M4MaintenanceJob 仅在 homecare.m4.scheduler-enabled=true 时装配，默认关闭，避免干扰测试与联调，测试中按需显式调用维护入口。

前端以 import.meta.glob 自动发现 plugin.tsx，mode=LIVE：页签“我的合同 / 发起签约 / 周期薪资”。TermsEditor 与后端 14004 逐条对齐并即时提示；ConsentCard 展示 1/2 票进度，PENDING 时预览排期，同意与拒绝都需二次确认，14003 冲突时保留提议并列出冲突日，409 或 14002 提示重读；ContractDetail 展示周期日历（含工单号并可跳转履约视图）与变更记录，管理员只读（无发起签约或变更入口）；PayrollList 与 PayrollReview 实现月末核算、状态筛选、差异与调整展示、复核弹窗及“只允许一次、金额相同记已入账”的提示。壳 ctx.notify 是需手动关闭的常驻 dialog，会拦截后续点击，无头脚本里显式点“我知道了”。

- 实现定位：后端 backend/modules/m4_contract/src/main/java/com/homecare/m4/（domain：ScheduleExpander、PlanTerms、Money、Ids、Times、M4Exception、M4Error；entity：9 张表；mapper：ContractMapper、PlanMapper、PlanWeekdayMapper、ContractServiceMapper、ChangeMapper、ConfirmationMapper、OccurrenceMapper、SettlementMapper、AdjustmentMapper；service：AgreementService、ChangeService、ActivationService、PayrollService、MaintenanceService、M4ContractFacade、M4ViewAssembler、M4Access、TermsValidator、M4MaintenanceJob；web：M4Controller、M4Requests、M4Views、M4ExceptionHandler；config/M4Configuration.java；M4ModuleDescriptor.java），HTTP 前缀 /api/m4（preview、propose、contracts、contracts/{id}、occurrences、changes、changes/propose、changes/preview、changes/{id}/decide、settlements、settlements/close-month、settlements/{id}/review）。SQL 在 database/m4_contract/（01_schema.sql、02_seed.sql、03_verify_constraints.sql、README.md）。前端在 frontend/modules/m4_contract/（plugin.tsx、m4Api.ts、M4ContractView.tsx、TermsEditor.tsx、ScheduleSummary.tsx、ConsentCard.tsx、ChangeEditor.tsx、ContractDetail.tsx、PayrollList.tsx、PayrollReview.tsx）。测试在 backend/modules/m4_contract/src/test/java/com/homecare/m4/（M4ContractIntegrationTest、domain/ScheduleExpanderTest、service/TermsValidatorTest）。未实现部分：M4 不承担工单履约与评价（由 M3 提供凭证），不做工资发放或一键结算导出；每日维护默认关闭，部署时须显式开启。

## 验证

### 2026-12-22T17:52:00+08:00 首次实库集成测试（M4-T01–T11）
- 场景与版本：feat/m4-contract 工作区（HEAD 9fc20cf）；真实 PostgreSQL 16.10 隔离 schema，真实 M1/M2/M3 Bean + MockMvc + 可控 Clock，演示账号 U-ELDER-01、U-WORKER-01、U-ADMIN-01（口令脱敏）。命令：`mvn -B -ntp -f backend/core/pom.xml test -Dtest=M4ContractIntegrationTest`（JAVA_HOME=tools/jdk-21.0.2）。
- 步骤与预期：运行 M4-T01–T11，预期 11 例全过：T01 双签得 4 发生项、8 条占用、4 张工单且重放不增；T02 月 31 日跨 2027-02 整月跳过；T03 冲突 14003、零新增且合同不生效；T04 建单第二项失败整批回滚、发起人已确认；T05 条款变更冲突保留旧版与旧单；T06 暂停恢复只重排未来且历史可查；T07 请假、解除、到期、续约换 ID；T08 唯一 RECORDED 2800；T09 PENDING 2800 并列出差异；T10 复核 2600 一条调整且非管理员被拒；T11 伪造确认人或旧版本零写入。
- 实际与证据：3 例失败：T06 期待 PAUSED 实得 ACTIVE（05-12 批准的 RESUME 生效日 05-17 却被立即执行）；T08、T10 的中文断言因 MockMvc 响应未声明字符集按默认编码解码而乱码。另有 TermsValidator 单测暴露 LocalTime.MAX.plusSeconds(1) 回绕 00:00 导致白天窗口全被 14004 拒绝。原始失败日志 [mvn-integration-attempt1-failures.txt](../../evidence/mvn-integration-attempt1-failures.txt)。
- 结果：失败

### 2026-12-22T17:55:00+08:00 修复后实库集成测试（M4-T01–T11）
- 场景与版本：同上；改动三点：ActivationService.executeApproved 的 RESUME 在生效日晚于当天时只置 ACCEPTED、由维护任务到期落地；TermsValidator 窗口校验改为 end 晚于 23:59 判非法；测试改 getContentAsString(StandardCharsets.UTF_8) 并修正 skippedMonths 与 bill.baseAmount 缺失断言写法。
- 步骤与预期：重跑 M4ContractIntegrationTest 11 例，预期全部通过且无新增失败。
- 实际与证据：Tests run: 11, Failures: 0, Errors: 0, Skipped: 0，BUILD SUCCESS；[mvn-integration-pass.txt](../../evidence/mvn-integration-pass.txt)。
- 结果：通过

### 2026-12-22T17:56:00+08:00 全量 M4 套件首次运行（环境错误）
- 场景与版本：同上；命令 `mvn -B -ntp -f backend/core/pom.xml test`，预期 ScheduleExpanderTest 8、M4ContractIntegrationTest 11、TermsValidatorTest 8 共 27 例通过。
- 步骤与预期：预期 27 例全过并 BUILD SUCCESS。
- 实际与证据：11 个 Error，根因是多个测试夹具并发执行 `CREATE EXTENSION IF NOT EXISTS btree_gist` 触发 PostgreSQL duplicate key，非业务断言失败；未改业务代码直接重跑。原始日志 [mvn-m4-tests-attempt1-env-error.txt](../../evidence/mvn-m4-tests-attempt1-env-error.txt)。
- 结果：失败

### 2026-12-22T17:58:00+08:00 全量 M4 套件复跑与单测单跑
- 场景与版本：同上；全量 `mvn -B -ntp -f backend/core/pom.xml test`，单测单跑 `mvn -B -ntp -f backend/core/pom.xml test -Dtest=ScheduleExpanderTest,TermsValidatorTest`。
- 步骤与预期：预期全量 27/27、单测 16/16 全部通过。
- 实际与证据：全量 Tests run: 27, Failures: 0, Errors: 0, Skipped: 0，BUILD SUCCESS（[mvn-m4-tests.txt](../../evidence/mvn-m4-tests.txt)）；单测 ScheduleExpanderTest 8 + TermsValidatorTest 8 = 16，BUILD SUCCESS（[mvn-unit-tests.txt](../../evidence/mvn-unit-tests.txt)）。
- 结果：通过

### 2026-12-22T17:56:00+08:00 SQL 脚本约束自检
- 场景与版本：PostgreSQL 16.10 实库，临时 schema m4_verify，依次导入 M1、M2、M3、M4 的 01_schema.sql、02_seed.sql、03_verify_constraints.sql，验证后 drop schema。
- 步骤与预期：预期四个模块脚本无报错、M4 自检查询输出 m4_verify_ok 且种子合同数与发生项数匹配、约束（排他约束与部分唯一索引）创建成功。
- 实际与证据：输出 `m4_verify_ok | 1 | 4`（合同 1、发生项 4），drop cascades 列出 29 个对象；[sql-constraints-verify.txt](../../evidence/sql-constraints-verify.txt)。
- 结果：通过

### 2026-12-22T17:58:00+08:00 前端严格类型检查与生产构建
- 场景与版本：frontend/shell；壳 tsconfig.json 的 include 不含 m4 目录，故用临时 tsconfig.m4check.json（include src 与 ../modules/m4_contract）做严格检查，检查后删除不入库；Vite 6.4.6。
- 步骤与预期：`tsc --noEmit -p tsconfig.m4check.json` 预期 exit 0；`npm run build`（tsc --noEmit && vite build）预期 exit 0 且产物 bundle 命中 m4 插件标记。
- 实际与证据：tsc-m4-exit=0；vite 6.4.6 转换 1654 个模块，dist/assets/index-BMgWIHWZ.js 458.94 kB（gzip 129.72 kB），bundle-grep-exit=0；[frontend-build.txt](../../evidence/frontend-build.txt)。
- 结果：通过

### 2026-12-22T18:05:00+08:00 真实浏览器端到端联调（签约—表决—生效—月结反馈）
- 场景与版本：本地真实后端（Spring Boot 3.2.5 + public 演示库）与 Vite 开发服务器 127.0.0.1:5173；Edge 无头（playwright-core 1.66.1）；角色 U-ELDER-01、U-WORKER-01、U-ADMIN-01 通过壳按钮切换；前端 LIVE 模式，无 Mock 回退。
- 步骤与预期：老人端查看合同 C1 → 发起签约（对方 U-WORKER-01，2027-01-01 至 2027-03-31，每月 30 日 09:00–11:00，SVC-01 120 分钟，2800 元）→ 预览应显示 2027-01-30、2027-03-30 两次并提示跳过 2027-02 → 提交生成待决合同 → 劳务端看到该合同并同意（二次确认）→ 生效后周期日历 2 条已排期且带工单号 → 管理员端合同只读、周期薪资页 B2 待核 ¥2800 不计收入且差异 0 → 对进行中的 2027-01 核算 C1 应被 14005 拒绝 → 复核弹窗显示金额、理由与一次性提示。
- 实际与证据：预览文本“排期预览 · 共 2 次上门 2027-01-30 09:00–11:00、2027-03-30 09:00–11:00，因当月没有该日期而整月跳过：2027-02（不会挪到月末补一次）”；劳务端待决卡 1/2 票，同意后详情显示合同 Cbc798c136a874cfe 生效中；管理员只读判定 true；核算失败提示“核算失败：薪资周期尚未结束，请在次月初核算或待期末补跑（错误码 14005，追踪号 e31843b5a50043188676d1b13916fbbf）”；控制台错误仅 404（favicon 类资源）与 409（预期 14005）。数据库实测：新合同 Cbc798c136a874cfe ACTIVE 2027-01-01 至 2027-03-31，计划 P153a9626ec3d4724 v1，发生项 2027-01-30 与 2027-03-30 分别带工单 O6f772fa6099d4d3b97c4、O69e428c15ff94b0daa09，m4_change H07de665831704bd5 为 SIGN/ACCEPTED，确认行含两票与一条 SYSTEM 落地标记，新合同工单 2 张、时间槽锁定 4/4（C1 为 4 张、8/8）。证据：[browser-e2e.txt](../../evidence/browser-e2e.txt)、[browser-e2e-db-state.txt](../../evidence/browser-e2e-db-state.txt)。注：脚本日志末尾截图名仍为运行时的旧名（m4_fig_14_admin_close_month_notice 与 m4_fig_14b_admin_close_month_conflict），入库文件已合并重命名为 m4_fig_14_admin_close_month_conflict.png，字节数一致（227734）。
- 结果：通过

### 2026-12-22T18:10:00+08:00 界面级生命周期与差异场景（M4-T05–T07、T09、T10）
- 场景与版本：前端 m4 插件与本地后端已可运行；拟在界面逐项操作 T05 条款变更冲突、T06 暂停后恢复、T07 请假/解除/续约、T09 缺勤/部分月/争议、T10 管理员复核 2600 并截图。
- 步骤与预期：按各例准备日期与工单状态，在老人端、劳务端、管理端操作，核对界面状态、金额、差异列表与留痕。
- 实际与证据：未执行界面点击；上述规则目前仅由 17:56–17:58 的实库 API 级集成测试覆盖（见 mvn-m4-tests.txt）；演示库当前只有 B2 一张 0 差异 PENDING 账单，无法直接展示差异列表界面，也尚未截图。补测条件：在演示库造缺勤或部分月工单、按需推进时间后重跑联调脚本或手工操作。
- 结果：未验证

### 2026-12-22T18:12:00+08:00 提交前归属与记录检查
- 场景与版本：feat/m4-contract 工作区；`bash scripts/check-ownership.sh`（Git Bash 下需 TMPDIR=/tmp，否则临时文件清理被本机 safe-delete 包装脚本拒绝导致假失败）与 `python .agent/skills/home-care-report/record.py check docs/report/m4-contract/worklog/20261222-M4-ALL/record.md`。
- 步骤与预期：归属脚本预期返回 0 且改动全部位于 m4 允许目录；记录检查预期输出“格式检查通过”。
- 实际与证据：归属脚本 exit 0，输出 `[PASS] Branch 'feat/m4-contract' (Member 4 (Long-Term Contract)): all 89 changed file(s) are within allowed ownership boundaries.`（[ownership-check.txt](../../evidence/ownership-check.txt)）；记录检查输出“格式检查通过”。
- 结果：通过

## 交接

- 实际进度：截至 2026-12-22T18:15+08:00，M4-01–M4-05 的后端、前端插件、SQL 脚本与种子与约束自检、契约文档、16 张截图和证据日志均已落盘；M4-T01–T11 在真实 PostgreSQL 16.10 与真实 M1/M2/M3 Bean 下 11/11 通过，全量 M4 套件 27/27，单元测试 16/16，SQL 脚本在临时 schema 验证通过，前端 tsc 与 vite build 通过，Edge 无头真实联调走通签约到月结反馈。偏差与未完成：界面级 T05、T06、T07、T09、T10 未逐项操作截图，差异列表界面无截图；前端无 vitest 单测；未 push（环境无远端凭据）；与 M1–M3 其他成员分支的正式合并与 E1–E7 联合验收签认未进行。对下游影响：结算侧可按 CONTRACT_PERIOD 读取账单与复核金额；部署若启用每日维护需设置 homecare.m4.scheduler-enabled=true；public 演示库保留联调后状态（含新合同 Cbc798c136a874cfe 及其计划、发生项、工单与时间槽），需要干净演示数据时重导 01/02 脚本即可。
- 结果分析与讨论：T06 失败暴露“批准即执行”对生效日期不成立，改为批准与落地分离，并用 SYSTEM 确认行做落地标记而不污染双方票数；T08、T10 乱码是 MockMvc 默认字符集问题，改 UTF-8 后恢复，非业务缺陷；全量套件并发建扩展的 duplicate key 属夹具竞争，重跑即过，建议后续夹具在建扩展前加锁或预建。金额不自动按缺勤扣减是设计取舍，保留差异提示交管理员复核，代价是 PENDING 账单需人工逐张确认；待核金额不计收入避免未定稿账单虚增收入。遗留：差异列表界面未截图、对方下拉暂用壳演示用户表（合入后建议改 M1 用户目录接口）、每日维护默认关闭。下一次验证：在开启 scheduler 的环境跑跨日落地（PAUSE→次日后 RESUME→到期日自动 EXPIRED）并补拍差异与复核界面。
- 报告素材：事实句——“签约需老人与劳务各投一票，第二票通过时在同一事务内展开发生项、占用 M2 时间资源并创建 M3 工单，任一天冲突则全部回滚并返回 14003 与冲突日期。”“月规则遇短月整月跳过且不顺延，2027-02 没有 30 日故整月不排期。”“月末核算按 CONTRACT_PERIOD 生成唯一账单，无差异记 RECORDED 直接入账，有差异记 PENDING 待管理员一次性复核，复核写调整表留痕，金额等于月薪记 RECORDED 否则记 ADJUSTED。”候选小节：第 5 章实体与 9 张表及排他约束；第 6 章签约激活时序与月末核算数据流（外部实体：老人、劳务、管理员、M2 时间资源、M3 履约；处理：展开、占位、建单、核算、复核）；第 8 章“批准与生效分离 + SYSTEM 落地标记”“金额不自动扣减、人工最终复核”的架构取舍；第 9 章操作截图。图源与候选标题：[m4_fig_01_elder_contracts.png](../../evidence/screenshots/m4_fig_01_elder_contracts.png) 老人端合同列表（C1 生效中）；[m4_fig_02_elder_contract_detail.png](../../evidence/screenshots/m4_fig_02_elder_contract_detail.png) 合同详情与周期日历；[m4_fig_03_elder_propose_form.png](../../evidence/screenshots/m4_fig_03_elder_propose_form.png) 发起签约表单与条款编辑；[m4_fig_04_elder_preview_skipped_month.png](../../evidence/screenshots/m4_fig_04_elder_preview_skipped_month.png) 排期预览与跳过 2027-02 提示；[m4_fig_05_propose_success_notice.png](../../evidence/screenshots/m4_fig_05_propose_success_notice.png) 提交后壳办理成功提示；[m4_fig_06_pending_consent_card_elder.png](../../evidence/screenshots/m4_fig_06_pending_consent_card_elder.png) 老人端待决表决卡（1/2 票）；[m4_fig_07_worker_contracts.png](../../evidence/screenshots/m4_fig_07_worker_contracts.png) 劳务端合同列表（新合同待双方确认）；[m4_fig_08_worker_consent_card.png](../../evidence/screenshots/m4_fig_08_worker_consent_card.png) 劳务端待决表决卡与同意按钮；[m4_fig_09_confirm_modal.png](../../evidence/screenshots/m4_fig_09_confirm_modal.png) 同意二次确认弹窗；[m4_fig_10_worker_after_approve_dialog.png](../../evidence/screenshots/m4_fig_10_worker_after_approve_dialog.png) 劳务同意后的壳提示；[m4_fig_10b_worker_after_approve.png](../../evidence/screenshots/m4_fig_10b_worker_after_approve.png) 劳务端合同生效与周期日历；[m4_fig_11_admin_contracts.png](../../evidence/screenshots/m4_fig_11_admin_contracts.png) 管理端合同总览（只读）；[m4_fig_12_admin_contract_detail.png](../../evidence/screenshots/m4_fig_12_admin_contract_detail.png) 管理端合同详情（只读）；[m4_fig_13_admin_payroll.png](../../evidence/screenshots/m4_fig_13_admin_payroll.png) 管理端周期薪资与月末核算（B2 待核 ¥2800）；[m4_fig_14_admin_close_month_conflict.png](../../evidence/screenshots/m4_fig_14_admin_close_month_conflict.png) 未结束月份核算被 14005 拒绝；[m4_fig_15_admin_review_modal.png](../../evidence/screenshots/m4_fig_15_admin_review_modal.png) 复核弹窗（金额、理由与一次性提示）。
