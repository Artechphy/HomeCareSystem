# 第 6 章 过程建模（Process Modeling）

> **归属模块**：M1 平台框架设计（成员一牵头，对齐 M1–M4 全系统过程视图）  
> **对应课程报告章节**：第 6 章（上下文 DFD、功能分解图、事件表与事件图、系统 DFD、核心数据结构定义）  
> **上游一致基线**：[总体架构基线](../../../design/baseline/overall-architecture.md) · [产品需求文档 PRD v1.0](04-product-requirements-prd.md) · [第 5 章数据建模](03-data-modeling.md) · [跨模块共享契约](../../../../docs/contracts/shared/shared-contract.md)

---

## 6.1 上下文数据流图（Context DFD）

上下文 DFD 将“居家养老服务管理系统（安居照护）”视为单一加工 `0`，明确其与三类外部实体（老人、劳务人员、平台管理人员）之间的全部信息流边界；严格遵循基线约束，不引入家属代办、医疗机构或外部银行支付网关。

```mermaid
flowchart LR
    E["外部实体：老人 (ELDER)"]
    W["外部实体：劳务人员 (WORKER)"]
    A["外部实体：平台管理人员 (ADMIN)"]
    P0(("0<br/>居家养老服务管理系统<br/>(安居照护)"))

    E -->|"DF01 登录凭证 / 个人档案维护"| P0
    E -->|"DF02 服务检索 / 临时预约窗口请求"| P0
    E -->|"DF03 合同条款确认 / 变更申请"| P0
    E -->|"DF04 到达确认 / 完成确认 / 评分与异议"| P0
    P0 -->|"DF05 服务目录 / 上门签到服务码 / 排期视图"| E
    P0 -->|"DF06 派单结果 / 履约进展 / 消费结算明细"| E

    W -->|"DF07 登录凭证 / 技能与可接单摘要"| P0
    W -->|"DF08 合同条款确认 / 服务码签到与签退记录"| P0
    P0 -->|"DF09 统一工单任务 / 时间占用表"| W
    P0 -->|"DF10 评价反馈 / 按次与周期结算明细"| W

    A -->|"DF11 服务项目维护 / 用户状态管控"| P0
    A -->|"DF12 履约异常审核裁决 / 周期生单触发"| P0
    P0 -->|"DF13 双轨运营概览 / 权限矩阵 / 异常待审队列"| A
    P0 -->|"DF14 全局履约台账 / 跨轨结算对账视图"| A
```

**图 6-1（`m1_fig_context_dfd`）居家养老服务管理系统上下文数据流图（0 层 DFD）**

---

## 6.2 功能分解图（Functional Decomposition Diagram）

按照四人纵向模块化单体划分，将系统总加工 `0` 逐层分解为 4 个一级业务子系统与 16 项二级核心功能，与 PRD 第 4 章用例（`UC-01`–`UC-15`）及第 5 章数据表一一对应。

```mermaid
flowchart TD
    ROOT["0 居家养老服务管理系统"]

    ROOT --> M1["1.0 平台框架与权限子系统 (M1)"]
    ROOT --> M2["2.0 预约派单与时间窗口子系统 (M2)"]
    ROOT --> M3["3.0 统一工单与双方履约子系统 (M3)"]
    ROOT --> M4["4.0 长期合同与周期任务子系统 (M4)"]

    M1 --> M1_1["1.1 身份登录与 JWT/RBAC 鉴权 (UC-01)"]
    M1 --> M1_2["1.2 线上服务大厅目录浏览与维护 (UC-02/14)"]
    M1 --> M1_3["1.3 三类用户档案与劳务技能管理 (UC-05/15)"]
    M1 --> M1_4["1.4 平台模块挂载与运营监管看板 (UC-15)"]

    M2 --> M2_1["2.1 共享时间窗口查询与冲突校验 (UC-04)"]
    M2 --> M2_2["2.2 临时预约硬约束过滤与软约束排序 (UC-03)"]
    M2 --> M2_3["2.3 双方时间资源原子锁定与取消释放 (UC-03)"]
    M2 --> M2_4["2.4 按次报酬结算记录生成与查询 (UC-12)"]

    M3 --> M3_1["3.1 统一工单幂等创建与来源互斥校验 (UC-06)"]
    M3 --> M3_2["3.2 服务码到达签到与老人到达确认 (UC-07)"]
    M3 --> M3_3["3.3 完成签退、老人确认与星级评价 (UC-08)"]
    M3 --> M3_4["3.4 履约异议提报与平台异常审结 (UC-09)"]

    M4 --> M4_1["4.1 长期合同意向协商与双方确认生效 (UC-10)"]
    M4 --> M4_2["4.2 周期排期版本管理与冲突重验 (UC-11/13)"]
    M4 --> M4_3["4.3 合同周期工单自动幂等展开 (UC-11)"]
    M4 --> M4_4["4.4 合同暂停/解除与固定周期薪资结算 (UC-13)"]
```

