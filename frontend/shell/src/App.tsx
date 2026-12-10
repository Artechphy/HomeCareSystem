import { useCallback, useEffect, useMemo, useState } from 'react';
import {
  Briefcase,
  Database,
  HeartHandshake,
  Lock,
  ShieldCheck,
  Type,
  UserRound,
} from 'lucide-react';
import { MockShellProvider, useShell } from './mock/mockStore';
import { ROLE_LABELS } from './mock/seedData';
import { resolveModulePlugins } from './registry/moduleRegistry';
import type { ModuleRouteSpec, RoleCode } from './types/domain';

function defaultRouteForRole(role: RoleCode): string {
  if (role === 'ELDER') return 'm1-elder-hall';
  if (role === 'WORKER') return 'm1-worker-desk';
  return 'm1-admin-console';
}

function ShellFrame({
  elderScale,
  onToggleElderScale,
  toast,
  onDismissToast,
}: {
  elderScale: boolean;
  onToggleElderScale: () => void;
  toast: { text: string; tone: 'info' | 'success' | 'error' } | null;
  onDismissToast: () => void;
}) {
  const { ctx, switchUserByRole, switchUserById, activeRoute } = useShell();
  const plugins = useMemo(() => resolveModulePlugins(), []);

  const allRoutes: (ModuleRouteSpec & { moduleId: string; moduleMode: string })[] = useMemo(() => {
    return plugins
      .flatMap((p) =>
        p.routes.map((r) => ({ ...r, moduleId: p.id, moduleMode: p.mode }))
      )
      .sort((a, b) => a.order - b.order);
  }, [plugins]);

  const currentRoute = allRoutes.find((r) => r.id === activeRoute) ?? allRoutes[0];
  const isAllowed = currentRoute.allowedRoles.includes(ctx.currentUser.role);

  useEffect(() => {
    document.title = `${currentRoute.label} | 安居照护 · 居家养老服务平台`;
  }, [currentRoute.label]);

  const authorizedRoutes = allRoutes.filter((r) =>
    r.allowedRoles.includes(ctx.currentUser.role)
  );
  const restrictedRoutes = allRoutes.filter(
    (r) => !r.allowedRoles.includes(ctx.currentUser.role)
  );

  const sameRoleAccounts = ctx.db.users.filter((u) => u.role === ctx.currentUser.role);

  const handleRoleSwitch = (role: RoleCode) => {
    switchUserByRole(role);
    ctx.navigate(defaultRouteForRole(role));
  };

  return (
    <div className="app-shell">
      <a href="#main-content" className="skip-link visually-hidden">
        跳至主内容区
      </a>

      <header className="topbar">
        <div className="brand-group">
          <div className="brand-mark" aria-hidden="true">
            <HeartHandshake size={22} />
          </div>
          <div>
            <div className="brand-title">安居照护 · 居家养老服务管理系统</div>
            <div className="brand-sub">
              M1 平台框架原型 · 设计阶段 Mock 数据视图（无后端依赖）
            </div>
          </div>
        </div>

        <div className="topbar-controls">
          <div className="role-switcher" role="group" aria-label="切换三方业务角色端">
            <button
              type="button"
              className="role-btn"
              aria-pressed={ctx.currentUser.role === 'ELDER'}
              onClick={() => handleRoleSwitch('ELDER')}
            >
              <UserRound size={15} aria-hidden="true" />
              老人端
            </button>
            <button
              type="button"
              className="role-btn"
              aria-pressed={ctx.currentUser.role === 'WORKER'}
              onClick={() => handleRoleSwitch('WORKER')}
            >
              <Briefcase size={15} aria-hidden="true" />
              劳务端
            </button>
            <button
              type="button"
              className="role-btn"
              aria-pressed={ctx.currentUser.role === 'ADMIN'}
              onClick={() => handleRoleSwitch('ADMIN')}
            >
              <ShieldCheck size={15} aria-hidden="true" />
              平台后台
            </button>
          </div>

          <button
            type="button"
            className={`btn btn-sm ${elderScale ? 'btn-primary' : ''}`}
            aria-pressed={elderScale}
            onClick={onToggleElderScale}
          >
            <Type size={15} aria-hidden="true" />
            {elderScale ? '适老大字：开' : '适老大字'}
          </button>

          <button
            type="button"
            className={`btn btn-sm ${activeRoute === 'm1-data-model' ? 'btn-primary' : ''}`}
            onClick={() => ctx.navigate('m1-data-model')}
          >
            <Database size={15} aria-hidden="true" />
            Mock 数据视图
          </button>
        </div>
      </header>

      <div className="shell-body">
        <aside className="sidebar" aria-label="模块导航与角色账号切换">
          <div>
            <p className="nav-section-title">当前登录态（Mock 会话）</p>
            <div
              style={{
                padding: '0.65rem 0.75rem',
                borderRadius: 'var(--radius-sm)',
                background: 'var(--bg-surface)',
                border: '1px solid var(--border-subtle)',
              }}
            >
              <div style={{ fontWeight: 700, fontSize: '0.92rem' }}>
                {ctx.currentUser.name}{' '}
                <span className="mono" style={{ fontWeight: 400, color: 'var(--ink-muted)' }}>
                  ({ctx.currentUser.userId})
                </span>
              </div>
              <div className="field-hint">{ROLE_LABELS[ctx.currentUser.role]}</div>
              {sameRoleAccounts.length > 1 && (
                <div className="field" style={{ marginTop: '0.5rem' }}>
                  <label htmlFor="account-select" className="field-hint">
                    切换同角色账号：
                  </label>
                  <select
                    id="account-select"
                    value={ctx.currentUser.userId}
                    onChange={(e) => switchUserById(e.target.value)}
                    style={{ minBlockSize: 34, fontSize: '0.84rem', padding: '0.25rem 0.5rem' }}
                  >
                    {sameRoleAccounts.map((acc) => (
                      <option key={acc.userId} value={acc.userId}>
                        {acc.name}（{acc.userId}）
                      </option>
                    ))}
                  </select>
                </div>
              )}
            </div>
          </div>

          <nav aria-label="已授权模块导航">
            <p className="nav-section-title">当前角色可用视图</p>
            <ul className="nav-list">
              {authorizedRoutes.map((route) => {
                const count = route.badgeCount ? route.badgeCount(ctx) : 0;
                return (
                  <li key={route.id}>
                    <button
                      type="button"
                      className="nav-item-btn"
                      aria-current={activeRoute === route.id ? 'page' : undefined}
                      onClick={() => ctx.navigate(route.id)}
                    >
                      <span>{route.label}</span>
                      {count > 0 && <span className="badge badge-danger">{count}</span>}
                    </button>
                  </li>
                );
              })}
            </ul>
          </nav>

          {restrictedRoutes.length > 0 && (
            <nav aria-label="越权访问拦截验证区">
              <p className="nav-section-title">权限守卫演示（越权将拦 403）</p>
              <ul className="nav-list">
                {restrictedRoutes.map((route) => (
                  <li key={route.id}>
                    <button
                      type="button"
                      className="nav-item-btn locked-hint"
                      aria-current={activeRoute === route.id ? 'page' : undefined}
                      onClick={() => ctx.navigate(route.id)}
                    >
                      <span>{route.label}</span>
                      <Lock size={14} aria-hidden="true" />
                    </button>
                  </li>
                ))}
              </ul>
            </nav>
          )}
        </aside>

        <main id="main-content" className="main-content" tabIndex={-1}>
          {isAllowed ? (
            currentRoute.render(ctx)
          ) : (
            <section className="card" role="alert">
              <span className="badge badge-danger">403 Forbidden · 路由级 RBAC 拦截</span>
              <h1 style={{ marginTop: '0.65rem' }}>当前角色无权访问「{currentRoute.label}」</h1>
              <p className="page-subtitle" style={{ marginBottom: '1rem' }}>
                当前会话角色为 <strong className="mono">{ctx.currentUser.role}</strong>，该视图仅允许{' '}
                <strong className="mono">{currentRoute.allowedRoles.join(' / ')}</strong> 访问。本界面演示平台框架不依赖“仅隐藏前端按钮”实现权限控制。
              </p>
              <button
                type="button"
                className="btn btn-primary"
                onClick={() => ctx.navigate(defaultRouteForRole(ctx.currentUser.role))}
              >
                返回我的合法工作入口
              </button>
            </section>
          )}
        </main>
      </div>

      {toast && (
        <div
          className={`toast-bar ${toast.tone}`}
          role="status"
          aria-live="polite"
        >
          <span>{toast.text}</span>
          <button
            type="button"
            className="btn btn-sm"
            style={{ background: 'rgba(255,255,255,0.16)', color: '#fff', borderColor: 'transparent' }}
            onClick={onDismissToast}
          >
            知道了
          </button>
        </div>
      )}
    </div>
  );
}

export function App() {
  const [activeRoute, setActiveRoute] = useState<string>('m1-elder-hall');
  const [elderScale, setElderScale] = useState<boolean>(false);
  const [toast, setToast] = useState<{ text: string; tone: 'info' | 'success' | 'error' } | null>(null);

  useEffect(() => {
    document.documentElement.dataset.elderScale = elderScale ? 'large' : 'normal';
  }, [elderScale]);

  const notify = useCallback((text: string, tone: 'info' | 'success' | 'error' = 'info') => {
    setToast({ text, tone });
  }, []);

  useEffect(() => {
    if (!toast) return;
    const timer = window.setTimeout(() => setToast(null), 5000);
    return () => window.clearTimeout(timer);
  }, [toast]);

  return (
    <MockShellProvider
      activeRoute={activeRoute}
      onNavigate={setActiveRoute}
      onNotify={notify}
    >
      <ShellFrame
        elderScale={elderScale}
        onToggleElderScale={() => setElderScale((v) => !v)}
        toast={toast}
        onDismissToast={() => setToast(null)}
      />
    </MockShellProvider>
  );
}
