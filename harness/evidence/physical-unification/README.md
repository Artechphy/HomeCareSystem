# 前后端物理架构统一重构（2026-12-22）

## 基线与范围

基线 `c54dd69548d1c6122acd2412d82a9fcd42a42c7e`（本地 origin/main）。开始时 main 干净、唯一工作树；`git fetch origin` 遇到 GitHub TLS 连接错误，因此采用已有远端跟踪引用。独立任务分支 `fix/integration-physical-unification`，结构迁移提交 `ab4a283`，离线插件目录说明与差分检查修正 `6320b7a`。没有推送或合并。

统一入口分别为 `backend/pom.xml` 与 `frontend/package.json`。业务源根、资源和 Maven 测试统一迁移，Java 采用技术层及 platform、dispatch、fulfillment、agreement 子包；共享接口、鉴权、配置等集中管理。数据库 SQL、OpenAPI 文档、课程报告和归档内容的 Git 差分为空。SQL 开头的旧前端路径是原种子来源记录。

环境：JDK 21.0.12.1、Maven 3.9.16、Node 22.22.3、pnpm 11.5.1、Vite 6.4.6、Spring Boot 3.2.5、MyBatis-Plus 3.5.6、Harness 独立 PostgreSQL 16（最终实测 16.16）。每次集成验收使用独立合成种子数据库。原始构建、日志和浏览器截图保存在 Git 忽略的 `harness/evidence/runs/`，旧物理根的构建产物及缓存保存于基线 up 证据的 `legacy-layout/`，以便复核旧版本。

## 结构差分

| 项目 | 基线 | 重构后 | 差异 | 结论 |
|---|---:|---:|---|---|
| Java 文件 | 138 | 138 | 134 生产、4 测试 | 文件全部迁移 |
| 编译后应用类型（含内部类型） | 205 | 205 | 包名归一化集合一致 | 通过 |
| 公共接口 | 8 | 8 | 原签名、字段和注解一致 | 通过 |
| Controller 路由 | 45 | 45 | 运行时映射集合一致 | 通过 |
| 应用 Bean（类型可识别为 com.homecare） | 65 | 65 | 名称和归一化类型一致 | 通过 |
| Mapper | 18 | 18 | 实际注册集合一致 | 通过 |
| MyBatis 映射语句 | 254 | 254 | 实际注册集合一致 | 通过 |
| Maven 运行库 | 49 | 49 | 文件名与 SHA-256 一致 | 通过 |
| 前端 lockfile | 原文件 | 原文件 | 字节一致 | 通过 |
| TypeScript 源码覆盖 | src 与平台插件显式 include | 完整 src | 所有真实源码统一检查 | 通过 |

迁移映射覆盖 177 个原路径，167 个文件移动（包括所有 138 个 Java 文件），10 个空的 `.gitkeep` 清理。迁移工具先 dry-run 校验路径、资源、大小写和全限定类名冲突，再批量迁移。独立临时工作树中已复演原路径迁移及配置适配，167 个目标文件一致。全部迁移 Java 源文件在正向包名归一化及 `@MapperScan` 配置调整后与基线逐字节一致。这一检查同时覆盖方法体、字段、注解、序列化约定、状态枚举、事务声明和表映射。

人工审查调整：标准 Maven 源根与 build-helper 移除，Mapper 扫描新包，Vite 别名及 glob，TypeScript include 完整源码树，插件注册页的目录说明，真实 E2E 实现类型判断，以及现行文档、所有权策略、Harness 路径。M2 历史实验源码保留，按新包名建立 `tests/m2_dispatch/` 的可运行副本，独立测试断言一致。M1 的共享权限已列出具体入口和公共包；领域权限覆盖对应技术层生产与测试包，不能写其他领域的配置、视图。历史主干迁移 Skill 保留其历史路径用途。

结构、映射和运行时证据：[structure.json](structure.json)、[mapping.json](../../../archive/migration/physical/mapping.json)、[runtime.json](runtime.json)。运行时清单由同一 Java 探针从两份早先干净构建的 JAR 分别启动 Spring Boot、使用新建隔离 PG16 数据库后读取。补充探针首次解包时漏掉 JAR 根 `META-INF/spring`，旧版本启动失败；修正解包规则后前后均启动成功，完整清单一致。Harness 本身在此前已通过真实启动。

## 行为差分