**图 6-2（`m1_fig_fdd`）居家养老服务管理系统功能分解图**

---

## 6.3 业务事件表与事件图（Event Table & Event Diagram）

### 6.3.1 系统核心事件表（表 6-1）

| 事件编号 | 事件名称 | 触发源 / 类型 | 触发输入数据 | 响应加工 | 输出结果 / 数据存储变化 |
|---|---|---|---|---|---|
| `EV-01` | 用户登录与身份鉴权 | 外部（三方用户） | 账号/手机号、密码 | `1.1` 身份认证与上下文校验 | 签发 JWT 令牌与角色权限集；读 `m1_user`、`sys_user_credential` |
| `EV-02` | 管理员维护服务项目目录 | 外部（管理员） | 服务分类、名称、时长、参考时薪、上下架态 | `1.2` 服务目录维护 | 写 `m1_service_item`；老人大厅立即可见或隐藏（保留历史只读 ID） |
| `EV-03` | 劳务人员更新技能或管理员切换账号状态 | 外部（劳务/管理员） | 技能服务 ID 集 / 账号状态 `ACTIVE/PAUSED` | `1.3` 用户档案与技能维护 | 事务写 `m1_worker_skill` 或更新 `m1_user.status` |
| `EV-04` | 老人提交临时服务预约窗口 | 外部（老人） | `serviceId`、日期、窗口起止、所需时长 | `2.2` + `2.3` 派单匹配与原子锁窗 | 校验 `m1_service_item`/`m1_worker_skill`；写 `m2_reservation`、`m2_time_window_slot`；触发 `3.1` 建临时工单 |
| `EV-05` | 劳务人员上门服务码签到 | 外部（劳务） | `orderId`、4 位 `checkinCode` | `3.2` 到达签到核验 | 更新 `m3_work_order.status = IN_SERVICE`，写 `m3_fulfillment_record.checkin_at` |
| `EV-06` | 劳务签退与老人确认完成评价 | 外部（劳务→老人） | 服务结果摘要 / 1–5 星评分与评语 | `3.3` 完成签退与双方确认 | 更新 `m3_work_order.status = COMPLETED`；若来源为 `RESERVATION` 触发 `2.4` 写 `m2_once_settlement` |
| `EV-07` | 老人提出异议与管理员异常审结 | 外部（老人→管理员） | 异议原因 / 审核裁决与说明 | `3.4` 异常审结闭环 | 状态 `EXCEPTION` 转 `PENDING_CONFIRM` 或 `TERMINATED`，记录 `resolution_note` |
| `EV-08` | 双方确认长期合同生效 | 外部（老人+劳务） | `contractId`、条款确认标志 | `4.1` 合同确认生效 | 调 `2.1/2.3` 锁首期窗口、调 `3.1` 幂等建首期工单；写 `m4_service_contract`、`m4_recurring_plan` |
| `EV-09` | 到达周期工单滚窗生成时点 | 时间事件（定时/管理员触发） | 滚动窗口日期区间 | `4.3` 周期计划展开 | 按幂等键调 `2.3` 占窗与 `3.1` 建 `CONTRACT` 工单（重复执行 0 冗余） |
| `EV-10` | 到达合同周期薪资结算时点 | 时间事件（月末/结算期） | 合同 ID、结算期起止 | `4.4` 周期薪资汇总 | 读 `m3_fulfillment_record` 履约凭证，写 `m4_period_settlement`（按合同+结算期防重） |

### 6.3.2 系统事件响应图（图 6-3）

