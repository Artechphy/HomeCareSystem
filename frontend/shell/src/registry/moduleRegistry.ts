import type { ModuleId, ModulePlugin } from '../types/domain';
import { FALLBACK_MOCK_PLUGINS } from '../mock/adapterModules';

interface PluginModuleExport {
  default?: ModulePlugin;
}

// 自动发现 frontend/modules/<module>/plugin.{ts,tsx}
// 成员二/三/四在各自模块目录新增 plugin.tsx 并合入 develop 后，
// 平台壳会自动用 LIVE 模块替换对应的 MOCK_ADAPTER，无需改动 frontend/shell/。
const discoveredModules = import.meta.glob<PluginModuleExport>(
  '../../../modules/*/plugin.{ts,tsx}',
  { eager: true }
);

const MODULE_ORDER: ModuleId[] = [
  'm1_platform',
  'm2_dispatch',
  'm3_fulfillment',
  'm4_contract',
];

export function resolveModulePlugins(): ModulePlugin[] {
  const byId = new Map<ModuleId, ModulePlugin>();

  for (const fallback of FALLBACK_MOCK_PLUGINS) {
    byId.set(fallback.id, fallback);
  }

  for (const mod of Object.values(discoveredModules)) {
    if (mod?.default?.id) {
      byId.set(mod.default.id, mod.default);
    }
  }

  return MODULE_ORDER.map((id) => byId.get(id)).filter(
    (p): p is ModulePlugin => Boolean(p)
  );
}
