# M2 预约派单与时间窗口 · 开发任务

[团队导航](../README.md) · [开发入口](00-START-HERE.md)

按表从上到下交付。每项以对应测试的可复跑记录为完成条件，引用的 T 编号见[本模块测试表](06-test-design.md)。

| 编号 | 交付物与建议类 | 前置输入 | 读写与接口 | 通过条件 |
| --- | --- | --- | --- | --- |
| M2-01 | TimeResourceService 与日历 | M1 人员、DDL | availability、slot、lockAll/release | T03–05、11 |
| M2-02 | CandidateRanker 与预约向导 | M1 服务、M3 history | quote、reserve、reservation_service | T01–02、06、10 |
| M2-03 | DispatchService 与监管页 | M3 建单替身 | assignment、重派、取消 | T04、07–08 |
| M2-04 | OnceBillingService 与复核 | M3 evidence | 写 once_settlement，实现查询提供方 | T09 |

**与其他成员对齐**　12 月 15 日审查模型，12 月 22 日前核对签名和 SQL。12 月 30 日前供给真实依赖，12 月 31 日至 1 月 1 日替换 Mock。日期沿用小组排期，记录实际完成日和剩余阻塞。
