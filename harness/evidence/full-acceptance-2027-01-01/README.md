# Home-Care 居家养老服务系统全项目验收与上线准备度分析报告

> **验收执行状态**：全部 9 个验收阶段已执行完毕，隔离环境已通过 `./harness/run down` 清理，受测业务代码零修改。  
> **系统验收结论**：**未无条件通过** —— **课程验收：有条件交付**；**服务器部署演示：暂不可交付**；**真实业务试运行：暂不可交付**。

---

## 1. 执行摘要

### 1.1 三个交付目标结论

| 交付目标 | 验收判断 | 关键判定依据 |
|---|---|---|
| **课程验收**（课程要求与现场答辩） | **有条件交付** | 四模块后端核心逻辑与单库事务模型扎实（`./harness/run check` 通过、E1–E7 HTTP+PG16 7/7 通过、OpenAPI 59/59 完整 Schema 通过、三端桌面首页 43/43 通过）；但须在答辩提交前补齐缺失的**独立实验报告**、对齐追踪矩阵编号、完成 4 成员签认与 ADR 定稿（`HC-027`），并修复 4 项高感知缺陷（M3 59 秒签退窗口 `HC-002`、老人日程漏 `IN_SERVICE` `HC-004`、M4 薪资深链失效 `HC-014`、失效 E2E 脚本 `HC-025`）。 |
| **服务器部署演示**（多人持续访问与操作） | **暂不可交付** | 存在 7 项直接阻断多人持续运行的缺陷：缺失 Dockerfile/Nginx/CORS 外部化/`vite preview` 代理（`HC-016`）；默认随机密钥重启全员 401 且服务码作废（`HC-008`）；三模块定时任务默认全关导致按次结算/缺勤停滞（`HC-007`）；取消与退单并发 **10/10 触发 PostgreSQL 死锁 500**（`HC-003`）；手机端「找服务」被右侧面板压垮不可用（`HC-005`）；管理员 `TERMINATE` 永久泄漏 M2 双锁（`HC-006`）；后端抖动静默切入 `2026-12-11` 离线 Mock 假数据（`HC-015`）。 |
| **真实业务试运行**（小范围真实用户使用） | **暂不可交付** | 除上述全部阻断项外，缺失完整账号生命周期（无注册/管理员开户/改密/重置密码/首个管理员引导，`HC-001`）；登出不注销 JWT 且停用账号仍可登录读接口（`HC-009`）；存在多处非终态业务死胡同（`HC-010`）与 M2 全表扫描 10.3 倍性能退化（`HC-018`）；且课程明确排除项（无真实收付款核销、无消息触达通知、无通勤间隔缓冲、无资质实名审核，`OOS-01`）直接制约真实运营闭环。 |

### 1.2 核心量化盘点

- **需求覆盖（分母 30 条范围内需求 + 1 组明确排除项，见 [requirements-matrix.csv](requirements-matrix.csv)）**：通过 **3** 条（10.0%）、部分通过 **22** 条（73.3%）、失败 **5** 条（16.7%）、范围外 **1** 组（含 10 项课程排除能力）。
- **用例执行（分母 73 条实测项，见 [test-results.csv](test-results.csv)）**：通过 **32** 条、部分通过 **7** 条、失败 **32** 条、阻塞 **1** 条（首次 `down+up` 容器启动竞态，重试通过）、待决策 **1** 条（公开演示账号接口）。
- **问题登记（共 27 项已合并同根因问题，见 [issues.csv](issues.csv)）**：**P0 9 项**、**P1 11 项**、**P2 7 项**、**P3 0 项**。

### 1.3 最严重阻断项 Top 6

