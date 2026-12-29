# M2 预约派单与时间窗口 SQL

使用全新 PostgreSQL 16 数据库。依次以 psql -X -v ON_ERROR_STOP=1 -f 执行 [建表](01_schema.sql)、[种子](02_seed.sql)、[检查](../../../../../../harness/tests/database/dispatch/03_verify_constraints.sql)。检查内部回滚。脚本用于首次导入，重复使用需另建空库。M2、M4 需允许安装 btree_gist。跨模块引用仅在四份数据合并后核验。

[字段字典](../../../../../../archive/design/baseline/development-design/m2-dispatch/03-data-model.md) · [组合导入](../../../../../../harness/tests/contracts/database/import.sql) · [测试指南](../../../../../../README.md)
