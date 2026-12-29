# T02 M2 真实预约页面
- 目标：老人组合预约、重试取消；劳务可用段、日历退单；管理监管。依据 [派单设计](../../docs/business/dispatch.md)。
- 范围：frontend/src/views/dispatch，必要契约差异提出对齐。
- 完成条件：真实角色请求，无本地假成功，出错提示可恢复，支持三端导航。
- 验证：Harness check、E1/E4 HTTP、真实浏览器页面操作与网络/数据库证据。
- 进展：已注册真实 `m2_dispatch` 插件（[plugin.tsx](../../frontend/src/views/dispatch/plugin.tsx)），老人组合预约/重试/取消、劳务可用段发布/二次确认撤销/临时单退单、管理共享窗监管与按次复核、以及个人两轨统一账单（`GET /api/m1/settlements`）已全部接入真实接口并通过浏览器与 E1/E4 实测，见[Phase 3 实测证据](../evidence/frontend-closure/README.md)与[当前结果](../status.md)。
