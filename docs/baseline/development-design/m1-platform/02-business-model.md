# M1 平台框架 · 业务过程与状态

[团队导航](../README.md) · [开发入口](00-START-HERE.md) · [数据模型](03-data-model.md)

## 三端分流

```mermaid
flowchart LR
  A[健康与模块探测] --> B[登录并加载本人权限]
  B --> C[老人大厅]
  B --> D[劳务工作台]
  B --> E[管理后台]
  C --> F[预约及合同]
  D --> G[技能和可用时段]
  E --> H[目录账号与例外审核]
  C & D & E --> I[授权后的工单与结算]
```

## 认证与账号

```mermaid
stateDiagram-v2
  [*] --> Anonymous
  Anonymous --> SignedIn: 登录成功
  SignedIn --> ReadOnly: 账号 PAUSED
  ReadOnly --> SignedIn: 账号 ACTIVE
  SignedIn --> Anonymous: 过期或退出
  ReadOnly --> Anonymous: 过期或退出
```

JWT 用于辨认身份。每次请求重新查角色和状态，敏感读与业务写要求 ACTIVE。暂停后不自动取消历史工单，平台从当日待办协调。切换账号重新拉取 me、菜单和受限列表。目录从上架切换下架仅阻止新分配，保留历史快照。
