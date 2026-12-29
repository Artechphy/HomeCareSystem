# T05 · 安居照护三端首页

三端首页已接入，见[实测记录](../evidence/three-portals/README.md)及文末进展。以下为原始设计交接，工作树和分支名仅用于追溯。

## 设计交接背景

用户已确认下面三张桌面稿的视觉方向。交接时仅完成设计与静态出图，尚未实现、联调或验收。先按 1440 × 960 视口还原三端首页。手机布局、复杂详情页和其他业务页面尚无已确认的高保真稿。

## 原始工作环境

打开 home-care 下的 `.worktrees/integration-all-modules`，本地分支为 `fix/integration-all-modules`，设计提交为 `41fccac`。先读 [AGENTS.md](../../AGENTS.md)，核对分支和工作区。外层工作树有独立的报告工作，勿覆盖。若在其他分支开发，先确认包含四模块集成代码、本交接和三张图片。

- [三端 UI 设计 V1](../../docs/design/three-portals.md) 定义导航、色值、字号、布局断点、状态和 28 个场景。下图用于对照构图与视觉层级。图片与规则有差异时，以 V1 的业务、权限和适老化要求为准。
- 在 [App.tsx](../../frontend/src/App.tsx) 检查登录、角色导航、模拟外框及演示控制，在 [模块注册表](../../frontend/src/registry/moduleRegistry.ts) 核对页面接入。保留统一登录和角色权限。正式页面去掉模拟手机框和手动宽屏选择，演示工具收进可折叠面板，演示模式持续标明。
- 三张 PNG 是静态参考。用现有 React、TypeScript、Vite 工程实现可操作组件，文字、图表和按钮均需独立渲染。此包没有分层稿或独立插画。统一屋顶爱心标志的轮廓，按门户换色。姓名、日期、收入、计数和图表均为示例，不能硬编码。

## 01 老人端 · 首页

入口 [ElderHallView.tsx](../../frontend/src/views/platform/ElderHallView.tsx)。雾蓝白底，浅蓝主视觉，暖杏色生活插画。保留顶部单一大字入口。左上先让老人看清谁来、何时来、做什么，插画不能压住文字。右侧周历，下方常用服务和待确认事项。图中临近上门才显示“出示服务码”，其他阶段按 V1 切换。首页不暴露完整地址、电话或明文服务码。

![老人端确认稿](../../docs/design/three-portals/elder.png)

## 02 劳务端 · 今日工作

入口 [WorkerDeskView.tsx](../../frontend/src/views/platform/WorkerDeskView.tsx)。湖水蓝配白色侧栏，当前任务时间和下一步操作最醒目。时间轴突出当前一单，右栏分开工作概况、合同邀请和收入。与上图对应的是王芳为林阿姨提供 09:00–11:00 居家保洁。到场输入服务码，无法核码进入异常登记与人工核实，不允许直接签到。

![劳务端确认稿](../../docs/design/three-portals/worker.png)

## 03 管理端 · 工作概览

入口 [AdminConsoleView.tsx](../../frontend/src/views/platform/AdminConsoleView.tsx)。深海蓝分组侧栏，顶部日期和范围筛选。四项统计能进入相应列表，待处理表格占主区，右侧展示服务进度与最近业务变化。图中同一次上门显示为已指派。统计与图例使用一致的筛选范围，环图按实际数量计算。管理员不能代替双方签到或确认。

![管理端确认稿](../../docs/design/three-portals/admin.png)

## 接口风险和完成检查

1. 先核对[四模块第一轮实测](../evidence/round1/README.md)及当前 Controller。E3 并发冲突、E4 退单错误与无人匹配状态、E5 请假后改约均有已知问题。V1 已明确获批请假跨改约保留。遇到接口缺口，写明影响和待补能力，勿将空指派显示为成功、将缺失金额显示为零或用 Mock 补齐真实结果。跨模块接口调整另行对齐。
2. 三个角色分别在 1440 × 960 截图对照，检查首屏主操作、导航、文字和图标。用同一次真实上门核对老人出码、劳务核码、管理查看进度。补查无预约、加载失败、异常、切换账号、大字、键盘焦点和长文本。按 V1 在 320、368、390、768、1024 及约 900px 检查布局，记录尚未覆盖的页面。
3. 按 [Harness](../README.md) 使用隔离 PG16，执行 doctor、up、seed、check、相关 E 场景及 down，另跑 bash harness/scripts/check-ownership.sh。按 V1 对应 U1–U5 记录实际浏览器覆盖，不能用 HTTP 结果代替页面验收。保存脱敏截图、受测提交、失败与复测证据，更新本任务和[状态](../status.md)。成员签认单独记录。

## 2026-12-29 实现与实测进展

- 已完成三端首页（[ElderHallView.tsx](../../frontend/src/views/platform/ElderHallView.tsx)、[WorkerDeskView.tsx](../../frontend/src/views/platform/WorkerDeskView.tsx)、[AdminConsoleView.tsx](../../frontend/src/views/platform/AdminConsoleView.tsx)）、统一屋顶爱心标志与门户壳层（[App.tsx](../../frontend/src/App.tsx)），取消模拟手机框和手动宽屏选择，将演示切换/登录/状态收进可折叠演示面板并持续标明实时/离线模式，同时补齐二级导航页面与 M2 真实前端客户端（[m2Api.ts](../../frontend/src/api/m2Api.ts)）。
- 实测与脱敏截图见 [三端首页实测证据](../evidence/three-portals/README.md)：1440×960 三端对照、同一次真实预约→出码→核码签到→管理端实时进度闭环、U5 刷新恢复与跨账号隔离、500 错误恢复、大字模式、键盘焦点及 320–1440px 共 21 组视口 0 溢出全部通过（43/43）；`doctor`、`up`、`seed`、`check`、`verify E1/E2/E6/E7`、`down` 均通过。
- 接口缺口（M2 个人按次结算查询、劳务受限上门社区资料、管理端社区字段）已按实记录并在界面明示，未以 0 或 Mock 补齐；后端已知 E3/E4/E5 问题及成员签认待另行推进。
- Phase 3 跟进（2026-12-29）：已补齐 `GET /api/m1/settlements` 两轨统一账单、`GET /api/m1/orders/{id}/contact` 受限上门资料按需弹窗、真实 M2 插件、取消/退单/技能/服务编辑与退出登录，并通过 15 项 Phase 3 闭环测试及 43 项 T05 回归测试（0 `pageerror`），见[Phase 3 实测证据](../evidence/frontend-closure/README.md)；成员签认仍待各成员本人确认。