```mermaid
flowchart LR
    subgraph EXT["外部触发事件"]
        E1["EV-01 登录鉴权"]
        E2["EV-02/03 目录与人员治理"]
        E3["EV-04 临时预约下单"]
        E4["EV-05/06 签到签退与评价"]
        E5["EV-07 异议与异常审结"]
        E6["EV-08 长期合同双方确认"]
    end

    subgraph TMP["时间触发事件"]
        T1["EV-09 周期排期滚窗生单"]
        T2["EV-10 合同结算期薪资统计"]
    end

    E1 --> P1["1.1 认证与 RBAC"]
    E2 --> P2["1.2/1.3 平台目录与用户"]
    E3 --> P3["2.0 约束匹配与锁窗"]
    E4 --> P4["3.2/3.3 统一打卡履约"]
    E5 --> P5["3.4 异常审结"]
    E6 --> P6["4.1 合同生效与锁窗"]
    T1 --> P7["4.3 幂等周期生单"]
    T2 --> P8["4.4 周期薪资结算"]

    P3 -->|"创建 RESERVATION 工单"| P4
    P6 -->|"创建首期 CONTRACT 工单"| P4
    P7 -->|"创建周期 CONTRACT 工单"| P4
    P4 -->|"按次履约凭证"| S1["2.4 按次结算"]
    P4 -->|"周期履约凭证"| P8
```

**图 6-3（`m1_fig_event_diagram`）居家养老服务管理系统事件响应图**

---

## 6.4 系统数据流图（System DFD：1 层系统图 & M1 2 层细化图）

### 6.4.1 系统 1 层 DFD（跨四模块数据流与数据存储）

```mermaid
flowchart TD
    ELDER["老人 (ELDER)"]
    WORKER["劳务人员 (WORKER)"]
    ADMIN["平台管理员 (ADMIN)"]

    P1(("1.0<br/>平台框架与权限<br/>(M1)"))
    P2(("2.0<br/>派单与时间窗口<br/>(M2)"))
    P3(("3.0<br/>统一工单与履约<br/>(M3)"))
    P4(("4.0<br/>长期合同与周期任务<br/>(M4)"))

    D1[("D1 平台基础库<br/>m1_user / profile / service_item / worker_skill / sys_user_credential")]
    D2[("D2 预约与时间资源库<br/>m2_reservation / m2_time_window_slot / m2_once_settlement")]
    D3[("D3 工单与履约库<br/>m3_work_order / m3_fulfillment_record")]
    D4[("D4 合同与周期薪资库<br/>m4_service_contract / m4_recurring_plan / m4_period_settlement")]

    ELDER <-->|"登录/浏览目录/档案"| P1
    WORKER <-->|"登录/技能与档案"| P1
    ADMIN <-->|"目录上下架/账号管控/运营看板"| P1
    P1 <-->|"唯一读写"| D1

    ELDER <-->|"临时预约/窗口冲突反馈"| P2
    P1 -->|"只读契约: 用户/角色/服务/技能"| P2
    P2 <-->|"唯一读写"| D2
    P2 -->|"统一建单请求 (RESERVATION)"| P3

    ELDER <-->|"到达确认/完成评价/异议"| P3
    WORKER <-->|"签到/签退/服务摘要"| P3
    ADMIN <-->|"异常审结裁决"| P3
    P1 -->|"只读契约: 参与者身份与权限上下文"| P3
    P3 <-->|"唯一读写"| D3
    P3 -->|"履约完成与评价只读凭证"| P2
    P3 -->|"合同履约与异常只读凭证"| P4

    ELDER <-->|"合同条款确认/变更"| P4
    WORKER <-->|"合同条款确认/周期薪资查询"| P4
    P1 -->|"只读契约: 用户/服务目录"| P4
    P4 <-->|"共享时间窗口校验与原子占用/释放"| P2
    P4 -->|"统一建单请求 (CONTRACT + idempotencyKey)"| P3
    P4 <-->|"唯一读写"| D4
```

**图 6-4（`m1_fig_system_dfd_l1`）系统 1 层数据流图（严格体现“单写手、只读契约跨模块流转”）**

### 6.4.2 M1 平台框架 2 层 DFD（细化加工 `1.0`）

