# M1 平台框架对外契约（草案 v0.1-mock）

> **维护分支**：`feat/m1-platform`（成员一）  
> **状态**：草案（用于前端壳与 8 类核心对象 Mock 原型验证；待全员完成数据建模并在 `ADR-001` 冻结技术栈后升级为 v1.0 正式契约）  
> **消费者**：M2（派单与时间窗口）、M3（双方履约）、M4（长期合同）

---

## 1. 模块前端插件接入契约（Zero-Conflict Plug-in Contract）

平台壳工程位于 `frontend/shell/`，通过 Vite `import.meta.glob('../../../modules/*/plugin.{ts,tsx}', { eager: true })` 自动发现已注册模块。  
成员二、三、四只需在各自独占目录下新增 `frontend/modules/m{2,3,4}_*/plugin.tsx` 并默认导出 `ModulePlugin` 对象，即可自动替换壳内置的 `MOCK_ADAPTER` 视图，**无需修改 `frontend/shell/` 任何文件**。

```ts
export type RoleCode = 'ELDER' | 'WORKER' | 'ADMIN';
export type ModuleId = 'm1_platform' | 'm2_dispatch' | 'm3_fulfillment' | 'm4_contract';

export interface ModuleRouteSpec {
  id: string;
  label: string;
  description: string;
  allowedRoles: RoleCode[];
  portal: RoleCode;
  order: number;
  render: (ctx: ShellRuntimeContext) => React.ReactNode;
}

export interface ModulePlugin {
  id: ModuleId;
  name: string;
  owner: string;
  branch: string;
  mode: 'LIVE' | 'MOCK_ADAPTER';
  routes: ModuleRouteSpec[];
}
```

## 2. 三角色权限矩阵草案（RBAC）

| 能力域 / 资源 | `ELDER`（老人） | `WORKER`（劳务人员） | `ADMIN`（平台管理） |
|---|---|---|---|
| 浏览服务大厅目录 (`m1:service:read`) | 允许 | 允许 | 允许 |
| 维护服务项目目录 (`m1:service:write`) | 拒绝 | 拒绝 | 允许 |
| 提交临时预约与时间窗口 (`m2:reservation:create`) | 允许（仅本人） | 拒绝 | 只读监管 |
| 维护可用时段与接单 (`m2:availability:write`) | 拒绝 | 允许（仅本人） | 只读监管 |
| 工单到达签到与完成签退 (`m3:workorder:checkin`) | 拒绝 | 允许（仅指派本人） | 拒绝 |
| 工单到达确认、完成确认与评价 (`m3:workorder:confirm`) | 允许（仅本人） | 拒绝 | 拒绝 |
| 履约异常审核与状态修正 (`m3:exception:resolve`) | 拒绝 | 拒绝 | 允许 |
| 发起/确认长期合同 (`m4:contract:confirm`) | 允许（仅本人） | 允许（仅本人） | 只读监管 |
| 查看结算记录 (`shared:settlement:read`) | 本人消费视图 | 本人收入视图 | 全局对账视图 |

## 3. 八类核心对象 Mock 实体字典（供下一步数据建模对齐）

> 说明：M1 仅对 `User`、`ServiceItem` 拥有最终维护权；其余 6 类对象在当前原型中由壳内 Mock 层按基线文档构造样张结构，最终键、基数与约束将在下一步数据建模及 M2 契约对齐中由对应负责人冻结。

| 序号 | 实体名 | 主维护者 | 候选主键 | 关键外键 / 关联方向 | 本轮 Mock 核心字段 |
|---|---|---|---|---|---|
| 1 | `User` | M1 | `userId` | — | `role`, `name`, `phone`, `status`, `address`（老人）, `skills`/`rating`/`availableRules`（劳务） |
| 2 | `ServiceItem` | M1 | `serviceId` | — | `category`, `name`, `defaultDurationMin`, `hourlyRate`, `isActive`, `description` |
| 3 | `TimeWindowSlot` | M2 | `slotId` | `ownerUserId`, `sourceId` | `ownerRole`, `date`, `startTime`, `endTime`, `occupancyType` (`CONTRACT`/`TEMP_ORDER`), `status` |
| 4 | `Reservation` | M2 | `reservationId` | `elderId`, `serviceId`, `assignedWorkerId` | `serviceDate`, `windowStart`, `windowEnd`, `requiredMinutes`, `status`, `matchScore`, `note` |
| 5 | `ServiceContract` | M4 | `contractId` | `elderId`, `workerId`, `serviceIds[]` | `startDate`, `endDate`, `weekdays[]`, `windowStart`, `windowEnd`, `monthlySalary`, `status` |
| 6 | `WorkOrder` | M3 | `orderId` | `sourceType` (`RESERVATION`/`CONTRACT`), `sourceId`, `elderId`, `workerId` | `serviceDate`, `windowStart`, `windowEnd`, `serviceNames[]`, `status`, `checkinCode`, `idempotencyKey` |
| 7 | `FulfillmentRecord` | M3 | `recordId` | `orderId` (1:1) | `checkinAt`, `elderConfirmedArrival`, `checkoutAt`, `serviceSummary`, `elderConfirmedDone`, `rating`, `reviewComment`, `exceptionReason` |
| 8 | `SettlementRecord` | M2/M4（待 ADR-002） | `settlementId` | `workerId`, `elderId`, `refId` (`orderId` 或 `contractId`) | `settlementType` (`ONCE_ORDER`/`CONTRACT_PERIOD`), `periodLabel`, `amount`, `status`, `createdAt` |
