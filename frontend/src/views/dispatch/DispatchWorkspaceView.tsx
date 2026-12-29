import type { ShellRuntimeContext } from '@/types/domain';
import {
  AdminDispatchView,
  ElderServicesView,
  WorkerCalendarView,
} from '@/views/platform/PortalSubViews';

/**
 * M2 派单与时间资源真实工作面（LIVE 插件）：
 * 取代历史 MOCK_ADAPTER 兜底，按当前登录角色展示真实 /api/m2 业务视图。
 */
export function DispatchWorkspaceView({ ctx }: { ctx: ShellRuntimeContext }) {
  switch (ctx.currentUser.role) {
    case 'ELDER':
      return <ElderServicesView ctx={ctx} />;
    case 'WORKER':
      return <WorkerCalendarView ctx={ctx} />;
    case 'ADMIN':
      return <AdminDispatchView ctx={ctx} />;
  }
}
