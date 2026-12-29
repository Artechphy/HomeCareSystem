# M2 预约派单与时间窗口 · 业务过程与状态

[团队导航](../README.md) · [开发入口](00-START-HERE.md) · [数据模型](03-data-model.md)

```mermaid
flowchart TD
 A[老人预览] --> B[服务与技能交集]
 B --> C[筛完整可用时间与冲突]
 C --> D[确定性排序]
 D --> E{还有候选}
 E -->|有| F[事务锁双方及建单]
 F -->|劳务竞争失败| E
 F -->|成功| G[确认安排]
 E -->|无| H[保留需求等老人选择]
 G -->|开工前退单| I[取消旧单释放并排除此人]
 I --> B
```

```mermaid
stateDiagram-v2
 [*] --> PENDING_MATCH
 PENDING_MATCH --> MATCHED: 原子建单成功
 PENDING_MATCH --> NO_CANDIDATE: 候选耗尽
 NO_CANDIDATE --> PENDING_MATCH: 本人重试
 MATCHED --> PENDING_MATCH: 退单
 MATCHED --> FINISHED: 完成或终止
 MATCHED --> CANCELLED: 开工前取消
 NO_CANDIDATE --> CANCELLED: 撤销
 PENDING_MATCH --> CANCELLED: 撤销
```

预约与指派分离。一次退单结束一条 ACTIVE 指派，记录 RETURNED，之后同一预约不得再给此人。主动取消置 CANCELLED，完结置 FINISHED。履约终止不自动结算。资源历史保留，撤销只把 LOCKED 改 RELEASED。