1. **`HC-001`（P0 · 账号体系空白）**：纯空库启动后 0 用户、无首个管理员引导、无注册/开户/改密/重置接口，无法创建任何真实用户。
2. **`HC-002`（P0 · M3 59 秒签退窗口）**：禁止提前 1 秒签退，同时实测准点签到后**晚 1 分钟签退即被强制打入 `EXCEPTION(OVERTIME)`**，真实履约中填写完总结即大面积误报异常。
3. **`HC-003`（P0 · M2 并发死锁 500）**：老人取消与劳务退单行锁顺序相反（AB-BA），实测 **10 轮并发 10/10 触发 `PSQLException: ERROR: deadlock detected`（HTTP 500）**。
4. **`HC-004` / `HC-005`（P0 · 老人核心前端断裂）**：老人端「我的日程」漏掉 `IN_SERVICE` 状态，签到后正在服务中的工单彻底消失；手机端（390px）「找服务」右侧 300px 预约面板遮挡压垮左侧服务列表导致无法点选预约。
5. **`HC-006`（P0 · 终止工单锁泄漏）**：管理员裁决 `TERMINATE` 未调用 `TimeResourceFacade.release`，实测数据库永久残留 2 条 `LOCKED` 槽位，锁死双方档期。
6. **`HC-007` / `HC-008` / `HC-009`（P0 · 持续运行与安全边界）**：三模块定时任务默认全关且 M4 月结写死每月 1 日零点；默认随机密钥重启全员 401 且未过期服务码作废；`POST /logout` 为空操作，`PAUSED` 账号仍可登录并读取受保护接口。

---

## 2. 范围与方法

- **受测版本**：本地 `main` 分支，固定提交 SHA `94e578055424bc6e9518a143299cf78181942962`（领先 `origin/main` `002bbc2` 共 4 个提交；计划文档分支 `contract/align-full-acceptance-plan` `c42dfbf` 位于独立 worktree，未作为受测基线）。
- **执行环境**：macOS arm64（Darwin 25.6.0）、OpenJDK 21.0.12.1、Maven 3.9.16、Node v22.22.3、pnpm 11.5.1、Python 3.13.13、Playwright Chromium、Docker 29.5.2、PostgreSQL 16.16 Alpine（Harness 隔离容器，系统时区 PST / 业务时区 `Asia/Shanghai`，执行日 `2027-01-01/02`）。
- **权威依据**：`docs/product.md`、`docs/architecture.md`、`docs/flows.md`、`docs/business/*.md`、`docs/design/three-portals.md`、`docs/decisions/ADR-001~006.md`、`docs/contracts/`、`report/requirements.md`、`harness/acceptance/E1~E7.md`、实际 SQL（27 表）、11 个 Controller（59 端点）及前端 16 条路由。
- **原始依据缺失显式标记**：仓库中缺失原始课程任务书与教师评分细则、缺失独立实验报告模板与成品、缺失真实老年群体实地调研/可用性测试数据、缺失移动端与二级页面已确认高保真稿、缺失 M2 独立对外契约目录、四成员签认栏与 ADR-003~006 定稿纪要为空。
- **覆盖限制**：本轮验收不修改系统时钟，因此跨月 1 日零点 cron 与跨年午夜切日未进行真实挂钟等待（通过源码核验与单测对比判定）；性能基线为本机隔离环境有限负载（4 并发 × 20 样本，331 时段 + 350 槽位），用于识别查询退化趋势而非推算生产集群容量；未对真实老年群体开展实地可用性研究。

---

## 3. 需求实现程度与文档设计分歧

完整 31 项追踪关系见 [requirements-matrix.csv](requirements-matrix.csv)。

| 类别 | 数量 / 占比 | 代表项 |
|---|---|---|
| 完整且已验证（通过） | 3 / 30（10.0%） | `M2-R04` 同事务原子建单、`M2-R08` 跨轨排他锁池、`M3-R06` 只读履约凭证与审计 |
| 已实现但边界/入口/运维存在缺口（部分通过） | 22 / 30（73.3%） | `M1-R01~R07`、`M2-R01~R03/R06/R07`、`M3-R01/R02/R04`、`M4-R01/R03~R05`、`NFR-01/02/04` |
| 核心规则/体验存在严重缺陷（失败） | 5 / 30（16.7%） | `M2-R05`（退单取消并发死锁）、`M3-R03`（59 秒签退窗口）、`M3-R05`（`TERMINATE` 锁泄漏）、`M4-R02`（激活不验停用下架/不能撤回）、`NFR-03`（移动端预约崩溃/18px 失效/后退失效/断网静默 Mock） |
| 课程明确排除（范围外） | 1 组（10 项能力） | 机构床位、医疗护理、家属代办、线下大厅、GPS/人脸/通勤缓冲、短信网关、真实支付清算与自动扣款、劳动法认定、独立社区实体 |

