# M4 长期合同与周期薪资 · 业务过程与状态

[团队导航](../README.md) · [开发入口](00-START-HERE.md) · [数据模型](03-data-model.md)

```mermaid
flowchart TD
 A[发起并确认条款] --> B[展示全期与跳过月份]
 B --> C{对方同意}
 C -->|否| R[拒绝并保留记录]
 C -->|是| D[逐日生成发生项]
 D --> E[共享双锁]
 E --> F[批量工单]
 F --> G[生效]
 E -->|冲突| H[整批回滚]
 F -->|失败| H
 G --> I[按月核对履约与差异]
```

```mermaid
stateDiagram-v2
 [*] --> PENDING_CONFIRM
 PENDING_CONFIRM --> ACTIVE: 全期成功
 PENDING_CONFIRM --> REJECTED: 拒签
 ACTIVE --> ACTIVE: 改约或请假
 ACTIVE --> PAUSED: 双方暂停
 PAUSED --> ACTIVE: 重排恢复
 ACTIVE --> TERMINATED: 解除
 PAUSED --> TERMINATED: 解除
 ACTIVE --> EXPIRED: 期满
 PAUSED --> EXPIRED: 期满
```

变更请求有独立 PENDING、ACCEPTED、REJECTED 状态。每一合同仅一条待决请求，提案不改当前合同。对方反对写拒绝结果，旧签名不能复用。续约通过 renewedFrom 指向原合同，另走双方确认。期满不覆盖提前解除。
