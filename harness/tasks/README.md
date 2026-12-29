# 当前任务

每个跨会话任务记录目标、依据、修改范围、完成条件、验证、实际结果及遗留。普通小修改直接在提交和运行证据中追踪；完成后更新本任务和状态，区分成员验收与 Agent 自测。

- [T01 M4 合同与全期排程](T01-m4.md)（已接入并修复 E3/E5/E6，待成员签认）
- [T02 M2 真实预约页面](T02-m2-ui.md)（已注册 `m2_dispatch` 真插件并实测闭环，待成员签认）
- [T03 退单重派独立验收](T03-return-acceptance.md)（E4 自动化全通过，待成员独立签认）
- [T04 平台资料与账目](T04-platform-gaps.md)（受限上门资料与两轨账单前后端已闭环，待成员签认）
- [T05 三端首页 · 实现与确认稿](T05-three-portals.md)（43 项回归 + 15 项闭环全通过，待成员签认）
- [四模块成员验收与 ADR 签认清单](../acceptance/member-signoff.md)（统一签认入口，均待本人确认）
- [前后端物理架构统一](../evidence/physical-unification/README.md)（实施及验证完成，成员验收待签认）

实际结果统一见[项目状态](../status.md)。

- [项目目录迁移及差分验收](../evidence/repository-layout/README.md)

## 可直接使用的任务提示词

开发 Agent：

```text
从当前受权工作树读取 README.md、AGENTS.md 和 harness/tasks/T01-m4.md。只处理任务 T01 的已约定范围。先核对 docs/business/contract.md、docs/flows.md 和 decisions.md 的开放问题。基于实际主干建立短期模块分支，运行 ./harness/run doctor；完成后运行 check、实际受影响场景并记录未覆盖条件。保留失败和复测证据，更新任务及 status。不得修改其他模块业务表或推送未授权内容。
```

下游验收 Agent：

```text
使用项目 home-care-acceptance Skill，在固定受测提交 <SHA> 的隔离工作树对 E4 做独立验收。读取 harness/acceptance/E4.md 及其关联业务规则，运行 ./harness/run doctor、./harness/run verify E4；核对 HTTP 状态/业务码/traceId、旧新指派、两条旧锁释放和新双锁、旧码拒绝及唯一有效工单。记录证据和未覆盖的边界，给出通过/失败/阻塞/未验证或部分覆盖。不得修改受测业务代码；结束时 down。
```