### 关键设计分歧与报告声明核查结论
1. **ADR 未定稿**：`ADR-003`、`ADR-004`、`ADR-005`、`ADR-006` 均仍处于 `Proposed`；`ADR-001` 仍写 Spring Boot `3.3.x` 与旧物理目录（实装 `3.2.5` 未签认）。
2. **文档与代码滞后/错位**：`report/traceability-matrix.md`（9 FR / 9 UC）与正文（10 FR / 11 UC）编号全面错位；`docs/business/platform.md`、`contract.md`、`harness/status.md` 仍停留在 Phase 1–3 前的历史描述；`report/requirements.md` 要求 4 件交付物但缺少**实验报告**。
3. **历史声明对比（推翻与纠偏）**：
   - 历史声明“Phase 3 15/15 全通、四模块前端闭环” → **实测推翻**：`frontend_closure_verify.py` 在 2027-01-02 因 `DAY_AFTER=2027-01-04` 撞种子合同 C1 失败；15 项未覆盖 M4 浏览器签约，且实测发现 `IN_SERVICE` 日程消失、M4 薪资深链 100% 失效、390px 找服务页布局压垮、劳务首页残留「M2 待补」过时提示。
   - 历史声明“E1–E7 7/7 通过、并发零 500” → **实测补充**：纯 HTTP 层 E1–E7 确实 7/7 通过，但 `HC_BROWSER=1` 联动 E1/E6 因 `visit.py` 老化全部失败，且新增的 `cancel` vs `giveBack` 并发实测 10/10 触发 PG 死锁 500。

---

## 4. 工程基础设施与自动化全量回归

| 检查套件 | 执行结果 | 覆盖与跳过项说明 | 证据 |
|---|---|---|---|
| `./harness/run doctor` | **通过** | 本机 5173 端口被其他项目占用，Harness 自动使用动态端口；首次 `down+up` 暴露 PG 容器 initdb 启动空隙竞态（`exit 2`），重试通过。 | `harness/evidence/runs/...-doctor` |
| `./harness/run check`（`dirty=false`） | **通过** | Maven 50/50（0 跳过）、M2 领域 25/25、PG 27 表 + 4 份约束 + 整包导入、前端 `tsc`+`vite build`（存在 `index.js 584 kB` 体积警告与 743 kB 大图）、Java 8 契约、TS 契约、OpenAPI 59/59 Controller 覆盖通过。**跳过项**：① `main` 分支跳过真实分支所有权校验；② 参考包 OpenAPI 仅执行了 `structural` 模式。 | [harness_check_result.json](evidence/harness_check_result.json) |
| 补测：参考包完整 OpenAPI 3.1 Schema 校验 | **通过** | 通过 `uv run --with openapi-spec-validator==0.9.0` 补跑官方 `verify.py`，输出 `PASS OpenAPI 59 operations, 12 samples; mode=full schema validation`。 | 阶段 03 实测记录 |
| `./harness/run verify all`（E1–E7 HTTP+PG16） | **7/7 通过** | 独立隔离库下验证 HTTP 状态、业务码、traceId、SQL 行数与 E3/E4 并发竞态，断言扎实；**测试有效性局限**：全部使用 `MutableClock` 且关闭定时任务、手动调 `OnceBillingScheduler.scan()`，未覆盖真实调度器、签退晚 1 分钟与跨模块停用/下架边界。 | [harness_verify_all_result.json](evidence/harness_verify_all_result.json) |
| `HC_BROWSER=1 ./harness/run verify E1` & `E6` | **全部失败** | `visit.py` 等待已被 T05 收进演示坞的旧按钮「JWT 实名登录」超时 6000ms。 | [E1 浏览器结果](evidence/harness_verify_E1_browser_result.json) / [E6](evidence/harness_verify_E6_browser_result.json) |
| `three_portals_verify.py`（隔离副本） | **43/43 通过** | 三端首页实时联调、隐私脱敏、大字、KPI=环图、500 降级与 21 组首页视口均通过；**局限**：仅扫 3 个首页未测子页响应式，漏掉了 `ElderServicesView` 390px 布局崩溃。 | [three_portals_43_report.json](evidence/three_portals_43_report.json) |
| `frontend_closure_verify.py`（首次+干净重跑） | **均失败** | 干净库中在 `2027-01-02` 运行时 `DAY_AFTER=2027-01-04` 撞种子合同 C1 周一锁槽，撤回时段被合法 `409/12003` 拦截导致脚本失败；此外脚本多项保存未改值属浅层 200 检查。 | `test-results.csv` (`AUTO-14A/B`) |
| `roles.py` | **失败** | 脚本彻底老化：找旧按钮「JWT 实名登录」超时，且源码硬编码断言已废弃的 `'M2 契约 Mock'`。 | `test-results.csv` (`AUTO-15`) |
| Maven 单测盲区审计 | **存在缺口** | `backend/src/test/java/` 共 8 个测试类、**0 个 M2 测试**（M2 仅靠纯内存 `InMemory*Store` 外置脚本验证）；M3 集成测试用内存替身屏蔽了真实 M2/M4。 | 阶段 03 代码审计 |

