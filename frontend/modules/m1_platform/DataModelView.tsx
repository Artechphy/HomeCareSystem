import { useMemo, useState } from 'react';
import { Copy, Database, Download, Layers, RotateCcw } from 'lucide-react';
import { ENTITY_SCHEMA_CATALOG } from '@shell/mock/seedData';
import { resolveModulePlugins } from '@shell/registry/moduleRegistry';
import type { MockDatabase, ShellRuntimeContext } from '@shell/types/domain';

type ViewMode = 'TABLE' | 'SCHEMA' | 'API_JSON';

export function DataModelView({ ctx }: { ctx: ShellRuntimeContext }) {
  const { db, actions, notify } = ctx;
  const [selectedEntityKey, setSelectedEntityKey] = useState<keyof MockDatabase>('users');
  const [viewMode, setViewMode] = useState<ViewMode>('TABLE');

  const plugins = useMemo(() => resolveModulePlugins(), []);
  const selectedMeta =
    ENTITY_SCHEMA_CATALOG.find((e) => e.key === selectedEntityKey) ?? ENTITY_SCHEMA_CATALOG[0];
  const rows = db[selectedEntityKey] as unknown as Record<string, unknown>[];

  const apiEnvelope = useMemo(
    () => ({
      code: 0,
      message: 'ok',
      meta: {
        entity: selectedMeta.englishName,
        maintainer: selectedMeta.maintainer,
        candidatePrimaryKey: selectedMeta.candidatePk,
        candidateForeignKeys: selectedMeta.candidateFks,
        total: rows.length,
        stage: 'DESIGN_MOCK_ONLY',
      },
      data: rows,
    }),
    [rows, selectedMeta]
  );

  const copyCurrentJson = async () => {
    try {
      await navigator.clipboard.writeText(JSON.stringify(apiEnvelope, null, 2));
      notify(`已复制 ${selectedMeta.displayName} 的标准 API Mock JSON`, 'success');
    } catch {
      notify('浏览器未授予剪贴板权限，请直接选中下方 JSON 文本复制。', 'error');
    }
  };

  const downloadFullSnapshot = () => {
    const payload = {
      schemaVersion: '0.1.0-design-mock',
      exportedAt: new Date().toISOString(),
      entities: ENTITY_SCHEMA_CATALOG.map((m) => ({
        key: m.key,
        name: m.englishName,
        maintainer: m.maintainer,
        pk: m.candidatePk,
        fks: m.candidateFks,
      })),
      mockData: db,
    };
    const blob = new Blob([JSON.stringify(payload, null, 2)], { type: 'application/json' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = 'home-care-mock-snapshot.json';
    a.click();
    URL.revokeObjectURL(url);
    notify('已导出全量 8 类实体 Mock JSON 快照（可直接作为后端种子与建模输入）。', 'success');
  };

  const columns = rows.length > 0 ? Object.keys(rows[0]) : [];

  return (
    <div>
      <div className="page-header">
        <div>
          <span className="badge badge-brand">设计阶段核心交付 · 后端与数据建模参考视图</span>
          <h1>Mock 数据视图与模块挂载台</h1>
          <p className="page-subtitle">
            本阶段不实现后端，统一在此审阅 8 类核心业务对象的实时 Mock 数据、候选主外键、API 响应 JSON 规范与四模块插槽状态。
          </p>
        </div>
        <div style={{ display: 'flex', flexWrap: 'wrap', gap: '0.5rem' }}>
          <button type="button" className="btn btn-primary btn-sm" onClick={downloadFullSnapshot}>
            <Download size={15} aria-hidden="true" />
            导出全量 Mock JSON
          </button>
          <button type="button" className="btn btn-sm" onClick={actions.resetDemoData}>
            <RotateCcw size={15} aria-hidden="true" />
            重置初始演示数据
          </button>
        </div>
      </div>

      {/* 1. 四人模块插件挂载状态 */}
      <div className="card">
        <div className="card-head">
          <h2 style={{ display: 'inline-flex', alignItems: 'center', gap: '0.4rem' }}>
            <Layers size={18} aria-hidden="true" />
            四人模块插件挂载状态（Zero-Conflict Plug-in Registry）
          </h2>
          <span className="badge badge-neutral">自动扫描 frontend/modules/*/plugin.tsx</span>
        </div>
        <div className="table-wrapper" tabIndex={0} role="region" aria-labelledby="cap-plugins">
          <table className="data-table">
            <caption id="cap-plugins">平台壳已识别的业务模块与挂载模式</caption>
            <thead>
              <tr>
                <th scope="col">模块 ID</th>
                <th scope="col">业务域 / 负责人</th>
                <th scope="col">开发分支</th>
                <th scope="col">当前挂载态</th>
                <th scope="col">接入说明</th>
              </tr>
            </thead>
            <tbody>
              {plugins.map((p) => (
                <tr key={p.id}>
                  <th scope="row" className="mono">{p.id}</th>
                  <td>
                    <strong>{p.name}</strong>（{p.owner}）
                  </td>
                  <td className="mono">{p.branch}</td>
                  <td>
                    <span className={`badge ${p.mode === 'LIVE' ? 'badge-ok' : 'badge-warn'}`}>
                      {p.mode === 'LIVE' ? 'LIVE 真实模块' : 'MOCK_ADAPTER 契约兜底'}
                    </span>
                  </td>
                  <td className="field-hint">{p.summary}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>

      {/* 2. 八类核心对象 Mock 数据视图 */}
      <div className="card">
        <div className="card-head">
          <h2 style={{ display: 'inline-flex', alignItems: 'center', gap: '0.4rem' }}>
            <Database size={18} aria-hidden="true" />
            八类核心业务对象 Mock 数据视图（供数据建模与后续后端实现参考）
          </h2>
          <div style={{ display: 'flex', gap: '0.4rem', flexWrap: 'wrap' }} role="group" aria-label="视图切换">
            <button
              type="button"
              className={`btn btn-sm ${viewMode === 'TABLE' ? 'btn-primary' : ''}`}
              aria-pressed={viewMode === 'TABLE'}
              onClick={() => setViewMode('TABLE')}
            >
              实时数据表
            </button>
            <button
              type="button"
              className={`btn btn-sm ${viewMode === 'SCHEMA' ? 'btn-primary' : ''}`}
              aria-pressed={viewMode === 'SCHEMA'}
              onClick={() => setViewMode('SCHEMA')}
            >
              建模字段与主外键
            </button>
            <button
              type="button"
              className={`btn btn-sm ${viewMode === 'API_JSON' ? 'btn-primary' : ''}`}
              aria-pressed={viewMode === 'API_JSON'}
              onClick={() => setViewMode('API_JSON')}
            >
              API 响应 JSON 样本
            </button>
          </div>
        </div>

        {/* 实体选择器 */}
        <div
          style={{ display: 'flex', flexWrap: 'wrap', gap: '0.45rem', marginBottom: '1rem' }}
          role="group"
          aria-label="选择八类核心业务实体"
        >
          {ENTITY_SCHEMA_CATALOG.map((entity) => {
            const count = db[entity.key].length;
            const active = entity.key === selectedEntityKey;
            return (
              <button
                key={entity.key}
                type="button"
                className={`btn btn-sm ${active ? 'btn-primary' : ''}`}
                aria-pressed={active}
                onClick={() => setSelectedEntityKey(entity.key)}
              >
                {entity.displayName} ({count})
              </button>
            );
          })}
        </div>

        {/* 当前实体建模元信息提示条 */}
        <div className="callout">
          <div style={{ display: 'flex', flexWrap: 'wrap', gap: '0.75rem', alignItems: 'center', marginBottom: '0.35rem' }}>
            <strong>
              {selectedMeta.displayName}（<span className="mono">{selectedMeta.englishName}</span>）
            </strong>
            <span className="badge badge-brand">维护者：{selectedMeta.maintainer}</span>
            <span className="badge badge-neutral">候选 PK：{selectedMeta.candidatePk}</span>
            {selectedMeta.candidateFks.length > 0 && (
              <span className="badge badge-contract">
                候选 FK：{selectedMeta.candidateFks.join(' ； ')}
              </span>
            )}
          </div>
          <div style={{ fontSize: '0.88rem' }}>
            <strong>下一步数据建模关注点：</strong>
            {selectedMeta.modelingNotes}
          </div>
        </div>

        {viewMode === 'TABLE' && (
          <div className="table-wrapper" tabIndex={0} role="region" aria-labelledby="cap-entity-rows">
            <table className="data-table">
              <caption id="cap-entity-rows">
                {selectedMeta.displayName}（{selectedMeta.englishName}）当前 Mock 记录（共 {rows.length} 条；在前台交互操作后此处实时更新）
              </caption>
              <thead>
                <tr>
                  {columns.map((col) => (
                    <th key={col} scope="col" className="mono">
                      {col}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {rows.map((row, idx) => (
                  <tr key={idx}>
                    {columns.map((col, colIdx) => {
                      const val = row[col];
                      const formatted =
                        val === undefined || val === null
                          ? '—'
                          : typeof val === 'object'
                            ? JSON.stringify(val)
                            : String(val);
                      return colIdx === 0 ? (
                        <th key={col} scope="row" className="mono">
                          {formatted}
                        </th>
                      ) : (
                        <td key={col} className={typeof val === 'number' || typeof val === 'boolean' ? 'mono' : ''}>
                          {formatted}
                        </td>
                      );
                    })}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}

        {viewMode === 'SCHEMA' && (
          <div className="table-wrapper" tabIndex={0} role="region" aria-labelledby="cap-entity-schema">
            <table className="data-table">
              <caption id="cap-entity-schema">
                {selectedMeta.displayName}（{selectedMeta.englishName}）候选属性与约束参考表
              </caption>
              <thead>
                <tr>
                  <th scope="col">字段名</th>
                  <th scope="col">建议数据类型</th>
                  <th scope="col">业务语义</th>
                  <th scope="col">键与完整性约束</th>
                </tr>
              </thead>
              <tbody>
                {selectedMeta.fields.map((f) => (
                  <tr key={f.name}>
                    <th scope="row" className="mono">{f.name}</th>
                    <td className="mono">{f.type}</td>
                    <td>{f.desc}</td>
                    <td>{f.constraint}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}

        {viewMode === 'API_JSON' && (
          <div>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '0.5rem' }}>
              <span className="field-hint">
                参考接口：<code className="mono">GET /api/mock/{selectedEntityKey}</code>（统一响应信封格式）
              </span>
              <button type="button" className="btn btn-sm" onClick={copyCurrentJson}>
                <Copy size={14} aria-hidden="true" />
                复制 JSON
              </button>
            </div>
            <pre className="json-viewer">{JSON.stringify(apiEnvelope, null, 2)}</pre>
          </div>
        )}
      </div>
    </div>
  );
}
