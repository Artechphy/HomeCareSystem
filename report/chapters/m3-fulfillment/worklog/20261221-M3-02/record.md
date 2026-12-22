# M3-02 双端履约操作与页面

- 开始：2026-12-21T22:17:11+08:00 · feat/m3-fulfillment · 起点 64b0927 （起点有工作区改动）
- 分工与计划：成员三负责；本记录对应任务表 M3-02（FulfillmentService 与双端页面：issueCode、checkIn、checkOut、complete，老人/劳务/管理三端一个 LIVE 前端插件）及对应测试 M3-T04–T07。依赖服务器时钟、M1 平台门面与 ADR-004 服务码核验；验收条件为错码/越权/时间窗/重复签到签退被拒且数据不变，偏差签退落异常事实。
- 报告位置：实验三 8 9
- 需求与设计：用例 F2（老人取码、指定劳务现场核码记时；失效可刷新，不展示正确值）、F3（已签到且达到约定结束方可填写内容签退，按实际时间取整分钟，提前拒绝、超时留异常）、F4（待确认时查记录并确认）；规则见 02-business-model 转换矩阵、04-backend-design 履约操作节与 ADR-004；页面依据 05-frontend-design 的三端线框、倒计时、错误处理与移动视口约定；契约见 contracts/m3-fulfillment/fulfillment-contract.md 第 3、4、7 节。
- 环境：同 M3-01（Windows 11、JDK 21.0.13.1+2、Maven 3.9.14、PostgreSQL 16 本地 55432）；前端为 React 19 + Vite 6.4.6（frontend/shell，依赖自 npmmirror 安装，未生成 package-lock），TypeScript 严格模式，数据来自 `/api/m3`（Vite 代理至 127.0.0.1:8080）。

## 过程与取舍

后端 `FulfillmentService`：所有写操作用工单行锁 `SELECT ... FOR UPDATE` 重读状态、归属与服务器时钟。issueCode 仅限本人老人在 `PENDING_VISIT` 且取码窗口 `[开始-15分钟, 结束)` 内调用，生成 6 位数字码，用 HMAC-SHA256 摘要存库（`ServiceCodeCodec`，密钥 `HOMECARE_M3_CODE_SECRET`，未配置时进程内随机并 WARN），10 分钟有效且不晚于窗口结束，刷新即覆盖旧摘要使旧码作废；明文仅在本次响应出现。checkIn 仅限本人指派劳务且状态 `PENDING_VISIT`、时刻在 `[开始, 结束)`，核码失败错误次数 +1 并**独立事务**提交（TransactionTemplate + BadCodeFailure）避免随错误响应回滚，累计 5 次当前码失效并返回 13004，不泄露正确码；成功写签到时刻并转 `IN_SERVICE`。checkOut 要求 `IN_SERVICE` 且 `now >= 约定结束`、说明去空白非空；实际分钟 = floor(实际秒数/60)；按分钟比较到岗与离场偏差，若有偏差写入一条 `m3_exception` 事实（超时优先归 `OVERTIME`，reason 同时列出迟到/超时两项偏差）并转 `EXCEPTION`，无偏差转 `PENDING_CONFIRM`。confirm 要求本人老人、`PENDING_CONFIRM` 且存在签退凭证，转 `COMPLETED` 并写确认时刻。每次迁移与审计事件（m3_transition，操作者为当前真实用户）同事务。

测试与实现中修复的问题：t05 最初把「过早签到」放在核错码前，先返回 13006 而非预期的 13004，调整为按时间窗时序后断言正确；集成测试使用 `@org.junit.jupiter.api.Order` 排序时与 `VisitTypes.Order` 冲突，改用全限定名。

前端：前端壳 `moduleRegistry` 用 `import.meta.glob('../../../modules/*/plugin.{ts,tsx}')` 自动替换 MOCK_ADAPTER，故只在 `frontend/modules/m3_fulfillment/` 新增 `plugin.tsx`（id=m3_fulfillment，LIVE，路由 m3-fulfillment-view，三角色 SHARED，order 30）、`FulfillmentView.tsx`（按 `ctx.currentUser.role` 渲染老人端/劳务端/管理端）、`m3Api.ts`（类型化接口封装与状态/类别中文标签、+08:00 窗口时刻解析）。老人端：待上门出示/刷新服务码弹窗（6 位大字 + 每秒倒计时，过期提示刷新）、核对凭证确认完成、完成后 1–5 星评价一次（已评价显示徽标不再给入口）、登记异议；劳务端：输入 6 位码签到（保持前导零）、到达约定结束时间才可填写说明签退并提示原因、登记异常；管理端：KPI、异常队列、全量工单筛选、详情含凭证与仅追加事件时间线（管理端在 M3-03 记录）。失败一律展示后端消息、业务码与 traceId，保留重试，不用本地成功替代。壳工程未改动。