---

## 5. 四模块深度分析摘要

各模块详细功能矩阵、缺陷及独立运行限制已单列成篇：
- **M1 平台管理与身份**（部分通过）：详见 [modules/M1-platform.md](modules/M1-platform.md)。核心短板为账号全生命周期空白（`HC-001`）、登出不注销 JWT 与 `PAUSED` 可登录读接口（`HC-009`）、`m1_worker_profile` 统计永久停滞在种子值（`HC-021`）、老人直查下架服务返回 200（`HC-011`）。
- **M2 派单与时间资源**（部分通过 · 含 P0 并发死锁）：详见 [modules/M2-dispatch.md](modules/M2-dispatch.md)。核心短板为 `cancel` vs `giveBack` 10/10 并发死锁（`HC-003`）、可预约历史过去日期（`HC-017`）、全表扫描导致 331 时段下预览耗时退化 10.3 倍与单机内存 ID 生成器（`HC-018`）、默认关闭按次结算调度（`HC-007`）。
- **M3 统一工单与履约**（失败）：详见 [modules/M3-fulfillment.md](modules/M3-fulfillment.md)。核心短板为正常签退窗口实际仅 59 秒（`HC-002`）、`TERMINATE` 不释放 M2 双锁（`HC-006`）、老人端日程漏 `IN_SERVICE`（`HC-004`）、`PENDING_CONFIRM`/`IN_SERVICE`/`PENDING_VISIT` 多处非终态死胡同（`HC-010`）。
- **M4 长期合同与薪资**（部分通过）：详见 [modules/M4-agreement.md](modules/M4-agreement.md)。核心短板为激活不校验参与方停用与服务下架（`HC-011`/`HC-012`）、发起方无法撤回 `PENDING` 提案（`HC-010`）、争议期当日解约被 409 阻塞（`HC-013`）、月结批处理写死 1 日零点错过永不补跑（`HC-007`）、前端薪资深链 100% 失效（`HC-014`）。

---

## 6. 跨模块业务完整性与旅程实测

详细记录见 [scenarios/complex-events-and-journeys.md](scenarios/complex-events-and-journeys.md)。

