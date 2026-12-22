import type { ModulePlugin } from '@shell/types/domain';
import { M4ContractView } from './M4ContractView';

/**
 * M4 长期合同与周期薪资插件。
 * 壳工程通过 import.meta.glob 自动发现本文件，并以 id='m4_contract' 替换内置 MOCK_ADAPTER。
 * 页面数据全部来自真实后端 /api/m4（经 Vite 代理到 127.0.0.1:8080）。
 */
const m4ContractPlugin: ModulePlugin = {
  id: 'm4_contract',
  name: '长期合同与周期薪资',
  owner: '成员四',
  branch: 'feat/m4-contract',
  mode: 'LIVE',
  summary:
    '双方协商周期条款并各投一票确认签约；生效后按周期生成发生项、占用时间资源并经 M3 幂等建单；支持改约、暂停、恢复、请假、解除、续约与月末固定薪资核算复核。',
  routes: [
    {
      id: 'm4-contract-view',
      label: '长期合同与周期计划',
      description: '协商并确认长期服务合同、查看周期日历与双方表决、核算并复核周期固定薪资',
      allowedRoles: ['ELDER', 'WORKER', 'ADMIN'],
      portal: 'SHARED',
      order: 40,
      badgeCount: (ctx) =>
        ctx.db.serviceContracts.filter(
          (contract) =>
            contract.status === 'PENDING_CONFIRM' &&
            (ctx.currentUser.role === 'ADMIN' ||
              contract.elderId === ctx.currentUser.userId ||
              contract.workerId === ctx.currentUser.userId)
        ).length,
      render: (ctx) => <M4ContractView ctx={ctx} />,
    },
  ],
};

export default m4ContractPlugin;
