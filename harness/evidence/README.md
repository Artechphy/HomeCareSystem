# 验证证据

- [项目结构整理前后对照](repository-layout/README.md)覆盖构建、数据库、三端浏览器和 E1–E7。

Harness 将每次命令的时间、受测 commit、状态、覆盖范围和脱敏输出保存到本目录的 `runs/`（Git 忽略），成功也需保留实际执行输出。发生失败后继续复测，保留两次独立目录。需要课程报告的代表性证据只拷贝最小脱敏记录，不提交运行状态、全部日志或口令。

- [2026-12-22 前后端物理架构统一重构](physical-unification/README.md) — 基线、迁移映射、运行时和行为差分、回退依据。
- [2026-12-28 四模块第一轮验收](round1/README.md) — E1–E7 独立 PG16 实测与首轮浏览器证据。
- [2026-12-29 三端首页实现与实测（T05）](three-portals/README.md) — 1440×960 三端对照、同单真实联调、响应式断点与接口缺口记录。
- [2026-12-29 本地合并复测](merge-review/README.md) — 工程检查与全量 HTTP 结果。
- [2026-12-29 Phase 1 后端一致性修复实测](p0-consistency/README.md) — M2/M4 P0+P1 修复，E1–E7 全通过实测。
- [2026-12-29 Phase 2 M1 跨模块只读桥接实测](m1-bridges/README.md) — 受限上门资料、两轨统一账单、OpenAPI 59/59 覆盖实测。
- [2026-12-29 Phase 3 前端业务闭环与体验修复实测](frontend-closure/README.md) — M2 真实插件、三端闭环与交互修复、15 项 Phase 3 浏览器闭环与 43 项 T05 回归实测。
- [2026-12-29 Phase 4 Harness 防线补强与课程报告校准实测](phase4-align/README.md) — OpenAPI 59/59 自动覆盖校验、真实分支所有权校验、四成员签认清单、九章报告与 `report/dist/` 三件套实测。