- **四条端到端旅程**：旅程 A（老人首次使用）与旅程 B（劳务开始工作）在真实入口均于**第 1 步（无开户/入驻）中断**，且下游分别受阻于手机找服务崩溃 + `IN_SERVICE` 消失与 59 秒签退陷阱 + 首页收入矛盾（均判定**失败**）；旅程 C（长期服务关系）与旅程 D（管理员处理事故）主路径可通过种子账号走通，但遇停用、下架、争议解约与 `TERMINATE` 锁泄漏即受阻（均判定**部分通过**）。
- **十大复杂事件**：通过 **3** 项（`CE04` 调价核价、`CE06` 双轨竞争、`CE07` 改约保留请假）；部分通过 **3** 项（`CE05`、`CE09`、`CE10`）；失败 **4** 项（`CE01` 服务下架被重试/合同确认绕过、`CE02` 合同期劳务停用解约死锁、`CE03/03B` 待确认期老人停用死胡同或被激活、`CE08B` 争议期当日解约被 409 阻塞）。

---

## 7. 用户体验、三角色实操与适老化评价

1. **三角色桌面核心问题可回答性**：
   - **老人端**：首页（[01-elder-home-1440.png](screenshots/01-elder-home-1440.png)）与找服务（[02a-elder-services-1440.png](screenshots/02a-elder-services-1440.png)）信息层级清晰；但**正在服务中的工单从「我的日程」消失**（[08b-elder-schedule-authed-missing-in-service.png](screenshots/08b-elder-schedule-authed-missing-in-service.png)），且从「我的费用」点「前往合同薪资页」落回「我的合同」（[05-m4-payroll-deeplink-bug.png](screenshots/05-m4-payroll-deeplink-bug.png)）。
   - **劳务端**：工作台（[06-worker-desk-1440.png](screenshots/06-worker-desk-1440.png)）明确区分当前任务、按需上门资料弹窗与时间轴；但右下角**「本月收入」口径仅算 M4 全历史并残留过时「M2 待补」提示**，与「我的收入」页（[07-worker-income.png](screenshots/07-worker-income.png)）自相矛盾；且「我的任务」页缺少上门资料查看入口。
   - **管理端**：总览（[11-admin-console-1440.png](screenshots/11-admin-console-1440.png)）、基础管理（[12-admin-base.png](screenshots/12-admin-base.png)）、预约调度（[13-admin-dispatch.png](screenshots/13-admin-dispatch.png)）、异常裁决（[14-admin-exceptions.png](screenshots/14-admin-exceptions.png)）、费用结算（[15-admin-settlements.png](screenshots/15-admin-settlements.png)）结构完整且严格遵循不代签/不代确认边界；但总览未调 `overview` 接口有 100 条截断隐患，结算页无法查已入账按次单，基础管理无用户详情与劳务技能管理入口。
2. **响应式与移动端实测（320–1440px）**：
   - 三端首页 21 组视口 `scrollWidth === clientWidth` 表现良好；但**老人端「找服务」子页在 390px 手机屏下遭遇灾难性视觉遮挡**（[02b-elder-services-390-overflow.png](screenshots/02b-elder-services-390-overflow.png)）：JSX 内联 `gridTemplateColumns` 覆盖 `@media` 单栏规则，右侧 300px 面板直接压垮左侧服务列表，且演示浮标遮挡底部按钮。
3. **适老化与可访问性实测**：
   - **正向亮点**：原生 `<dialog>` 焦点管理、高可见 `:focus-visible` 焦点环、`skip-link`、首页主按钮 48–56px、全程零 `pageerror`。
   - **实测退化**：① `--portal-body-size: 18px` 零引用，老人端实测 `computed body = 16px`；② 大字模式（`care-large`）刷新后复位为 `standard`；③ 高对比度模式下 `.elder-hero-card` 仍保留硬编码浅蓝渐变 `rgb(215,236,255)`（[03-elder-home-high-contrast.png](screenshots/03-elder-home-high-contrast.png)）；④ `replaceState` 导致浏览器后退键直接退出至 `about:blank`；⑤ 断网后无弹窗警示静默切入 `2026-12-11` 离线 Mock 假数据（[17-offline-silent-mock-fallback.png](screenshots/17-offline-silent-mock-fallback.png)）；⑥ 直达子页未等 `sessionReady` 首屏闪报 `10002`（[08-elder-schedule-missing-in-service.png](screenshots/08-elder-schedule-missing-in-service.png)）；⑦ 工程检查不能替代真实老年群体实地研究。