```mermaid
flowchart LR
    U["三方用户"]
    ADM["平台管理员"]
    DOWN["下游模块 (M2/M3/M4)"]

    P11(("1.1<br/>认证签发与<br/>RBAC 鉴权"))
    P12(("1.2<br/>服务目录浏览<br/>与上下架管理"))
    P13(("1.3<br/>用户档案与<br/>劳务技能维护"))
    P14(("1.4<br/>跨模块只读门面<br/>与运营概览"))

    DS1[("D1.1 sys_user_credential")]
    DS2[("D1.2 m1_user / elder_profile / worker_profile")]
    DS3[("D1.3 m1_service_item")]
    DS4[("D1.4 m1_worker_skill")]

    U -->|"登录账号与密码"| P11
    P11 -->|"验密查询"| DS1
    P11 -->|"核验实时角色与 ACTIVE 状态"| DS2
    P11 -->|"签发 JWT + AuthContext"| U
    P11 -->|"注入 UserPrincipal / 401·403 拦截"| P12
    P11 -->|"注入 UserPrincipal / 401·403 拦截"| P13

    U -->|"按分类浏览上架服务"| P12
    ADM -->|"新增/编辑/上下架服务"| P12
    P12 <-->|"读写目录"| DS3

    U -->|"本人档案/技能更新"| P13
    ADM -->|"查看全局用户/切换 ACTIVE·PAUSED"| P13
    P13 <-->|"读写档案"| DS2
    P13 -->|"校验服务 ID 存在性"| DS3
    P13 <-->|"原子替换技能映射"| DS4

    DS2 -->|"用户摘要"| P14
    DS3 -->|"服务目录与历史只读项"| P14
    DS4 -->|"按技能筛选劳务"| P14
    P14 -->|"M1PlatformFacade / 只读 HTTP 契约"| DOWN
    P14 -->|"用户/目录/模块统计"| ADM
```

**图 6-5（`m1_fig_m1_dfd_l2`）M1 平台框架与权限子系统 2 层细化数据流图**

---

## 6.5 核心数据结构定义（Data Dictionary for Process Flows）

依据 [shared-contract.md](../../../../docs/contracts/shared/shared-contract.md) 与 [data-model-alignment.md](../../../../docs/contracts/platform/data-model-alignment.md)，定义跨加工流转的核心数据结构（采用标准代数表示法：`=` 定义、`+` 组合、`{}` 重复、`[]` 枚举选择、`()` 可选）：

| 数据结构名 | 流转位置 | 结构定义与约束说明 |
|---|---|---|
| `ApiEnvelope` | 全部 HTTP 接口响应 | `= code + message + (data) + timestamp + traceId`；`code=0` 成功，`10000–14999` 按模块分段错误码 |
| `AuthSession` | `1.1` → 三方客户端 | `= token + expiresAt + UserProfile + {PermissionCode}`；令牌采用 HMAC-SHA256 签名，请求头携带 `Authorization: Bearer <token>` |
| `UserPrincipal` | `1.1` → 各业务加工 | `= userId + role[ELDER\|WORKER\|ADMIN] + status[ACTIVE\|PAUSED] + {PermissionCode}`；严禁来自前端请求体 |
| `UserProfile` | `1.3` ↔ `D1.2` / `1.4` | `= userId + role + name + phone + status + (age + address + emergencyNote) + (rating + completedOrders + availableSummary + {serviceId})` |
| `ServiceCatalogItem` | `1.2` ↔ `D1.3` / `1.4` | `= serviceId + category[保洁整理\|衣物洗护\|居家做饭\|日常协助] + name + defaultDurationMin + hourlyRate + isActive + description` |
| `DispatchRequest` | 老人 → `2.2` | `= elderId(from AuthContext) + serviceId + serviceDate + windowStart + windowEnd + requiredMinutes + (note)` |
| `UnifiedWorkOrderCmd` | `2.3` / `4.3` → `3.1` | `= idempotencyKey + sourceType[RESERVATION\|CONTRACT] + sourceId + elderId + workerId + {serviceId} + serviceDate + windowStart + windowEnd` |
| `SettlementRecordDTO` | `2.4` / `4.4` → 展示聚合 | `= settlementId + settlementType[ONCE_ORDER\|CONTRACT_PERIOD] + refId + elderId + workerId + periodLabel + amount + status[PENDING\|RECORDED\|ADJUSTED] + createdAt` |

---

## 6.6 与前后章节的一致性自检

- **与第 4 章用例一致**：`1.1–4.4` 全部 16 个二级加工完整覆盖 `UC-01` 至 `UC-15`，无孤立功能或悬空数据流。
- **与第 5 章数据模型一致**：`D1–D4` 四个逻辑数据存储精确映射至 `m1_*`（含 `sys_user_credential`）、`m2_*`、`m3_*`、`m4_*` 四组物理表，体现物理分库/前缀单写隔离。
- **与第 8 章架构与代码一致**：`1.1` 认证鉴权直接对应 `backend/core` 的 `JwtTokenService` + `AuthInterceptor`，`1.4` 跨模块门面直接对应 `com.homecare.core.contract.M1PlatformFacade`。
