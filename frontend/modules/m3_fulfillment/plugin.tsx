import type { ModulePlugin } from '@shell/types/domain';
import { FulfillmentView } from './FulfillmentView';

/**
 * M3 服务双方的履约设计插件。
 * 壳工程通过 import.meta.glob 自动发现本文件，并以 id='m3_fulfillment' 替换内置 MOCK_ADAPTER。
 * 页面数据全部来自真实后端 /api/m3（经 Vite 代理到 127.0.0.1:8080）。
 */
const m3FulfillmentPlugin: ModulePlugin = {
  id: 'm3_fulfillment',
  name: '服务双方的履约设计',
  owner: '成员三',
  branch: 'feat/m3-fulfillment',
  mode: 'LIVE',
  summary:
    '统一工单履约流：老人签发服务码并确认评价，劳务凭码签到/签退，平台处理异常事实与裁决，全流程仅追加审计。',
  routes: [
    {
      id: 'm3-fulfillment-view',
      label: '统一工单与履约确认',
      description: '查看所有来源工单的签到、签退、确认、评价与异常流转',
      allowedRoles: ['ELDER', 'WORKER', 'ADMIN'],
      portal: 'SHARED',
      order: 30,
      badgeCount: (ctx) =>
        ctx.db.workOrders.filter((workOrder) => {
          if (ctx.currentUser.role === 'ELDER') {
            return workOrder.elderId === ctx.currentUser.userId && workOrder.status === 'PENDING_CONFIRM';
          }
          if (ctx.currentUser.role === 'ADMIN') return workOrder.status === 'EXCEPTION';
          return workOrder.workerId === ctx.currentUser.userId && workOrder.status === 'PENDING_VISIT';
        }).length,
      render: (ctx) => <FulfillmentView ctx={ctx} />,
    },
  ],
};

export default m3FulfillmentPlugin;