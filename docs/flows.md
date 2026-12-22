# 跨模块调用、幂等与失败恢复

[产品](product.md) · [实际 Java 接口](../backend/core/src/main/java/com/homecare/core/contract/visit/VisitTypes.java) · [决策](decisions.md)

## 一次上门如何定位

| 轨道 | sourceType / sourceId | visitId | planId | 幂等键 | orderId | 账单 |
|---|---|---|---|---|---|---|
| 临时 | RESERVATION / R1 | A1 | null | RESERVATION:A1 | O1 | B1，refId=O1 |
| 合同 | CONTRACT / C1 | V1 | P1 | CONTRACT:V1 | O2 | B2，refId=C1 |

Visit 的规范摘要使用 UTF-8 无空白 JSON 数组，按下例字段顺序，服务按 serviceId 升序，分钟为整数。SHA-256 取小写十六进制。数据库种子按同一规则计算。只用来源主单会丢失重派历史或合并整份合同。

```json
["RESERVATION","R1","A1",null,"U-ELDER-01","U-WORKER-01","2026-12-07","09:00","11:00",[["SVC-01",80],["SVC-02",40]]]
```

## 临时轨道

```mermaid
sequenceDiagram
 participant E as 老人
 participant D as M2 派单
 participant P as M1
 participant O as M3
 E->>D: 预览并确认报价
 D->>P: 用户、上架服务与技能
 D->>O: history
 D->>D: 开启事务，写预约和候选指派，锁双方
 D->>O: create(Visit)
 O->>D: assignment 和 holds 只读核验
 O-->>D: orderId
 D-->>E: 回填后提交
 O->>O: 核码、签退与确认
 D->>O: evidence
 D->>D: 按次结算或待复核
```

退单和签到并发时由 M3 工单行锁串行化。若签到已经成功，取消拒绝，M2 整笔回滚。退单先完成则旧码失效，旧单不可签到。未找到替代人选，保留 NO_CANDIDATE 和退单记录。M3 不得回调派单命令。

## 合同轨道

```mermaid
sequenceDiagram
 participant C as M4
 participant D as M2
 participant O as M3
 C->>D: check 全期预览
 C->>C: 最终表决，锁合同和变更，暂存发生项
 C->>D: lockAll
 alt 存在冲突
 D-->>C: 冲突日，事务回滚
 else 已占用
 C->>O: createAll
 O->>C: occurrence 比对版本与明细
 O->>D: holds 验双方
 O-->>C: 同序返回工单或抛异常
 C->>C: 全部回填后提交，否则回滚
 end
 C->>O: contractEvidence 按月核对
```

## 失败与重放

- 同一 Spring 事务管理器，编排入口 @Transactional(rollbackFor=Exception.class)，下游写服务加入现有事务。禁止内部 HTTP、REQUIRES_NEW、异步建单和吞异常。双方时间锁按全期 (serviceDate, ownerId, startTime, visitId) 全局排序。
- 建单和批量锁定以不可变 Key 关联，返回与输入同序。重复同载荷返回现有工单，已取消也不复活。未知提交结果先 find 和查来源，绝不直接释放可能已确认的资源。
- 事务内来源核验只依赖独立 Mapper 读服务。M2/M4 的 CommandService 依赖 M3 写接口，M3 只反查来源 Reader 和资源 Reader。M1 的 ContactService 可查 M3，基础 M1PlatformFacade 不依赖 M3。
- 资源冲突为 12003，合同编排翻译 14003 及日期原因。死锁、连接中断等不能伪装为无人可用。回滚后按原业务键核对，日志用 traceId、发生标识和状态，屏蔽敏感字段。
- 月末、按次任务失败可用原唯一键补跑。完成与终止由 M3 记录，M2/M4 定时读取凭证，绝不同时给同一订单发两类报酬。

## 横向资源和账目

M2 是统一资源写入方，临时预约与合同共用双方时间锁，先提交的合法安排有效。M4 必须全期预览，最终双签后全期原子建单；任何一天冲突应给出日期而且不部分占用。退单须保留原指派、工单和 RELEASED 锁的历史。按次账与月薪分表，分别由 M2、M4 写入；M1 聚合授权只读 DTO。业务规则见 [M2](business/dispatch.md)、[M4](business/contract.md)，例外处理见 [M3](business/fulfillment.md)。
