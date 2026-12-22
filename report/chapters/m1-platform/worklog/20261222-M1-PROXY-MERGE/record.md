# M1-PROXY-MERGE Vite 同源代理修复

- 开始：2026-12-22 · fix/m1-vite-proxy · ca967a3
- 分工与计划：在默认 5173 被占用时保持同源代理请求的 Host。
- 报告位置：实验三 6 7 8
- 需求与设计：三端统一身份登录及真实 M3 插件。
- 环境：真实后端 8080、Vite 15173、独立 PG16、Playwright Chrome。

## 过程与取舍

首次浏览器 GET 成功，登录 403；Vite changeOrigin 把 Host 改为 8080，导致浏览器发来的真实 Origin 不被视为同源。
- 实现定位：frontend/shell/vite.config.ts 的 /api proxy，保留原 Host；后端地址仍为 8080。

## 验证

### 2026-12-22 复测
- 场景与版本：启动真实 Vite 与真实后端。
- 步骤与预期：Playwright 登录，访问 M3 真实列表、构建。
- 实际与证据：Playwright 实际登录 HTTP 200，M3 orders HTTP 200 返回 8 项，工单详情 HTTP 200；pnpm build 通过。
- 结果：通过

## 交接

- 实际进度：代理和构建复测通过。
- 结果分析与讨论：M2 未提供真实 UI，使用 HTTP 验收。
- 报告素材：同源代理修复。