| 验证项目 | 重构前 | 重构后 | 差异 | 结论 |
|---|---|---|---|---|
| Maven | 21 通过，0 失败、0 跳过 | 21 通过，0 失败、0 跳过 | 4 测试类覆盖相同 | 通过 |
| TypeScript | 通过 | 通过 | 完整 src 严格检查 | 通过 |
| 前端生产构建 | 通过 | 通过 | Vite 正常打包 | 通过 |
| M2 领域独立测试 | 25 断言通过 | 25 断言通过 | 输出相同 | 通过 |
| 8 份共享 Java 契约、参考 PG 检查、OpenAPI 结构 | 通过 | 通过 | 无失败 | 通过 |
| E1 | 通过 | 通过 | 17 HTTP、19 断言相同 | 通过 |
| E2 | 阻塞 | 阻塞 | M4 全合同轨道缺失 | 既有缺口 |
| E3 | 阻塞 | 阻塞 | M4 全合同轨道缺失 | 既有缺口 |
| E4 | 通过 | 通过 | 12 HTTP、19 断言相同 | 通过 |
| E5 | 阻塞 | 阻塞 | M4 全合同轨道缺失 | 既有缺口 |
| E6 | 阻塞 | 阻塞 | M4 全合同轨道缺失 | 既有缺口 |
| E7 | 部分覆盖 | 部分覆盖 | 20 HTTP、22 断言相同，M4 部分缺失 | 已有覆盖保持 |
| 浏览器实页 | 登录、老人主页与目录、M3 工单与详情、劳务、管理 | 同左 | 同角色、同合成种子、同视口，归一 TraceId 后文本一致 | 通过 |
| 浏览器请求 | 端点、HTTP 方法与状态 | 同左 | 观察集合一致，无页面 JS 异常 | 通过 |
| 模块发现及离线回退 | M1、M3 LIVE；M2、M4 MOCK_ADAPTER | 同左 | 插件 ID、顺序、挂载模式一致；路径说明更新 | 通过 |

## 证据范围与未覆盖

E1/E4/E7 的真实 HTTP 请求路径、HTTP 状态、业务码、已输出的 SQL/业务断言逐条对照；随机工单 ID 按首次出现赋予对应标识以保留实体关系，TraceId 归一。实测包括双方时间锁、幂等、实际服务时长 120 分钟、按次结算 86.67、退单与更换人选、旧工单取消、旧服务码拒绝、越权与停用账号拒绝以及失败请求不产生额外数据库副作用。

本轮没有为全部端点导出完整响应体或数据库逐表全量快照；结论限定于已执行的断言及差分观测。浏览器场景覆盖六个关键界面和离线插件注册表，未执行所有可能的交互组合、并发调度或长时调度。M2 真实 UI 与 M4 生产实现仍然缺失。成员本人验收待完成。

## 复验与本地证据

最终代码提交 `6320b7a` 在干净工作树通过 Harness check；verify all 返回 2，对应四项既有阻塞及 E7 部分覆盖。最终 up 成功，真实前后端重新启动。Playwright 使用 1440×900 视口，前后分别保存六个完整页面截图：主页、登录、工单列表、详情、劳务页五张逐像素一致；管理页只有显示实时 TraceId 的一小块像素不同，页面文本归一该 ID 后一致。离线生产构建在无后端静态服务器上重新检查首页与注册表，更新目录说明后对照一致。

- [运行元数据](runs.json) 记录基线和最终命令、Git 受测提交、干净状态与结果。
- [行为差分](behavior.json) 包含实际 HTTP 及业务断言、测试计数、运行库哈希、页面和请求对比、截图像素结果。
- 原始截图在 `harness/evidence/runs/20261222T121810Z-5542c0-up/browser/` 与 `harness/evidence/runs/20261222T122832Z-baf652-up/browser/`。离线页面截图在最终 check 的 `offline/`。
- 最终运行时清单在 `harness/evidence/runs/20261222T122921Z-21361c-architecture-runtime-diff/`。临时 Harness PG16 与进程在复验完成后执行 down。
- 浏览器脚本初次尝试未匹配移动端导航短标签，随后确认登录成功提示需关闭。修正自动化定位后完成基线及现版真实页面操作。离线页面检查发现展示的旧插件路径，提交 `6320b7a` 修正并复验。

## 新工程命令和 M4 接入

```bash
./harness/run doctor
./harness/run up
./harness/run seed
./harness/run check
./harness/run verify all
./harness/run down
```

独立构建入口为 `mvn -f backend/pom.xml clean verify`（运行前需由 Harness 提供隔离数据库）与 `cd frontend && pnpm install --frozen-lockfile && pnpm build`。迁移脚本在原基线副本执行 `python3 scripts/migration/migrate.py`（dry-run）、`python3 scripts/migration/migrate.py --apply`、`python3 scripts/migration/adapt.py`；文档及所有权策略采用本次已审查的提交。现版校验 `python3 scripts/migration/verify_structure.py c54dd69`。运行时、行为、浏览器及离线差分工具随 `scripts/migration/` 一并保留。

新增 M4 时在 `backend/src/main/java/com/homecare` 下相应技术层创建 `agreement` 业务子包，模块描述符进入 `spi/agreement`，使用现有 `contract` 门面和真实 Bean。前端真实插件进入 `frontend/src/views/agreement/plugin.tsx`，仍使用模块 ID `m4_contract`，其余 M4 路径、SQL 和数据责任按照现有业务契约。不要新增另一 Maven/Vite 工程。

回退与复查以 `c54dd69` 为唯一重构前基线，可通过独立工作树检出该提交。迁移代码 `ab4a283`、后续目录说明修正 `6320b7a` 均在任务分支，最终证据作为独立提交。所有提交保留可独立审阅和回退的记录。
