# Home-Care Harness

本入口使用 Python 标准库、Docker PG16、Maven、pnpm 及已有 Java 验收程序。当前工程根为 `backend/`（pom.xml）与 `frontend/`（package.json）；Maven 测试位于 `backend/src/test/java`，M2 独立领域验证位于 `harness/tests/integration/dispatch/`。业务规则从 [业务文档](../docs/business/) 和 [验收](acceptance/README.md) 查阅，当前状态和任务见 [status](status.md)、[tasks](tasks/README.md)。

| 命令 | 含义 |
|---|---|
| `./harness/run doctor` | 检查 JDK21、Maven、Node、pnpm、Docker daemon 与默认端口，提示实际依赖问题 |
| `./harness/run up` | 创建本工作树专用 PG16，导入合成种子，启动真实后端与 Vite，等待 health、代理和模块入口 |
| `./harness/run seed` | 首次导入按 M1→M4 顺序存在的 schema 和 seed，重复调用保留当前数据库；部分导入失败时提示 down/up |
| `./harness/run check` | 新隔离数据库，Maven clean verify、前端 lockfile 安装及编译、公共 Java 契约比对/编译/Mock smoke、TS 客户端编译、OpenAPI 结构一致性与 Spring Controller 覆盖比对、参考包独立 PG 约束与并发、M2 原领域测试、活动文档链接、报告图表登记、所有权脚本自检及非保护分支真实所有权校验 |
| `./harness/run verify E4` | 每个支持场景新建独立验收库、真实 Spring HTTP、可控 M3 时间及 SQL 断言 |
| `./harness/run verify all` | 逐项运行 E1–E7，记录通过、失败、部分覆盖和阻塞 |
| `./harness/run export-sql` | 按应用导入顺序生成 `report/dist/home-care-database-four-modules.sql`，只读取工程脚本，不连接数据库 |
| `./harness/run down` | 只停止带本工作树身份记录的进程及容器、清理 Harness 专属数据库 |

每条命令显示 evidence 目录；result.json 含受测 commit、是否有工作区改动、时间和结果，具体日志在同一目录。返回码 0 为全通过、1 为测试失败、2 为环境或功能阻塞/部分覆盖。没有恢复证据时报告未验证。运行输出为临时素材（Git 忽略），可按需要脱敏保存代表性结果。

## 环境边界

Docker 容器以工作树路径哈希标识并记录容器 ID 和 owner label，只绑定 loopback 动态端口。测试前验证容器身份，使用独立新数据库。up 的演示数据库与 check/verify 分离。重复 up/seed 复用自有资源，down 不连接业务库、不停止其他服务。旧容器或进程身份不匹配时阻塞而非清理。动态 Vite 端口和代理配置只存放在 Harness runtime。JDK21 可从 JAVA_HOME 或本机 JDK 定位。

三端可切换演示与实时模式。验收使用实时模式，核对实际 HTTP 请求与数据库。M3 验收固定测试日期使用注入 Clock，不修改系统时钟。合成种子测试账户沿用现有 fixture，真实凭据不进入日志。运行 state 和原始输出在忽略目录中。

check 包含原开发包的结构及 PG 并发验证；全量 OpenAPI JSON schema 验证需额外 Python 依赖。若需要复跑全量验证，参阅 [开发包说明](tests/contracts/README.md)；该参考包和真实实现测试结果不能混用。开发完成条件参考 [acceptance](acceptance/README.md)。

## 测试与脚本的位置

- [数据库约束](tests/database/)与[应用 SQL](../backend/src/main/resources/db/)使用相同的四个领域目录。check 分别验证逐个导入和整包导入。
- [契约测试](tests/contracts/)包含独立的参考数据库、Java 接口快照、OpenAPI 和 TypeScript 样例。它们只服务于兼容性验证。
- [派单独立验证](tests/integration/dispatch/)随 check 执行。[HTTP 和浏览器场景](tests/e2e/)中，verify all 运行 E1–E7。三端首页回归与前端业务闭环需另行运行 `three_portals_verify.py`、`frontend_closure_verify.py`，使用隔离服务与 Playwright。
