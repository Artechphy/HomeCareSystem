---
name: home-care-acceptance
description: Home-Care 下游独立验收，固定受测版本，选择 E1–E7，执行真实 Harness 并记录结论。
---

# 独立验收

1. 记录指定版本 SHA 与工作区状态；若有未提交工作，从指定提交建立隔离 worktree。不得直接修改待验收业务代码。
2. 从 [验收索引](../../../harness/acceptance/README.md) 阅读指定场景、预期及关联业务规则。运行 `./harness/run doctor`、`./harness/run verify E4`（替换为受命场景）。必要时 `up` + `seed` 做实际页面验收。
3. 查看命令打印的 evidence 目录、result.json 和实际日志，核对真实模块、角色、输入、HTTP 业务码、数据库前后行数与禁止副作用；记录未自动化边界。
4. 对失败查原因与最小复现；测试环境内重复执行，不改受测代码、业务库或系统时间。将修复建议及证据交给负责人。区分通过、失败、阻塞、未验证及部分覆盖，成员签认必须来自本人。
5. 用 `./harness/run down` 清理本工作树 Harness 启动资源。交付固定 SHA、范围、实际结果、证据、缺口和反馈，保留有意义的失败及复测。
