# 共享开发包 · v1.0-rc.1

[团队导航](../../../archive/docs/baseline/development-design/README.md) · [接入指南](../../../archive/docs/baseline/development-design/03-integration-guide.md) · [数据结构和时序](../../../archive/docs/baseline/development-design/02-cross-module-flows.md)

## 用一组数据认识系统

SQL 和 JSON 里的 R1 → A1 → O1 是 2026-12-07 的组合服务，按次 86.67 元。C1 → P1 → V1–V4 → O2–O5 是 2027 年 1 月四个周一的合同。B2 先以 PENDING 展示 2800 元计划。示例文件记录不同操作时点，不能按文件名顺序逐个重放为同一执行过程。

- [HTTP 定义](openapi/home-care.json) 可导入支持 OpenAPI 3.1 的客户端。operationId 对应 [TypeScript 方法](typescript/client.ts)。x-roles 里的老、劳、管表示三角色，私有数据后端加本人及资源检查。前端以 [调用样例](typescript/example.ts) 连接 apiRequest。
- [正常预约](mocks/reserve-200.json) · [预约冲突](mocks/reserve-409.json) · [签到成功](mocks/checkIn-200.json) · [错码](mocks/checkIn-400.json) · [合同冲突](mocks/decide-409.json) · [账单](mocks/bills-200.json)。每份有 operationId、status、request 和 response；模拟传输层返回 response，不能把外层对象当作 HTTP 信封。
- [M1](database/m1_platform/README.md) · [M2](database/m2_dispatch/README.md) · [M3](database/m3_fulfillment/README.md) · [M4](database/m4_contract/README.md)。使用 PG16 空库并允许 btree_gist。不要重复导入同一库。M1 SQL 及原约束测试复用 26b07bf。

## 如何在没有其他组员的情况下开发

| 使用者 | 从 MemoryKit 注入 | 用真实模块替换时核验 |
|---|---|---|
| M1 | bills(ONCE_ORDER, …)、bills(CONTRACT_PERIOD, …)、byOrderId | 两个实现分别按本人过滤 |
| M2 | M1PlatformFacade、WorkOrderFacade、FulfillmentFacade | 建单复核双锁，历史统计与实库相同 |
| M3 | as、principal、assignment、occurrence、holds | 接入真实 AuthContext 和来源查询，移除模拟身份 |
| M4 | 目录、lockAll、createAll、contractEvidence | 同一事务能在任一步失败后全体回滚 |

[可运行样例](verification/Smoke.java) 展示构造、注入和负例。先 seedSource 注入已校验的 Visit，合同摘要用 seedContract，履约用 seedEvidence。M2 或 M4 测自身来源写入时，测试夹具也要向替身提供对应发生项。每例新建 [MemoryKit](mocks/java/MemoryKit.java)，不可作为生产 Bean。替身模拟来源匹配、时间排他、批次原子校验、幂等和证据查询，不自动检查实际排班、不模拟数据库事务或 JWT。mocks/reference 是 M1 类型快照，只为独立编译，SettlementRecordDto 使用等价 +08:00 常量避免 Spring 依赖。

## 复跑

从仓库根运行。使用 Bash、JDK 21、Docker、Node、TypeScript 5 及 Python 3.11+。Docker 脚本创建临时容器，不发布端口，退出后删除该容器。Python 校验依赖安装在临时环境。

```bash
KIT=contracts/shared/development-kit
TMP_KIT=$(mktemp -d)
python3 -m venv "$TMP_KIT/venv"
"$TMP_KIT/venv/bin/python" -m pip install openapi-spec-validator==0.9.0 jsonschema
npm install --prefix "$TMP_KIT" --no-save --ignore-scripts typescript@5
export PATH="$TMP_KIT/venv/bin:$TMP_KIT/node_modules/.bin:$PATH"
bash "$KIT/verification/run.sh"
```

只测 SQL 可直接执行 `bash contracts/shared/development-kit/verification/postgres.sh`。已有单独空库并已设置 PG 环境变量时，执行 `psql -X -v ON_ERROR_STOP=1 -f contracts/shared/development-kit/database/import.sql`。脚本用 psql 的相对路径命令依次导入四份建表和种子，不连接其他模块的现有开发库。

校验入口包含 javac 和断言、TypeScript 严格编译及路径调用、API 与示例验证、字典和链接、实库检查、分支所有权检查。结果范围见[实测记录](../../../archive/docs/baseline/development-design/05-verification.md)。
