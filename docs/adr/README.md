# 架构决策记录（ADR）

凡是影响多个模块或涉及基线文档第 13 节「尚待研究」事项的共同决定，均需在此目录沉淀为简短 ADR，并通过 `contract/align-*` 分支经小组确认后合入 `develop` / `main`。

## 评审索引

ADR-001 和 ADR-002 已接受。新提案待小组评审。

- [ADR-003 时间资源](ADR-003-time-window-semantics.md)
- [ADR-004 履约核验](ADR-004-checkin-verification.md)
- [ADR-005 派单算法](ADR-005-dispatch-algorithm.md)
- [ADR-006 合同约定](ADR-006-contract-scheduling.md)

## 初始分工

- `ADR-001-tech-stack.md`：冻结前后端语言、框架、数据库引擎与本地运行方式（由成员一牵头，全员确认）
- `ADR-002-settlement-ownership.md`：明确「结算记录」的存储归属与 M2（按次）/ M4（周期）的写入边界，避免多人维护同一事实
- `ADR-003-time-window-semantics.md`：冻结时间窗口精确语义（是否允许多项服务、最小粒度、缓冲时间、相邻边界是否算重叠）
- `ADR-004-checkin-verification.md`：冻结打卡验证方式（服务码 / 老人确认 / 可选定位）与异常处理边界
