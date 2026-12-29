# M3 统一工单与双方履约 · 开发任务

[团队导航](../README.md) · [开发入口](00-START-HERE.md)

按表从上到下交付。每项以对应测试的可复跑记录为完成条件，引用的 T 编号见[本模块测试表](06-test-design.md)。

| 编号 | 交付物与建议类 | 前置输入 | 读写与接口 | 通过条件 |
| --- | --- | --- | --- | --- |
| M3-01 | OrderCommandService | M2/M4 来源与锁替身 | createAll、find、cancel，初始化四类行 | T01–03 |
| M3-02 | FulfillmentService 与双端页面 | 服务器时钟、M1 | issueCode、checkIn/Out、complete | T04–07 |
| M3-03 | ExceptionService 与审核页 | 平台权限 | cases、resolve、transition | T08–09 |
| M3-04 | FulfillmentQueryService | 履约与评分 | rate、history、contractEvidence | T10–11 |

**与其他成员对齐**　12 月 15 日审查模型，12 月 22 日前核对签名和 SQL。12 月 30 日前供给真实依赖，12 月 31 日至 1 月 1 日替换 Mock。日期沿用小组排期，记录实际完成日和剩余阻塞。
