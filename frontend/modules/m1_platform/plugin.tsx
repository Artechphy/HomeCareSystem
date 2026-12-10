import type { ModulePlugin } from '@shell/types/domain';
import { AdminConsoleView } from './AdminConsoleView';
import { DataModelView } from './DataModelView';
import { ElderHallView } from './ElderHallView';
import { WorkerDeskView } from './WorkerDeskView';

const m1PlatformPlugin: ModulePlugin = {
  id: 'm1_platform',
  name: '平台框架设计',
  owner: '成员一',
  branch: 'feat/m1-platform',
  mode: 'LIVE',
  summary: '已作为首个 LIVE 插件接入壳工程，承载三端入口、权限守卫、服务大厅及 8 类对象 Mock 数据视图。',
  routes: [
    {
      id: 'm1-elder-hall',
      label: '老人端 · 服务大厅',
      description: '老人浏览服务目录、查看自主时间窗口并发起临时预约',
      allowedRoles: ['ELDER'],
      portal: 'ELDER',
      order: 10,
      render: (ctx) => <ElderHallView ctx={ctx} />,
    },
    {
      id: 'm1-worker-desk',
      label: '劳务端 · 工作台',
      description: '劳务人员承接统一工单、服务码签到签退与收入查看',
      allowedRoles: ['WORKER'],
      portal: 'WORKER',
      order: 11,
      render: (ctx) => <WorkerDeskView ctx={ctx} />,
    },
    {
      id: 'm1-admin-console',
      label: '平台管理后台',
      description: '服务项目上下架、双轨运营概览与三角色权限矩阵',
      allowedRoles: ['ADMIN'],
      portal: 'ADMIN',
      order: 12,
      render: (ctx) => <AdminConsoleView ctx={ctx} />,
    },
    {
      id: 'm1-data-model',
      label: 'Mock 数据视图 & 建模台',
      description: '审阅 8 类核心对象实时数据、字段主外键与 API JSON 样本',
      allowedRoles: ['ELDER', 'WORKER', 'ADMIN'],
      portal: 'SHARED',
      order: 90,
      render: (ctx) => <DataModelView ctx={ctx} />,
    },
  ],
};

export default m1PlatformPlugin;