---

## 8. 系统可靠性、持续运行与故障恢复

完整实验数据见 [scenarios/reliability-and-ops.md](scenarios/reliability-and-ops.md)。

- **数据不变量**：PG16 27 张表的域内约束（`btree_gist` 排他槽、部分唯一索引、凭证时间 CHECK）非常稳健，并发前后 `INV-01~07` 均 0 违规；但 `INV-08` 在 `TERMINATE` 路径存在跨模块锁泄漏（`HC-006`），且缺少跨模块外键与多表查询索引。
- **并发与性能**：同老人/多老人抢窗通过，但 `cancel` vs `giveBack` **10/10 触发 PG 死锁 500**（`HC-003`），同 `requestId` 并发误返 `409/12006`（`HC-024`）；331 时段 + 350 槽位下 `POST /api/m2/reservations/preview` 从 `p50 3.54ms` 恶化至 `36.36ms`（**10.3 倍**，`HC-018`）。
- **持续运行与恢复**：开启调度器后 M2 按次结算（10s）与 M3 缺勤扫描（66s）均真实自动落库；PG 暂停 3 秒恢复后 HikariCP 自动重连零数据丢失；`pg_dump` 62,179 字节导出并恢复至全新空库 27 表行数 100% 一致；但默认关闭调度、M4 写死 1 日零点、默认随机密钥重启全员 401/服务码失效、纯空库无法建立首个管理员以及缺少生产部署容器/反代配置共同构成当前运维与持续运行的主要阻断。

---

## 9. 上线准备度核心决策表

详细分析见 [release-readiness.md](release-readiness.md)。

| 能力 | 课程验收 | 部署演示 | 真实试运行 | 阻断原因 | 证据 |
|---|---|---|---|---|---|
| 账号体系 | 有条件交付 | 暂不可交付 | 暂不可交付 | 无开户/改密/重置/首管引导（`HC-001`）；登出不注销 JWT、`PAUSED` 可登录读（`HC-009`）；公开演示接口与硬编码密码（`HC-016`） | `OP-01`, `M1-LOGOUT-JWT`, `M1-PAUSED-ACCESS` |
| 服务预约 | 有条件交付 | 暂不可交付 | 暂不可交付 | 390px 找服务页布局压垮（`HC-005`）；可预约过去历史日期（`HC-017`）；服务下架后 `retry` 绕过（`HC-011`）；无消息触达（`OOS-01`） | `screenshots/02b`, `M2-PAST-DATE`, `CE01` |
| 资源调度 | 有条件交付 | 暂不可交付 | 暂不可交付 | `cancel` vs `giveBack` 并发 10/10 死锁 500（`HC-003`）；全表扫描 10.3 倍退化与单机 `Ids`（`HC-018`）；无通勤缓冲（`ADR-003`） | `CONC-04`, `REL-07`, `backend.log` |
| 工单履约 | 暂不可交付（须先修 `HC-002`/`HC-004`） | 暂不可交付 | 暂不可交付 | 签退窗口仅 59 秒晚 1 分钟强判异常（`HC-002`）；老人日程漏 `IN_SERVICE`（`HC-004`）；`TERMINATE` 泄漏双锁（`HC-006`）；停用死胡同（`HC-010`） | `M3-59SEC-CHECKOUT-BUG`, `M3-TERMINATE-LOCK-LEAK`, `screenshots/08b` |
| 合同管理 | 有条件交付 | 暂不可交付 | 暂不可交付 | 激活不验停用与下架（`HC-011`/`HC-012`）；停用解约死锁（`HC-010`）；发起方不能撤回（`HC-010`）；争议期当日解约 409（`HC-013`） | `CE01`, `CE02`, `CE03B`, `CE08B`, `screenshots/09b` |
| 账目核算 | 有条件交付 | 暂不可交付 | 暂不可交付 | 默认关调度无按次账单（`HC-007`）；M4 月结写死 1 日零点（`HC-007`）；前端薪资深链失效（`HC-014`）；劳务首页口径矛盾（`HC-020`）；无真实收付款核销（`OOS-01`） | `CE09`, `screenshots/05`, `screenshots/06` |
| 持续运行 | 有条件交付 | 暂不可交付 | 暂不可交付 | 三调度默认全关（`HC-007`）；默认随机密钥重启失效（`HC-008`）；未来 `RESUME` 冲突死锁（`HC-023`）；缺监控与定时备份 | `OP-02A/B`, `OP-03A/B`, `OP-04`, `OP-05` |
| 部署运维 | 可交付（限本地 Harness） | 暂不可交付 | 暂不可交付 | 无 Dockerfile/Nginx/`vite preview` 反代、CORS 写死 `localhost:5173`、无 Actuator/Flyway（`HC-016`）；断网静默切离线 Mock（`HC-015`） | `OP-06`, `screenshots/17` |

