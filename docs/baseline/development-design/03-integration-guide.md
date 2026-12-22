# 把设计包接到 M1

[团队导航](README.md) · [开发包与独立验证](../../../contracts/shared/development-kit/README.md)

## 当前版本与分支

历史设计包基线 develop=e20544a，含 ADR-001/002、共享规范及数据库编排。M1 的 26b07bf 比它多 8 个提交，M2–M4 原分支为 6f18c88。对齐包不包含可启动的完整前后端。不要在对齐分支直接开发业务。

1. 小组审阅 ADR、接口签名、字段、状态和示例。负责人将确认版本纳入本模块正式契约，跨模块破坏性调整先走对齐流程。ADR-001 目前声明 Spring Boot 3.3.x，建议小组核准修订为已运行工程的 3.2.5。本次没有升级工程。
2. 由 M1 负责人按手册评审底座并集成到 main，再由各人同步已评审基线。先查 git status -sb、git branch --show-current 与 git log -1 origin/main。只有基线含平台且工作区干净时，各自模块分支按手册同步；遇到他人目录冲突停止并通知维护者。
3. 每人只采用本人部分，数据库脚本放在本模块 database 子目录，测试放在模块 src/test/java 或已纳管的测试路径。不要全量复制到多个 Java 源根。测试用例、截图、图源在各自报告分片保存。

## 接口放置

- M1 唯一一次引入评审通过的 java/ 包到 core 下 com.homecare.core.contract.visit。复用已有核心身份、M1PlatformFacade、SettlementRecordDto，绝不复制 mocks/reference 到工程。业务实现各自放 com.homecare.m2、m3、m4 包下。
- 上游未集成前可在本模块本地测试源用 MemoryKit 实例显式传入消费方构造器。只有 Java 签名尚未进公共底座时，在独立开发包编译接口与样例，禁止四个模块各声明同名公共类。需要纯 Mock 启动的调试配置限定 test 或本地 profile。上线前删去替身装配并核验真实 Bean，SettlementQueryProvider 有且只有两轨。
- 各模块提供 HomeCareModuleDescriptor 组件，返回 id/name/owner/branch/apiPrefix/mode/summary。ID 见下表。现有 pom 已聚合源码与资源，Spring 自动扫描 com.homecare 和 **.mapper。开发环境建议 JDK 21、Maven 3.9+、MyBatis-Plus 3.5.6、PG16。
- M1 集成 typescript/client.ts 到壳并以 homeCare(apiRequest) 暴露。各组在自己的 plugin.tsx 默认导出 ModulePlugin，复用 @shell/api/client，不改全局注册器。依次探测 health、modules、me 和真实角色接口；仅有前端插件不表示真实后端已挂载。

| 插件 ID | 兼容 route.id | 角色与页面 |
|---|---|---|
| m1_platform | 保留已有入口 | 各角色首页与账目 |
| m2_dispatch | m2-dispatch-view | 老人预约、监管及劳务日历，portal 改 SHARED |
| m3_fulfillment | m3-fulfillment-view | 三端按工单归属展示 |
| m4_contract | m4-contract-view | 三端协议、排期、薪资 |

切换时在当前角色入口刷新真实列表，查询数据按登录人隔离。挂载真实插件后相应模块不使用 ctx.db 与 actions 的本地操作。M1 首页转到对应 route.id，选中 ID 通过同角色短期页面状态传递，详情由目标模块重新请求并授权。

## 联调启动

以下命令仅在含 M1 的集成副本使用。通过 PG_HOST、PG_PORT、PG_USER、PG_PASSWORD、PG_DATABASE 指向专用测试库，按模块顺序导入同版 SQL 一次。测试库不可复用开发者日常库。

```bash
mvn -f backend/core/pom.xml test
mvn -f backend/core/pom.xml spring-boot:run
# 另开终端
cd frontend/shell
pnpm install --frozen-lockfile
pnpm build
pnpm dev
```

默认后端 8080，Vite 5173 代理 /api。检查 /api/common/modules 返回四个 LIVE，浏览器网络面板须有真实请求。刷新页面、重新登录再查数据，排除 localStorage 模拟结果。若变更导致不兼容，回到本模块上一版适配器和对应测试库快照，记录差异，禁止修改他人表或静默切回假成功。
