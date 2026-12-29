# M3 统一工单与双方履约 SQL

使用全新 PostgreSQL 16 数据库。依次以 `psql -X -v ON_ERROR_STOP=1 -f` 执行 [建表](01_schema.sql)、[种子](02_seed.sql)、[检查](../../../../../../harness/tests/database/fulfillment/03_verify_constraints.sql)。检查内部回滚。脚本用于首次导入，重复使用需另建空库。M2、M4 需允许安装 btree_gist。跨模块引用仅在四份数据合并后核验。

建表脚本与 `harness/tests/contracts/database/m3_fulfillment/` 中的评审稿一致，表前缀 `m3_`，错误码段 `13000-13999`，报告图前缀 `m3_fig_`。

## 表与职责

| 表 | 职责 | 关键约束 |
|---|---|---|
| `m3_work_order` | 统一工单及来源快照（来源类型、来源单号、发生项、幂等键、载荷摘要、状态、服务码摘要） | 幂等键唯一、`(source_type, visit_id)` 唯一、同一预约仅一张未取消工单（部分唯一索引）、服务码仅待上门阶段可存在 |
| `m3_work_order_service` | 上门内容快照（服务名称与分钟） | 复合主键 `(order_id, service_id)`，分钟 1–1439 |
| `m3_fulfillment_record` | 履约凭证，建单时同步初始化 | 每单唯一；实耗由签到签退时间取整分钟推导；确认时间必须晚于签退 |
| `m3_transition` | 状态审计，仅追加 | 状态枚举受约束 |
| `m3_exception` | 异常事实与审核轨迹 | 同一工单最多一条未决异常（部分唯一索引）；裁决四字段同时为空或同时非空 |
| `m3_rating` | 完成后每单一次评价 | 主键为工单号，评分 1–5 |

## 字段字典与演示数据

- 字段语义、组合约束与演示数据 `O1`、`O2`–`O5` 见 [M3 数据模型](../../../../../../archive/design/baseline/development-design/m3-fulfillment/03-data-model.md) 与 [开发包说明](../../../../../../harness/tests/contracts/README.md)。
- 种子中的 `payload_hash` 按规范载荷数组的 SHA-256 计算，与 `backend/src/main/resources/db/fulfillment` 对应的 `PayloadHasher` 实现一致。