- 实现定位：backend/.../m3/service/FulfillmentService.java、service/EventRecorder.java、service/OrderViewAssembler.java、mapper/*、entity/*、web/M3Controller.java（/code、/check-in、/check-out、/confirm 等路由）及 web/*View；frontend/modules/m3_fulfillment/plugin.tsx、FulfillmentView.tsx、m3Api.ts；backend/.../m3/config/M3Configuration.java（Clock、ServiceCodeCodec）。未实现部分：与 M2 退单入口的页面跳转（M2 未合入）、真实浏览器下的手动点按回归尚未执行（见下方未验证块）。

## 验证

### 2026-12-21T22:39:00+08:00 首次
- 场景与版本：feat/m3-fulfillment，HEAD 64b0927 + 工作区改动；真实 PostgreSQL 16 隔离 schema（导入 M1+M3 脚本）；角色 U-ELDER-01/02、U-WORKER-01/02/03、U-ADMIN-01（口令脱敏）；来源与时间锁为内存替身、时钟为 MutableClock；非 Mock 后端。
- 步骤与预期：`mvn -f backend/core/pom.xml test`。预期 t04：W2 为 W1 签到、E2 代 E1 取码被拒（13002 资源归属）且响应不含验证码；t05：错码 13004、刷新后旧码失效、有效码签到成功一次、重复签到 13003、失败 5 次当前码失效；t06：结束前签退或说明为空被拒（13006/13007）且审计事件数不增加；t07：09:01 到 11:03 签到签退，实耗 122 分钟、进入 EXCEPTION 且保留迟到与超时两项偏差。
- 实际与证据：surefire 报告（2026-12-21 22:39）M3FulfillmentIntegrationTest 11 例全部通过（Failures 0, Errors 0），含 t04_nonParticipantAndRoleBoundariesRejected、t05_serviceCodeIssueRefreshWrongAttemptsAndExpiry、t06_earlyCheckoutOrBlankSummaryRejectedWithoutAuditGrowth、t07_lateAndOvertimeRecordedAsFactsThenException；同批次 M1 的 10 例与 M3 的其余用例均通过，共 21 例 0 失败。
- 结果：通过

### 2026-12-21T22:36:00+08:00 前端类型检查与构建
- 场景与版本：frontend/shell 执行 `npm install --no-package-lock`（70 个包）；对 modules/m3_fulfillment 用临时 tsconfig（继承 shell 严格选项：strict、noUnusedLocals、noUnusedParameters）运行 TypeScript 编译器；随后 `node node_modules/vite/bin/vite.js build`。
- 步骤与预期：类型检查应 0 错误；vite build 应通过 import.meta.glob 发现并打包 m3_fulfillment 插件，产物输出至 frontend/shell/dist（验证后已删除，不提交）。
- 实际与证据：`tsc -p tsconfig.check.json --noEmit` 退出码 0 无输出；`vite build` 输出 `✓ 1644 modules transformed`、`dist/assets/index-DzMTo4Gh.js 379.22 kB`、`✓ built in 5.19s`，退出码 0。临时 tsconfig 检查后已删除。
- 结果：通过

### 2026-12-21T22:40:00+08:00 真实浏览器端到端点按
- 场景与版本：需启动 Spring Boot 应用 + 前端 dev server，并以 U-ELDER-01 / U-WORKER-01 / U-ADMIN-01 依次登录点按三端页面；本机当前仅完成编译级与后端集成测试级验证，尚未做浏览器录制。
- 步骤与预期：登录老人取码 → 劳务输码签到/签退 → 老人确认并评价 → 管理员裁决；预期页面状态随每次刷新与接口返回一致，并能截取 m3_fig_ 前缀截图用于第 9 章。
- 实际与证据：未执行；需在应用可启动且 M1 登录可用时补拍。当前证据仅覆盖类型检查、打包与后端集成测试。
- 结果：未验证

## 交接

- 实际进度：截至 2026-12-21T22:40+08:00，后端双端履约操作、三端前端 LIVE 插件及对应测试完成，无阻塞项；浏览器手动回归与截图待补。对下游影响：M2/M4 合入后需保持 `HOMECARE_M3_CODE_SECRET` 一致，否则重启后旧码失效；页面通过 `/api/m3` 访问，无需改壳。
- 结果分析与讨论：偏差签退的异常事实与状态迁移保持原子，保证「实际记录不可被覆盖」；服务码失败计数独立提交是实现中的关键取舍（否则错误响应回滚计数导致爆破防护失效）。t05 的时序修正说明时间窗校验须先于错误码核验，否则错误统计被时间窗错误掩盖。未解决：服务码密钥未配置时为进程内随机，仅适合单机演示；跨实例部署必须配置固定密钥。
- 报告素材：第 3 章可画「取码 → 现场出示 → 核码签到 → 签到计时 → 签退（偏差→异常）→ 老人确认 → 评价」泳道流程；第 8 章写 ADR-004 服务码摘要存储、HMAC 与失败计数独立事务的取舍；第 9 章按三端截图顺序串联（待补 m3_fig_ 截图）。事实句：签到只证明持码到达，实际时长由签到签退时刻自动按分钟取整，迟到/超时作为偏差事实写入异常并交平台裁决，早于约定结束或说明为空不能签退且审计事件不增加。