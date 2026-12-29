# 跨模块接口与责任

查实际 HTTP 路径和参数看 [Controller](../../backend/src/main/java/com/homecare/controller/)，查 Java 调用看[平台契约](../../backend/src/main/java/com/homecare/contract/)和[跨模块接口](../../backend/src/main/java/com/homecare/contract/visit/)。业务顺序与事务边界见[流程](../flows.md)。表结构由各模块 [SQL](../../backend/src/main/resources/db/) 维护。

| 提供方 | 维护内容 | 说明 |
|---|---|---|
| M1 平台 | 登录身份、权限、目录和授权资料 | [平台契约](platform/platform-contract.md) |
| M2 派单 | 可用段、临时预约、双方时间锁和按次账 | [业务规则](../business/dispatch.md) · ReservationFacade、TimeResourceFacade |
| M3 履约 | 工单、履约记录和争议 | [履约契约](fulfillment/fulfillment-contract.md) |
| M4 合同 | 长期合同、排期、周期账和复核 | [合同与月薪](agreement/contract-payroll.md) |

各模块独立写入本域数据。跨域调用使用公共接口，变更字段、枚举、状态语义前需与提供方和消费方对齐。分支和修改范围按[协作手册](../git-branch-handbook.md)执行。

[共享规范](shared/shared-contract.md)记录约定。[早期开发包](../../harness/tests/contracts/README.md)用于参考与独立验证，包含参考 SQL 和替身。实际模块接通情况见[验证证据](../../harness/evidence/README.md)。图表编号由[报告总账](../../report/assets/figure-table-registry.md)维护。

## 路由、表名及错误码约定

| 模块 | API 路由前缀 | 数据库表前缀 | 错误码段 |
|---|---|---|---|
| 共享底座 | `/api/common/*` | `sys_*`（由 M1 维护） | `10000 - 10999` |
| 成员一（平台框架） | `/api/m1/*` | `m1_*` | `11000 - 11999` |
| 成员二（派单与窗口） | `/api/m2/*` | `m2_*` | `12000 - 12999` |
| 成员三（双方履约） | `/api/m3/*` | `m3_*` | `13000 - 13999` |
| 成员四（长期合同） | `/api/m4/*` | `m4_*` | `14000 - 14999` |
