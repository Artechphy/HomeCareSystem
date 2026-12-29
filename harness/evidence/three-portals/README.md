# 三端首页实现与实测证据（T05 · 2026-12-29）

受测分支 `fix/integration-all-modules`（基于 `3991a58` 的本地工作区实现，未推送、未合入主干）。隔离环境采用 Harness 管理的独立 PostgreSQL 16 + Spring Boot 3 + Vite，仅使用合成种子数据，所有截图均已校验不含明文服务码、完整住址或完整手机号。

## 1440 × 960 三端对比截图

- 老人端首页（临近上门实时状态）：[01-elder-home-1440.png](01-elder-home-1440.png) · 大字模式：[01-elder-home-large-1440.png](01-elder-home-large-1440.png) · 无候选/隔离状态（陈淑芬）：[04-elder-nocandidate-1440.png](04-elder-nocandidate-1440.png)
- 劳务端今日工作（同一次实时上门）：[02-worker-home-1440.png](02-worker-home-1440.png)
- 管理端工作概览（当日实时状态与全部日期状态）：[03-admin-home-1440.png](03-admin-home-1440.png) · [03-admin-home-all-1440.png](03-admin-home-all-1440.png)
- 响应式代表截图：[responsive-elder-390px.png](responsive-elder-390px.png) · [responsive-worker-390px.png](responsive-worker-390px.png) · [responsive-admin-900px.png](responsive-admin-900px.png)
- 自动化校验明细：[verify-summary.json](verify-summary.json)（43/43 项通过，0 条页面脚本错误）

## 浏览器与真实接口覆盖（U1–U5）

| 维度 | 状态 | 实际覆盖 |
|---|---|---|
| U1 老人预约至建单 | 通过 | 浏览器经 `常用服务` 走真实 `POST /api/m2/reservations/preview` (200) → `POST /api/m2/reservations` (201) 生成当日真实工单，老人首页切换为「出示服务码」，弹窗内调用 `POST /api/m3/orders/{id}/code` (200) 签发 6 位服务码（首页不暴露明文） |
| U2 劳务发段至核码签到 | 部分覆盖 | 浏览器经「工作日历」调用 `POST /api/m2/availability` (201) 发布当日时段；首页「当前任务」与「今日时间轴」显示同一次上门，点击「无法核码?」进入异常登记弹窗并禁止直接签到；输入老人真实 6 位码调用 `POST /api/m3/orders/{id}/check-in` (200) 进入服务中。按次报酬明细因 M2 缺劳务查询接口未在页面闭合 |
| U3 固定合同入口与导航 | 沿用现有 LIVE | 老人端「待确认事项 / 固定服务」、劳务端「待处理邀请 / 固定合同」、管理端「合同管理」均接入真实 M4 插件；本轮未重复跑签约全链路（沿用第一轮与本次 E2 HTTP 实测） |
| U4 运营概览与数据一致性 | 通过 | 管理端「工作概览」展示同一实时上门进入「履约中」，筛选器（今日 / 全部日期）在四项 KPI 卡片、待处理事项表、服务进度环图与图例之间完全一致（当日 `1=1`，全部日期 `6=6`），未提供代替双方签到或确认按钮 |
| U5 刷新恢复与跨账号隔离 | 通过 | 管理端刷新后停留在 `工作概览`（修复第一轮误入老人端问题）；切换 `U-ELDER-01` → `U-ELDER-02` 立即卸载旧组件态并丢弃过时异步响应，后者正确显示「暂时没有合适的人」；拦截 `/api/m3/orders` 返回 500 时如实展示缺失提示与「重试加载」按钮 |
| 响应式与无障碍 | 通过 | 三端在 `320 / 368 / 390 / 768 / 900 / 1024 / 1440 px` 共 21 组视口与老人大字模式下 `scrollWidth == clientWidth`（0 横向溢出）；键盘 Tab 焦点可见 |

## Harness 与工程检查实测

- `./harness/run doctor`：PASSED（`20261229T033420Z-6d1390-doctor`）
- `./harness/run up` + `./harness/run seed`：PASSED（`20261229T033735Z-85c673-up`、`20261229T033745Z-73bfc4-seed`）
- `./harness/run check`：PASSED（`20261229T033848Z-c1fca1-check`，含 Maven verify、M2/M3/M4 SQL 约束、前端构建、8 份公共契约、TS 客户端、OpenAPI 结构、参考包 PG、M2 领域测试、活动链接与所有权策略测试）
- `./harness/run verify E1` / `E2` / `E6` / `E7`：均 PASSED（独立 PG16 + 真实 HTTP + SQL 断言）；E3/E4/E5 沿用第一轮已记录的后端已知问题，本轮未改跨模块后端
- `./harness/run down`：PASSED（`20261229T034010Z-e09eaf-down`，已释放隔离容器与进程）
- `bash scripts/check-ownership.sh`：本次新增与修改的 `frontend/`、`tests/`、`harness/tasks/`、`harness/evidence/`、`harness/status.md` 均在 `fix/integration-*` 白名单内；脚本仍报告第一轮继承自跨分支合并的历史文件越界（未放宽规则）

## 发现的接口缺口与尚未覆盖页面

1. **按次费用/报酬个人查询缺口**：`GET /api/m2/settlements` 当前限定 `@RequireRole(RoleCode.ADMIN)` 且仅返回 `PENDING` 项，尚无老人/劳务按次结算查询与 M1 双轨账单聚合接口。首页「本月收入」与「我的费用/我的收入」已如实仅汇总已接入的 M4 合同月薪并标明缺口，未用 0 或 Mock 补齐。
2. **受限上门社区/地址资料缺口**：`VisitView` 与 `UserDirectory` 尚未提供有效指派期间脱敏的社区/上门地址接口（`GET /api/m1/users/{id}` 对劳务返 403）。劳务首页未伪造社区名称，也未暴露完整住址与电话。
3. **管理端社区筛选维度缺口**：后端工单/预约模型未含社区字段，管理端筛选栏当前提供「全部社区 / 来源筛选」，待后端补齐社区维度后可直接接入。
4. **未有高保真稿确认的二级页面**：手机端精细布局、找服务复杂组合页、我的日程月历、个人中心与管理端二级管理页已完成可用实联接入，但尚无确认高保真稿，待后续设计冻结后再做视觉精修。成员本人签认待另行完成。
