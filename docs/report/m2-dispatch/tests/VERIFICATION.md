# M2 派单与时间窗口 · 独立验证记录

- 日期：2026-12-12 · 分支：feat/m2-dispatch · 构建起点：77a37a6（工作区含本轮新增，未提交）
- 环境：Windows 11 · JDK 25.0.1（`javac --release 21`）· Python 3.13.12 · Git 2.55
- 依赖模式：development-kit 的 MemoryKit 作为 M1（用户/服务/权限）、M3（建单/履约/评价/工单）替身；**非实库、非真实浏览器**。本机无 Docker/psql/Maven，未做实库校验。
- 被测源码（仓库内）：`D:\javawork_qimo\HomeCareSystem\backend\modules\m2_dispatch\src\main\java\com\homecare\m2\**`
- 测试与报告（仓库外）：`D:\大学作业\系统分析\大作业\report\m2-dispatch\`（测试已从代码仓库移出，统一放本报告目录）

## 复跑命令

在 `report/m2-dispatch/tests/` 下运行脚本（仓库根优先取环境变量 `HOME_CARE_REPO`，否则用默认位置 `D:\javawork_qimo\HomeCareSystem`）：

```bash
cd report/m2-dispatch/tests
python run_m2_test.py        # 自动探测 JDK 21+、读取仓库源码、临时目录编译并运行，日志写入本目录
python make_screenshot.py    # 由 run_output.txt 生成上一级目录的 m2_test_screenshot.png
```

底层等价命令（在仓库根执行，需 JDK 21+；本机用 JDK 25，`--release 21` 兼容）：

```bash
javac --release 21 -encoding UTF-8 -d <out> \
  contracts/shared/development-kit/java/*.java \
  contracts/shared/development-kit/mocks/reference/*/*.java \
  contracts/shared/development-kit/mocks/java/*.java \
  backend/modules/m2_dispatch/src/main/java/com/homecare/m2/**/*.java \
  <report>/m2-dispatch/tests/M2Verification.java
java -ea -cp <out> M2Verification
```

## 结果

编译 `EXIT=0`；运行 `EXIT=0`；**PASS=25，FAIL=0**。

| 用例 | 观测 | 结果 |
|---|---|---|
| T01-amount | 80×45 + 40×40 = 86.67 元 | PASS |
| T01-worker | 仅具备双技能者入选 U-WORKER-01 | PASS |
| T01-matched | 状态 MATCHED | PASS |
| T02-nocandidate | 07:00 → NO_CANDIDATE，无工单无锁 | PASS |
| T03-overlap-reject | 10:59 与 09:00–11:00 重叠拒绝 | PASS |
| T03-adjacent-ok | 11:00 紧接可锁（左闭右开） | PASS |
| T04-second-reject | 冲突事务被拒 | PASS |
| T04-first-held | 先到事务持有 | PASS |
| T05-elder-conflict | 合同占用下同老人换劳务仍拒绝 | PASS |
| T06-minutes | 时长不符 → 12001 | PASS |
| T07-first-matched / reassigned / newkey | 退单后重派 U-WORKER-02，新指派键 | PASS |
| T08-idempotent / changed | 同键同结果；改报价 12006 | PASS |
| T09-unique / pending / quoted / adjusted / no-readjust | 唯一结算、异常入 PENDING、原价 45.00、改额 40 留依据、二次改额 12007 | PASS |
| T10-filtered | 无可用时段硬过滤，候选 0 | PASS |
| T11-withdraw-blocked / still-published | 被占用时段撤回 12003，仍保持发布 | PASS |

## 未覆盖 / 待补

- 真实 PostgreSQL 16 的 `EXCLUDE USING gist` 排他约束与 btree_gist（本机无 psql/docker）。
- HTTP Controller、鉴权切面、Spring Boot 装配、三端页面（待 M1 core 骨架就绪后接入）。
- 与 M1/M3 真实实现的去 Mock 联调、三主链路 E2E（M4 阶段）。
