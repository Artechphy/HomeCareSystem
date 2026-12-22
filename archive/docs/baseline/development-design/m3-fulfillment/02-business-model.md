# M3 统一工单与双方履约 · 业务过程与状态

[团队导航](../README.md) · [开发入口](00-START-HERE.md) · [数据模型](03-data-model.md)

```mermaid
sequenceDiagram
 participant S as 来源模块
 participant M as 工单服务
 participant E as 老人
 participant W as 劳务
 participant A as 平台
 S->>M: 传 Visit 与锁定依据
 M-->>S: 返回 orderId
 E->>M: 当天申请短期服务码
 E-->>W: 现场出示
 W->>M: 输入并签到
 W->>M: 提交服务内容并签退
 alt 认可
 E->>M: 确认完成，可另作评价
 else 有异议
 E->>M: 填写异议
 A->>M: 审核恢复待确认或终止
 end
 S->>M: 读取履约凭证
```

```mermaid
stateDiagram-v2
 [*] --> PENDING_VISIT
 PENDING_VISIT --> IN_SERVICE: 核码
 PENDING_VISIT --> CANCELLED: 来源方撤销
 PENDING_VISIT --> EXCEPTION: 缺勤或漏签
 IN_SERVICE --> PENDING_CONFIRM: 正常签退
 IN_SERVICE --> EXCEPTION: 履约异常
 PENDING_CONFIRM --> COMPLETED: 老人确认
 PENDING_CONFIRM --> EXCEPTION: 异议
 EXCEPTION --> PENDING_CONFIRM: 审核且凭证齐全
 EXCEPTION --> TERMINATED: 终止
```

## 完整转换矩阵

|当前状态|允许的动作、发起人和结果|
|---|---|
|PENDING_VISIT|本人老人取码不迁移。指派人员核码进入 IN_SERVICE。来源模块取消到 CANCELLED。未到达或漏签转 EXCEPTION|
|IN_SERVICE|指派人签退到 PENDING_CONFIRM，异常报告或偏差签退到 EXCEPTION|
|PENDING_CONFIRM|本人老人确认到 COMPLETED，双方或平台报异常到 EXCEPTION|
|EXCEPTION|管理员有有效签到签退及说明可转 PENDING_CONFIRM，不能继续则 TERMINATED|
|COMPLETED|仅本人老人一次评价，状态不变|
|CANCELLED、TERMINATED|只读，已取消重放取消可返回成功|

其余迁移一律拒绝。平台不代替老人确认。缺失凭证保留空值与原因，首版不补造历史时刻。
