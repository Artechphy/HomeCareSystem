# M2 预约派单与时间窗口 · 业务过程与状态（按当前实现）

[团队导航](../README.md) · [开发入口](00-START-HERE.md) · [数据模型](03-data-model.md)

> 本页流程图按 2026-12-17 已落地的代码重画，替换早期设计稿的两张流程图。依据：ADR-003 时间窗口语义、ADR-005 派单算法，以及 `com.homecare.m2` 下的实际实现。所有读写已落到 PostgreSQL 16 的 6 张 `m2_*` 表，不再是内存态。

## 一、运行时装配：数据从哪来

```mermaid
flowchart TB
  L1["M2Controller 14 个 HTTP 接口 角色与资源归属校验 写接口加 Transactional"] --> L2["领域内核 纯 Java 无 Spring 依赖"]
  L2 --> L2a["QuoteService 服务端核价"]
  L2 --> L2b["CandidateRanker 硬过滤与打分"]
  L2 --> L2c["DispatchService 派单编排"]
  L2 --> L2d["TimeResourceService 时间锁"]
  L2 --> L2e["OnceBillingService 按次结算"]
  L2a --> L3["Store 接口 TimeResourceStore DispatchStore BillingStore"]
  L2b --> L3
  L2c --> L3
  L2d --> L3
  L2e --> L3
  L3 --> L4["InMemory 实现 供 T01 到 T11 领域回归"]
  L3 --> L5["JdbcM2Store 由 M2Configuration 注入"]
  L5 --> L6["6 个 Mapper availability slot reservation service assignment settlement"]
  L6 --> L7["PostgreSQL 16 六张 m2 表 与 btree_gist 排他约束"]
  L8["M1PlatformFacade 真实用户与服务目录"]
  L8 --> L2a
  L8 --> L2b
```

`L3 → L4` 与 `L3 → L5` 是同一套 Store 接口的两种实现：领域回归用内存版，Spring 运行时由 `M2Configuration` 注入 `JdbcM2Store`，判定逻辑完全不变。M3 的 `FulfillmentFacade` / `WorkOrderFacade` 尚无真实现，当前由 `@ConditionalOnMissingBean` 内存替身提供工单与履约统计；M3 接入后替身自动让位。结算扫描任务仍基于该进程内工单替身。

## 二、总体业务流程

```mermaid
flowchart TD
  A["劳务发布可用时段 POST availability"] --> A1{"本人同日可用区间是否重叠"}
  A1 -->|重叠| A2["拒绝 12003"]
  A1 -->|不重叠| A3["写入 m2_availability"]
  A3 --> B["老人预览 POST reservations/preview"]
  B --> B1["QuoteService 服务端重新核价 生成金额与服务明细"]
  B1 --> B2["CandidateRanker 试算候选人数与理由 不锁资源不建单"]
  B2 --> C["老人提交 POST reservations 开启事务"]
  C --> D{"requestId 幂等校验"}
  D -->|命中且载荷一致| D1["返回原预约结果"]
  D -->|命中但载荷变化| D2["拒绝 12006"]
  D -->|新请求| E["写 m2_reservation 与服务时薪快照"]
  E --> F["硬过滤 技能交集 ACTIVE 覆盖窗口 无冲突 未退单"]
  F --> G["打分排序 50R 加 30F 加 20L 同分看负载再看工号"]
  G --> H{"按排名逐个尝试"}
  H -->|取下一候选| I["check 校验双方时间占用"]
  I -->|有冲突 回滚保存点| H
  I -->|无冲突| J["lockAll 老人与劳务各写一行 LOCKED 时间锁"]
  J --> K["写 m2_assignment 记录 score 与 reason"]
  K --> L["建 M3 工单 回填 order_id"]
  L --> M["MATCHED 提交事务"]
  H -->|候选耗尽| N["NO_CANDIDATE 提交事务 不自动平移窗口"]
```

图中前半段是劳务侧准备、后半段是老人侧下单，按时间先后串成一条主线，并非同一次请求。时间锁由 PG16 `btree_gist` 部分排他约束做并发兜底；`@Transactional` 保证写预约、锁双方、写指派、建工单要么全成要么全回滚，不会留下孤儿时间锁。

## 三、时间窗口匹配判定

```mermaid
flowchart TD
  T1["窗口 serviceDate startTime endTime 单日左闭右开 精确到分钟 不跨日无缓冲"] --> T2["合并劳务当日可用段 Availability.merge"]
  T2 --> T3{"合并段能否完整覆盖窗口 covers"}
  T3 -->|否| T4["硬过滤淘汰该劳务"]
  T3 -->|是| T5["Visit 展开为两行 老人 ELDER 与劳务 WORKER"]
  T5 --> T6{"已释放 key 或同 key 内容变化"}
  T6 -->|是| T7["冲突 已释放发生项不可复活"]
  T6 -->|否| T8{"与已有 LOCKED 行是否重叠"}
  T8 -->|a.start 小于 b.end 且 b.start 小于 a.end| T9["12003 换下一候选"]
  T8 -->|不重叠| T10["lockAll 批次原子写入 同 key 同内容幂等通过"]
  T10 --> T11["PG16 gist 排他约束 并发双占由数据库拒绝"]
  T11 --> T12["相接允许 09:00 到 10:00 与 10:00 到 11:00 可连排 09:59 开始即冲突"]
```

时间锁按 `ownerId` 排他，不分来源类型：临时预约与长期合同竞争同一人的同一时段时先提交者有效。取消只把 `LOCKED` 改 `RELEASED`，已释放 key 记入 `releasedKeys`，不复活；已完成保留历史。撤回可用时段时若该时段正被有效占用，拒绝 12003（T11）。

## 四、候选硬过滤与打分排序