---

## 10. 根因归类与改进路线摘要

27 项问题按根因归为 8 类：需求与范围边界（`HC-001`, `OOS-01`）、规则设计与状态机死胡同（`HC-002`, `HC-010`, `HC-013`）、跨模块契约与锁序架构（`HC-003`, `HC-006`, `HC-011`, `HC-012`, `HC-018`）、后端实现与安全边界（`HC-009`, `HC-017`, `HC-021`, `HC-023`, `HC-024`）、前后端衔接与适老化（`HC-004`, `HC-005`, `HC-014`, `HC-015`, `HC-019`, `HC-020`, `HC-022`, `HC-026`）、自动化测试老化（`HC-025`）、持续运行与部署基建（`HC-007`, `HC-008`, `HC-016`）、课程治理与文档同步（`HC-027`）。

分阶段建议路线（详见 [release-readiness.md](release-readiness.md)）：
- **Phase A（2–3 人日）→ 课程验收可交付**：修 `HC-002/004/005/006/014/020/022/025` + 补齐 `HC-027`（实验报告、编号对齐、4 成员签认与 ADR 定稿）。
- **Phase B（4–5 人日）→ 服务器部署演示可交付**：修 `HC-003/007/008/011/012/013/015/016/017/018/019/021/024/026`。
- **Phase C（10–15 人日）→ 小范围真实试运行有条件交付**：补齐 `HC-001/009/010/023` 与真实运营必备能力（消息触达、通勤缓冲、收付款核销、资质审核、定时备份与老年群体实地测试）。

---

## 附录：交付物与脱敏证据索引

- 需求追踪矩阵：[requirements-matrix.csv](requirements-matrix.csv)（31 条，0 格式错误）
- 全量用例结果：[test-results.csv](test-results.csv)（73 条，0 格式错误）
- 问题与缺陷登记：[issues.csv](issues.csv)（27 项 `HC-001`–`HC-027`，0 格式错误）
- 上线准备度与路线：[release-readiness.md](release-readiness.md)
- 四模块深度报告：[M1-platform.md](modules/M1-platform.md) · [M2-dispatch.md](modules/M2-dispatch.md) · [M3-fulfillment.md](modules/M3-fulfillment.md) · [M4-agreement.md](modules/M4-agreement.md)
- 跨模块与运维实测记录：[complex-events-and-journeys.md](scenarios/complex-events-and-journeys.md) · [reliability-and-ops.md](scenarios/reliability-and-ops.md)
- 自动化与脚本原始脱敏 JSON：`evidence/`（10 份 JSON，无明文密码/服务码/令牌/完整 PII）
- 脱敏关键截图：`screenshots/`（19 张 PNG；已逐张复核并排除包含个人住址背景的退出截屏，不含明文 6 位服务码）
- **未验证事项清单**：① 真实挂钟跨越自然月 1 日零点与跨年午夜的 cron 自动触发（不改系统时钟，已通过静态源码 `MaintenanceService.java:78` 判定风险）；② 千级以上生产规模集群容量上限（本机仅测至 331 时段 + 350 槽位）；③ 真实老年群体实地可用性测试；④ HTTPS/公网服务器实际部署验收（仓库缺部署基础设施，本次不代建或公开部署）。
