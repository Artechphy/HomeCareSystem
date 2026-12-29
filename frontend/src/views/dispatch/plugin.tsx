import type { ModulePlugin } from '@/types/domain';
import { DispatchWorkspaceView } from './DispatchWorkspaceView';

const m2DispatchPlugin: ModulePlugin = {
  id: 'm2_dispatch',
  name: '预约派单与时间窗口',
  owner: '成员二',
  branch: 'feat/m2-dispatch',
  mode: 'LIVE',
  summary: '组合预约报价、自动派单与取消重试、劳务可用时段与退单重派、双锁时间日历及按次结算监管。',
  routes: [
    {
      id: 'm2-dispatch-view',
      label: '预约派单与时间窗口',
      description: 'M2 真实接口工作面（按角色展示组合预约 / 可用时段 / 派单与双锁监管）',
      allowedRoles: ['ELDER', 'WORKER', 'ADMIN'],
      portal: 'SHARED',
      order: 22,
      render: (ctx) => <DispatchWorkspaceView ctx={ctx} />,
    },
  ],
};

export default m2DispatchPlugin;