```mermaid
flowchart TD
  C1["订单服务项 serviceId 列表"] --> C2["逐项取 M1 中 ACTIVE 且具备该技能的人员"]
  C2 --> C3["对所有服务项取交集 空则无候选"]
  C3 --> C4["排除退过本预约的劳务"]
  C4 --> C5["排除可用时段不能完整覆盖窗口的劳务"]
  C5 --> C6["排除双方时间存在冲突的劳务"]
  C6 --> C7["剩余候选人"]
  C7 --> C9["R 评价 历史星级均值除以 5 无评分取 0.8 权重 50"]
  C7 --> C10["F 熟悉 与该老人共同完成数除以 3 上限 1 权重 30"]
  C7 --> C11["L 空闲 1 减去近 7 日占用分钟除以 3360 权重 20"]
  C9 --> C12["score 等于 50R 加 30F 加 20L 保留三位 HALF_UP"]
  C10 --> C12
  C11 --> C12
  C12 --> C13["排序 分数降序 负载分钟升序 workerId 升序 固定输入可复现"]
  C13 --> C14["写入 score 与 reason 可解释为什么派给此人"]
```

不使用档案 `availableSummary`，也不使用缺少授权的地址距离。预取按人员分组的时段与统计，避免在排序比较器内访问数据库。

## 五、后续分支：重试、退单、取消、结算

```mermaid
flowchart TD
  X0["已成单 MATCHED 或无人可用 NO_CANDIDATE"] --> X1{"后续动作"}
  X1 -->|NO_CANDIDATE 本人重试| X2["置 PENDING_MATCH 在原窗口重新派单"]
  X1 -->|劳务开工前退单| X3{"工单状态是否 PENDING_VISIT"}
  X3 -->|已签到| X4["拒绝 12007"]
  X3 -->|未签到| X5["取消旧工单 释放双方时间锁 指派记 RETURNED"]
  X5 --> X6["排除该劳务 用新 assignmentId 重新派单"]
  X6 --> X7["成功则 MATCHED 否则 NO_CANDIDATE 保留退单记录"]
  X1 -->|老人开工前取消| X8["取消工单 释放双方时间锁 预约置 CANCELLED"]
  X1 -->|定时扫描已完成工单| X9["按次结算 约定分钟乘预约时薪除以 60 HALF_UP 至分"]
  X9 --> X10{"履约是否异常"}
  X10 -->|正常完成| X11["RECORDED 直接入账 幂等不重复"]
  X10 -->|异常或终止| X12["PENDING 待管理员复核"]
  X12 --> X13["复核改额 ADJUSTED 或确认 RECORDED 禁止二次调整"]
  X8 --> X14["取消不结算"]
```

`GET /api/m2/settlements` 只列 `PENDING` 待复核单；全部按次结算记录另由 `SettlementQueryProvider` 按登录身份过滤提供。结算扫描周期为 `homecare.m2.billing-scan-ms`，默认 60 秒，单条失败不影响整批。

## 六、预约状态机（实际代码状态）

```mermaid
stateDiagram-v2
  [*] --> PENDING_MATCH : 新预约写入 默认状态
  PENDING_MATCH --> MATCHED : 派单成功 setActive
  PENDING_MATCH --> NO_CANDIDATE : 候选耗尽
  NO_CANDIDATE --> PENDING_MATCH : 本人 retry 显式置位
  MATCHED --> MATCHED : 劳务退单后重派成功 状态不变
  MATCHED --> NO_CANDIDATE : 劳务退单后无替代人选
  MATCHED --> CANCELLED : 老人开工前取消
  NO_CANDIDATE --> CANCELLED : 老人撤销
  PENDING_MATCH --> CANCELLED : 老人撤销
  MATCHED --> FINISHED : M3 履约完成回填 当前未写入
  CANCELLED --> [*]
  FINISHED --> [*]
```

`clearActive` 只清指派不清状态，因此退单重派成功仍是 `MATCHED`，失败才转 `NO_CANDIDATE`。`FINISHED` 是数据模型预留状态，M3 未接入前 M2 不会写入；当前可见状态为 `PENDING_MATCH` / `MATCHED` / `NO_CANDIDATE` / `CANCELLED`。

预约与指派分离。一次退单结束一条 ACTIVE 指派并记 `RETURNED`，同一预约不再给此人；重派使用新 `assignmentId`，保留来源关联。时间锁 `slot.status` 仅 `LOCKED` / `RELEASED`；结算单状态为 `RECORDED` / `PENDING` / `ADJUSTED`。资源历史保留，撤销只把 `LOCKED` 改 `RELEASED`。履约终止不自动结算。

## 七、与早期设计稿流程图的主要差异

| 早期设计稿 | 当前实现 |
|---|---|
| 从「老人预览」直接开始 | 前置「劳务发布可用时段」，含同日重叠校验与撤回时占用校验 |
| 预览与提交混为一步 | 预览只核价与试算候选数，不锁资源不建单；提交才开启事务 |
| 未体现幂等 | `requestId` 按老人唯一，载荷一致返回原结果，载荷变化 12006 |
| 「服务与技能交集」一笔带过 | 明确硬过滤四项 + `50R + 30F + 20L` 打分与同分决胜规则 |
| 「事务锁双方及建单」单节点 | 展开为 check → lockAll 双写时间锁 → 写指派 → 建工单 → 回填 order_id，PG gist 排他兜底 |
| 竞争失败回到候选判断 | 保存点语义换下一候选；候选耗尽置 `NO_CANDIDATE`，不自动平移窗口 |
| 数据源未标明 | `Controller → 领域内核 → Store → JdbcM2Store → Mapper → PostgreSQL`，内存实现仅供回归 |
| 无结算与退单细化 | 补充重试、退单重派、取消释放、按次结算与复核分支 |
