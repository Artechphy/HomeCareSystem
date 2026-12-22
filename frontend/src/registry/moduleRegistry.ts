import type { ModuleId, ModulePlugin } from '../types/domain';
import { FALLBACK_MOCK_PLUGINS } from '../mock/adapterModules';

interface PluginModuleExport {
  default?: ModulePlugin;
}

// 自动发现业务视图插件，真实插件覆盖同 ID 的演示适配器。
const discoveredModules = import.meta.glob<PluginModuleExport>(
  '../views/*/plugin.{ts,tsx}',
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
