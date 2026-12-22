# M4 长期合同与周期薪资 · 开发任务

[团队导航](../README.md) · [开发入口](00-START-HERE.md)

按表从上到下交付。每项以对应测试的可复跑记录为完成条件，引用的 T 编号见[本模块测试表](06-test-design.md)。

| 编号 | 交付物与建议类 | 前置输入 | 读写与接口 | 通过条件 |
| --- | --- | --- | --- | --- |
| M4-01 | AgreementService 与条款页 | M1 身份技能 | 合同、版本、变更、表决 | T01、11 |
| M4-02 | ScheduleExpander 与预览 | 双方条款 | 周月日历、短月 | T02 |
| M4-03 | ActivationService | M2 和 M3 替身 | occurrence、lockAll、createAll | T01、03–04 |
| M4-04 | ChangeService 与日历 | 真实取消与释放 | 版本切换及续约 | T05–07 |
| M4-05 | PayrollService 与复核 | M3 凭证 | period_settlement、adjustment 和查询提供方 | T08–10 |

**与其他成员对齐**　12 月 15 日审查模型，12 月 22 日前核对签名和 SQL。12 月 30 日前供给真实依赖，12 月 31 日至 1 月 1 日替换 Mock。日期沿用小组排期，记录实际完成日和剩余阻塞。
