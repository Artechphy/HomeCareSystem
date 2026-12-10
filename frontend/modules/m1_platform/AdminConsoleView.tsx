import { useState } from 'react';
import { ROLE_PERMISSIONS } from '@shell/mock/seedData';
import type { ServiceItem, ShellRuntimeContext } from '@shell/types/domain';

export function AdminConsoleView({ ctx }: { ctx: ShellRuntimeContext }) {
  const { db, actions, notify, navigate } = ctx;
  const [name, setName] = useState('');
  const [category, setCategory] = useState<ServiceItem['category']>('保洁整理');
  const [duration, setDuration] = useState(60);
  const [hourlyRate, setHourlyRate] = useState(45);
  const [description, setDescription] = useState('');

  const exceptionCount = db.workOrders.filter((w) => w.status === 'EXCEPTION').length;

  const handleAddService = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!name.trim()) return;
    const res = await actions.adminAddService({
      category,
      name: name.trim(),
      defaultDurationMin: duration,
      hourlyRate,
      description: description.trim() || '按平台标准规范提供上门生活协助服务。',
    });
    notify(res.message, res.ok ? 'success' : 'error');
    if (res.ok) {
      setName('');
      setDescription('');
    }
  };

  return (
    <div>
      <div className="page-header">
        <div>
          <span className="badge badge-brand">M1 平台框架 LIVE · 平台管理后台</span>
          <h1>平台运营与权限管控中心</h1>
          <p className="page-subtitle">
            维护服务项目目录、监管三方角色权限、督办履约异常，并协调四大纵向模块挂载运行。
          </p>
        </div>
        <div style={{ display: 'flex', gap: '0.5rem', flexWrap: 'wrap' }}>
          <button
            type="button"
            className="btn btn-primary"
            onClick={() => navigate('m1-data-model')}
          >
            打开 8 类对象 Mock 数据视图
          </button>
          {exceptionCount > 0 && (
            <button
              type="button"
              className="btn btn-danger"
              onClick={() => navigate('m3-fulfillment-view')}
            >
              待审核异常工单（{exceptionCount}）
            </button>
          )}
        </div>
      </div>

      <section className="kpi-grid" aria-label="平台运行统计">
        <div className="kpi-card">
          <div className="kpi-label">三方注册用户</div>
          <div className="kpi-value">{db.users.length}</div>
          <div className="kpi-foot">
            老人 {db.users.filter((u) => u.role === 'ELDER').length} · 劳务{' '}
            {db.users.filter((u) => u.role === 'WORKER').length} · 管理{' '}
            {db.users.filter((u) => u.role === 'ADMIN').length}
          </div>
        </div>
        <div className="kpi-card">
          <div className="kpi-label">上架服务项目</div>
          <div className="kpi-value">
            {db.serviceItems.filter((s) => s.isActive).length} / {db.serviceItems.length}
          </div>
          <div className="kpi-foot">变更立即同步老人端服务大厅</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-label">双轨统一工单总数</div>
          <div className="kpi-value">{db.workOrders.length}</div>
          <div className="kpi-foot">
            临时 {db.workOrders.filter((w) => w.sourceType === 'RESERVATION').length} · 合同{' '}
            {db.workOrders.filter((w) => w.sourceType === 'CONTRACT').length}
          </div>
        </div>
        <div className="kpi-card">
          <div className="kpi-label">履约异常待审</div>
          <div className="kpi-value" style={{ color: exceptionCount > 0 ? 'var(--status-danger)' : undefined }}>
            {exceptionCount}
          </div>
          <div className="kpi-foot">闭环后可修正或终止工单</div>
        </div>
      </section>

      <div className="grid-2">
        <div className="card">
          <div className="card-head">
            <h2>服务项目目录管理（M1 维护）</h2>
          </div>
          <div className="table-wrapper" tabIndex={0} role="region" aria-labelledby="cap-admin-svc">
            <table className="data-table">
              <caption id="cap-admin-svc">平台服务项目配置表</caption>
              <thead>
                <tr>
                  <th scope="col">编码</th>
                  <th scope="col">名称 / 分类</th>
                  <th scope="col">参考时长与时薪</th>
                  <th scope="col">状态与操作</th>
                </tr>
              </thead>
              <tbody>
                {db.serviceItems.map((s) => (
                  <tr key={s.serviceId}>
                    <th scope="row" className="mono">{s.serviceId}</th>
                    <td>
                      <strong>{s.name}</strong>
                      <div className="field-hint">{s.category}</div>
                    </td>
                    <td className="mono">
                      {s.defaultDurationMin}m / ¥{s.hourlyRate}
                    </td>
                    <td>
                      <button
                        type="button"
                        className={`btn btn-sm ${s.isActive ? '' : 'btn-primary'}`}
                        onClick={async () => {
                          const res = await actions.adminToggleService(s.serviceId);
                          notify(res.message, res.ok ? 'success' : 'error');
                        }}
                      >
                        {s.isActive ? '已上架（点此下架）' : '已下架（点此上架）'}
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>

        <div className="card">
          <div className="card-head">
            <h2>新增服务项目</h2>
          </div>
          <form className="form-grid" onSubmit={handleAddService}>
            <div className="form-row-2">
              <div className="field">
                <label htmlFor="svc-name">服务名称</label>
                <input
                  id="svc-name"
                  type="text"
                  required
                  placeholder="例如：陪护散步与日常提醒"
                  value={name}
                  onChange={(e) => setName(e.target.value)}
                />
              </div>
              <div className="field">
                <label htmlFor="svc-cat">服务分类</label>
                <select
                  id="svc-cat"
                  value={category}
                  onChange={(e) => setCategory(e.target.value as ServiceItem['category'])}
                >
                  <option value="保洁整理">保洁整理</option>
                  <option value="衣物洗护">衣物洗护</option>
                  <option value="居家做饭">居家做饭</option>
                  <option value="日常协助">日常协助</option>
                </select>
              </div>
            </div>
            <div className="form-row-2">
              <div className="field">
                <label htmlFor="svc-dur">建议时长（分钟）</label>
                <input
                  id="svc-dur"
                  type="number"
                  min={30}
                  max={240}
                  step={30}
                  required
                  value={duration}
                  onChange={(e) => setDuration(Number(e.target.value))}
                />
              </div>
              <div className="field">
                <label htmlFor="svc-rate">参考时薪（元/小时）</label>
                <input
                  id="svc-rate"
                  type="number"
                  min={20}
                  max={200}
                  required
                  value={hourlyRate}
                  onChange={(e) => setHourlyRate(Number(e.target.value))}
                />
              </div>
            </div>
            <div className="field">
              <label htmlFor="svc-desc">服务说明</label>
              <textarea
                id="svc-desc"
                rows={2}
                placeholder="简要描述服务内容与边界"
                value={description}
                onChange={(e) => setDescription(e.target.value)}
              />
            </div>
            <button type="submit" className="btn btn-primary">
              上架至线上服务大厅
            </button>
          </form>
        </div>
      </div>

      <div className="card">
        <div className="card-head">
          <h2>三方账号状态管控（M1 维护 · 实时生效）</h2>
          <span className="badge badge-brand">
            {ctx.backend.mode === 'LIVE_API'
              ? `PG16 实时持久化 · TraceId ${ctx.backend.lastTraceId ?? '-'}`
              : '本地 Mock 模式'}
          </span>
        </div>
        <div className="table-wrapper" tabIndex={0} role="region" aria-labelledby="cap-admin-users">
          <table className="data-table">
            <caption id="cap-admin-users">三方账号状态管理表</caption>
            <thead>
              <tr>
                <th scope="col">用户 ID</th>
                <th scope="col">姓名 / 角色</th>
                <th scope="col">联系电话</th>
                <th scope="col">当前状态与操作</th>
              </tr>
            </thead>
            <tbody>
              {db.users.map((u) => (
                <tr key={u.userId}>
                  <th scope="row" className="mono">{u.userId}</th>
                  <td>
                    <strong>{u.name}</strong>{' '}
                    <span className="badge badge-neutral">{u.role}</span>
                  </td>
                  <td className="mono">{u.phone}</td>
                  <td>
                    <button
                      type="button"
                      className={`btn btn-sm ${u.status === 'ACTIVE' ? '' : 'btn-primary'}`}
                      onClick={async () => {
                        const res = await actions.adminToggleUserStatus(u.userId);
                        notify(res.message, res.ok ? 'success' : 'error');
                      }}
                    >
                      {u.status === 'ACTIVE' ? 'ACTIVE（点此暂停）' : 'PAUSED（点此恢复）'}
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>

      <div className="card">
        <div className="card-head">
          <h2>三方角色与资源权限矩阵（RBAC 鉴权基线）</h2>
          <span className="badge badge-neutral">路由守卫 + 服务端注解双层拦截，非仅隐藏按钮</span>
        </div>
        <div className="table-wrapper" tabIndex={0} role="region" aria-labelledby="cap-rbac">
          <table className="data-table">
            <caption id="cap-rbac">用户角色与授予的细粒度权限码对照表</caption>
            <thead>
              <tr>
                <th scope="col">角色代码</th>
                <th scope="col">Mock 账号示例</th>
                <th scope="col">已授予权限码（PermissionCode）</th>
              </tr>
            </thead>
            <tbody>
              {(['ELDER', 'WORKER', 'ADMIN'] as const).map((role) => (
                <tr key={role}>
                  <th scope="row" className="mono">{role}</th>
                  <td>
                    {db.users
                      .filter((u) => u.role === role)
                      .map((u) => `${u.name} (${u.userId})`)
                      .join('、')}
                  </td>
                  <td className="mono">{ROLE_PERMISSIONS[role].join(', ')}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
}
