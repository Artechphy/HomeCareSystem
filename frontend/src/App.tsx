import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertTriangle,
  BarChart3,
  Briefcase,
  Calendar,
  CalendarCheck2,
  CalendarClock,
  CheckCircle2,
  ChevronDown,
  ClipboardCheck,
  Coins,
  Database,
  FileText,
  Home,
  Info,
  Layers,
  Lock,
  LogOut,
  Menu,
  RefreshCw,
  RotateCcw,
  Search,
  ShieldAlert,
  ShieldCheck,
  SlidersHorizontal,
  UserRound,
  Wallet,
  X,
} from 'lucide-react';
import { registerApiErrorHandler } from './api/client';
import { BrandLogo } from './components/BrandLogo';
import { ModalDialog } from './components/ModalDialog';
import { MockShellProvider, useShell } from './mock/mockStore';
import { ROLE_LABELS } from './mock/seedData';
import { resolveModulePlugins } from './registry/moduleRegistry';
import type { ModuleRouteSpec, RoleCode, User } from './types/domain';

type A11yMode = 'standard' | 'care-large' | 'high-contrast';

function defaultRouteForRole(role: RoleCode): string {
  if (role === 'ELDER') return 'm1-elder-hall';
  if (role === 'WORKER') return 'm1-worker-desk';
  return 'm1-admin-console';
}

function readHashRoute(): string | null {
  try {
    const raw = window.location.hash.replace(/^#\/?/, '').trim();
    return raw || null;
  } catch {
    return null;
  }
}

const A11Y_STORAGE_KEY = 'home_care_a11y_mode_v1';

function readSavedA11yMode(): A11yMode {
  try {
    const saved = window.localStorage.getItem(A11Y_STORAGE_KEY);
    if (saved === 'standard' || saved === 'care-large' || saved === 'high-contrast') {
      return saved;
    }
  } catch {
    // ignore storage errors
  }
  return 'standard';
}

function writeHashRoute(routeId: string, replace = false) {
  try {
    const target = `#/${routeId}`;
    if (window.location.hash !== target) {
      if (replace) {
        window.history.replaceState(null, '', target);
      } else {
        window.history.pushState(null, '', target);
      }
    }
  } catch {
    // ignore history errors in sandboxed iframes
  }
}

function ShellFrame({
  a11yMode,
  onChangeA11yMode,
  modalAlert,
  onDismissModalAlert,
}: {
  a11yMode: A11yMode;
  onChangeA11yMode: (mode: A11yMode) => void;
  modalAlert: { text: string; tone: 'info' | 'success' | 'error' } | null;
  onDismissModalAlert: () => void;
}) {
  const { ctx, switchUserByRole, switchUserById, activeRoute } = useShell();
  const plugins = useMemo(() => resolveModulePlugins(), []);

  const allRoutes: (ModuleRouteSpec & { moduleId: string; moduleMode: string })[] = useMemo(() => {
    return plugins
      .flatMap((p) => p.routes.map((r) => ({ ...r, moduleId: p.id, moduleMode: p.mode })))
      .sort((a, b) => a.order - b.order);
  }, [plugins]);

  const currentRoute = allRoutes.find((r) => r.id === activeRoute) ?? allRoutes[0];
  const isAllowed = currentRoute.allowedRoles.includes(ctx.currentUser.role);
  const role = ctx.currentUser.role;

  useEffect(() => {
    document.documentElement.dataset.portal = role;
  }, [role]);

  useEffect(() => {
    document.title = `${currentRoute.label} | 安居照护`;
  }, [currentRoute.label]);

  const sameRoleAccounts = ctx.db.users.filter((u) => u.role === role);
  const restrictedRoutes = allRoutes.filter((r) => !r.allowedRoles.includes(role));

  const [demoOpen, setDemoOpen] = useState(false);
  const [drawerOpen, setDrawerOpen] = useState(false);
  const [loginOpen, setLoginOpen] = useState(false);
  const [loginAccount, setLoginAccount] = useState('U-ELDER-01');
  const [loginPassword, setLoginPassword] = useState('');
  const [loginBusy, setLoginBusy] = useState(false);

  // Global 401 handler: clear auth token (already done in client.ts) and prompt login
  useEffect(() => {
    return registerApiErrorHandler((err) => {
      if (err.httpStatus === 401) {
        setLoginOpen(true);
        ctx.notify('登录状态已失效，请重新登录。', 'error');
      }
    });
  }, [ctx]);

  // Close mobile drawer when route or user changes
  useEffect(() => {
    setDrawerOpen(false);
  }, [activeRoute, ctx.currentUser.userId]);

  // Esc closes demo panel or drawer
  useEffect(() => {
    if (!demoOpen && !drawerOpen) return;
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        setDemoOpen(false);
        setDrawerOpen(false);
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [demoOpen, drawerOpen]);

  const handleRoleSwitch = async (nextRole: RoleCode) => {
    const switched = await switchUserByRole(nextRole);
    if (switched) {
      ctx.navigate(defaultRouteForRole(nextRole));
      setDemoOpen(false);
    }
  };

  const handleManualLogin = async (e: React.FormEvent) => {
    e.preventDefault();
    setLoginBusy(true);
    const res = await ctx.actions.loginWithPassword(loginAccount, loginPassword);
    setLoginBusy(false);
    if (res.ok) {
      setLoginPassword('');
      setLoginOpen(false);
      setDemoOpen(false);
      const targetUser = ctx.db.users.find(
        (u) => u.userId === loginAccount.trim() || u.phone === loginAccount.trim()
      );
      if (targetUser) {
        ctx.navigate(defaultRouteForRole(targetUser.role));
      }
    }
    ctx.notify(res.message, res.ok ? 'success' : 'error');
  };

  const handleLogout = async () => {
    await ctx.actions.logoutSession();
    setLoginPassword('');
    setDemoOpen(false);
    setLoginOpen(true);
    ctx.notify('已安全退出当前会话，请重新登录。', 'info');
  };

  const renderUnauthorized = () => (
    <section className="card" role="alert" style={{ maxWidth: 720, margin: '1rem auto' }}>
      <span className="badge badge-danger">403 Forbidden · 路由级 + 后端双层 RBAC 拦截</span>
      <h1 style={{ marginTop: '0.75rem', fontSize: '1.35rem' }}>
        当前角色无权访问「{currentRoute.label}」
      </h1>
      <p className="page-subtitle" style={{ marginBottom: '1rem' }}>
        当前会话角色为 <strong className="mono">{role}</strong>，该视图仅允许{' '}
        <strong className="mono">{currentRoute.allowedRoles.join(' / ')}</strong> 访问。
      </p>
      <div style={{ display: 'flex', gap: '0.6rem', flexWrap: 'wrap' }}>
        <button
          type="button"
          className="btn btn-primary"
          onClick={() => ctx.navigate(defaultRouteForRole(role))}
        >
          返回我的工作入口
        </button>
        {ctx.backend.mode === 'LIVE_API' && (
          <button
            type="button"
            className="btn btn-danger"
            onClick={async () => {
              const res = await ctx.actions.probeBackend403();
              ctx.notify(res.message, res.ok ? 'info' : 'error');
            }}
          >
            实测后端接口 403 拦截
          </button>
        )}
      </div>
    </section>
  );

  // Per-portal navigation menus matching docs/design/three-portals.md & PNG mockups
  const elderNavItems = [
    { id: 'm1-elder-hall', label: '首页', shortLabel: '首页', icon: <Home size={20} aria-hidden="true" /> },
    { id: 'm1-elder-services', label: '找服务', shortLabel: '找服务', icon: <Search size={20} aria-hidden="true" /> },
    { id: 'm3-fulfillment-view', label: '我的日程', shortLabel: '日程', icon: <Calendar size={20} aria-hidden="true" /> },
    { id: 'm1-elder-billing', label: '我的费用', shortLabel: '费用', icon: <Wallet size={20} aria-hidden="true" /> },
    { id: 'm1-profile', label: '个人中心', shortLabel: '我的', icon: <UserRound size={20} aria-hidden="true" /> },
  ];

  const workerNavItems = [
    { id: 'm1-worker-desk', label: '今日工作', shortLabel: '工作', icon: <CalendarCheck2 size={19} aria-hidden="true" /> },
    { id: 'm3-fulfillment-view', label: '我的任务', shortLabel: '任务', icon: <ClipboardCheck size={19} aria-hidden="true" /> },
    { id: 'm1-worker-calendar', label: '工作日历', shortLabel: '日历', icon: <CalendarClock size={19} aria-hidden="true" /> },
    { id: 'm4-contract-view', label: '固定合同', shortLabel: '合同', icon: <FileText size={19} aria-hidden="true" /> },
    { id: 'm1-worker-income', label: '我的收入', shortLabel: '收入', icon: <Coins size={19} aria-hidden="true" /> },
    { id: 'm1-profile', label: '个人中心', shortLabel: '我的', icon: <UserRound size={19} aria-hidden="true" /> },
  ];

  const workerMobileTabs = [
    workerNavItems[0],
    workerNavItems[2],
    workerNavItems[3],
    workerNavItems[4],
    workerNavItems[5],
  ];

  const adminBusinessNav = [
    { id: 'm1-admin-base', label: '基础管理', icon: <Layers size={18} aria-hidden="true" /> },
    { id: 'm1-admin-dispatch', label: '预约与调度', icon: <CalendarClock size={18} aria-hidden="true" /> },
    { id: 'm3-fulfillment-view', label: '工单监管', icon: <ClipboardCheck size={18} aria-hidden="true" /> },
    { id: 'm4-contract-view', label: '合同管理', icon: <FileText size={18} aria-hidden="true" /> },
  ];

  const adminOversightNav = [
    { id: 'm1-admin-exceptions', label: '异常处理', icon: <ShieldAlert size={18} aria-hidden="true" /> },
    { id: 'm1-admin-settlements', label: '费用结算', icon: <Coins size={18} aria-hidden="true" /> },
  ];

  const isNavActive = (itemId: string) => {
    if (activeRoute === itemId) return true;
    if (role === 'ELDER' && itemId === 'm3-fulfillment-view' && (activeRoute === 'm4-contract-view' || activeRoute === 'm2-dispatch-view')) {
      return true;
    }
    return false;
  };

  const renderWorkerSidebarContent = () => (
    <aside className="worker-sidebar" aria-label="劳务端导航">
      <div className="worker-sidebar-brand">
        <BrandLogo portal="WORKER" size={34} />
      </div>
      <nav aria-label="劳务端主菜单" style={{ flex: 1 }}>
        <ul className="worker-nav-list">
          {workerNavItems.map((item) => (
            <li key={item.id}>
              <button
                type="button"
                className="worker-nav-btn"
                aria-current={activeRoute === item.id ? 'page' : undefined}
                onClick={() => ctx.navigate(item.id)}
              >
                <span className="worker-nav-btn-main">
                  {item.icon}
                  <span>{item.label}</span>
                </span>
              </button>
            </li>
          ))}
        </ul>
      </nav>
      <div className="worker-sidebar-footer">
        <button
          type="button"
          className="worker-user-btn"
          onClick={() => ctx.navigate('m1-profile')}
        >
          <span className="worker-avatar" aria-hidden="true">
            <UserRound size={18} />
          </span>
          <span>{ctx.currentUser.name}</span>
        </button>
      </div>
    </aside>
  );

  const renderAdminSidebarContent = () => (
    <aside className="admin-sidebar" aria-label="管理端导航">
      <div className="admin-sidebar-brand">
        <BrandLogo portal="ADMIN" size={34} />
      </div>
      <nav aria-label="管理端主菜单" style={{ flex: 1 }}>
        <ul className="admin-nav-list">
          <li>
            <button
              type="button"
              className="admin-nav-btn"
              aria-current={activeRoute === 'm1-admin-console' ? 'page' : undefined}
              onClick={() => ctx.navigate('m1-admin-console')}
            >
              <span className="worker-nav-btn-main">
                <BarChart3 size={18} aria-hidden="true" />
                <span>工作概览</span>
              </span>
            </button>
          </li>
        </ul>

        <div className="admin-nav-group-label">业务管理</div>
        <ul className="admin-nav-list">
          {adminBusinessNav.map((item) => (
            <li key={item.id}>
              <button
                type="button"
                className="admin-nav-btn"
                aria-current={activeRoute === item.id ? 'page' : undefined}
                onClick={() => ctx.navigate(item.id)}
              >
                <span className="worker-nav-btn-main">
                  {item.icon}
                  <span>{item.label}</span>
                </span>
              </button>
            </li>
          ))}
        </ul>

        <div className="admin-nav-group-label">监管与结算</div>
        <ul className="admin-nav-list">
          {adminOversightNav.map((item) => (
            <li key={item.id}>
              <button
                type="button"
                className="admin-nav-btn"
                aria-current={activeRoute === item.id ? 'page' : undefined}
                onClick={() => ctx.navigate(item.id)}
              >
                <span className="worker-nav-btn-main">
                  {item.icon}
                  <span>{item.label}</span>
                </span>
              </button>
            </li>
          ))}
        </ul>
      </nav>
      <div className="admin-sidebar-footer">
        <button
          type="button"
          className="admin-user-btn"
          onClick={() => setDemoOpen((v) => !v)}
          aria-expanded={demoOpen}
        >
          <span className="worker-nav-btn-main">
            <span className="admin-avatar" aria-hidden="true">
              <UserRound size={17} />
            </span>
            <span>{ctx.currentUser.name}</span>
          </span>
          <ChevronDown size={16} aria-hidden="true" />
        </button>
      </div>
    </aside>
  );

  // Main routed content (keyed by currentUser.userId to guarantee instant state isolation on account switch)
  const mainContentNode = (
    <div key={ctx.currentUser.userId}>
      {isAllowed ? currentRoute.render(ctx) : renderUnauthorized()}
    </div>
  );

  const isMockMode = ctx.backend.mode !== 'LIVE_API';

  return (
    <div className="hc-shell" id="page-top">
      <a href="#main-content" className="skip-link visually-hidden">
        跳至主内容区
      </a>

      {/* ===== 01. ELDER PORTAL ===== */}
      {role === 'ELDER' && (
        <div className="elder-shell">
          <header className="elder-topbar">
            <div className="elder-topbar-inner">
              <button
                type="button"
                onClick={() => ctx.navigate('m1-elder-hall')}
                style={{ border: 0, background: 'transparent', padding: 0, cursor: 'pointer' }}
                aria-label="安居照护首页"
              >
                <BrandLogo portal="ELDER" size={36} />
              </button>

              <nav aria-label="老人端主导航">
                <ul className="elder-nav-list">
                  {elderNavItems.map((item) => (
                    <li key={item.id}>
                      <button
                        type="button"
                        className="elder-nav-btn"
                        aria-current={isNavActive(item.id) ? 'page' : undefined}
                        onClick={() => ctx.navigate(item.id)}
                      >
                        {item.label}
                      </button>
                    </li>
                  ))}
                </ul>
              </nav>

              <button
                type="button"
                className="elder-font-btn"
                aria-pressed={a11yMode === 'care-large'}
                onClick={() =>
                  onChangeA11yMode(a11yMode === 'care-large' ? 'standard' : 'care-large')
                }
              >
                大字模式
              </button>
            </div>
          </header>

          <main id="main-content" className="elder-main" tabIndex={-1}>
            {mainContentNode}
          </main>

          <nav className="mobile-bottom-nav" aria-label="老人端底部导航">
            {elderNavItems.map((item) => (
              <button
                key={item.id}
                type="button"
                className="mobile-bottom-btn"
                aria-current={isNavActive(item.id) ? 'page' : undefined}
                onClick={() => ctx.navigate(item.id)}
              >
                {item.icon}
                <span>{item.shortLabel}</span>
              </button>
            ))}
          </nav>
        </div>
      )}

      {/* ===== 02. WORKER PORTAL ===== */}
      {role === 'WORKER' && (
        <div className="sidebar-portal-shell">
          {renderWorkerSidebarContent()}

          <div style={{ minWidth: 0, display: 'flex', flexDirection: 'column' }}>
            <header className="mobile-topbar worker">
              <div style={{ display: 'flex', alignItems: 'center', gap: '0.6rem' }}>
                <button
                  type="button"
                  className="btn btn-sm"
                  aria-label="打开导航菜单"
                  onClick={() => setDrawerOpen(true)}
                >
                  <Menu size={18} aria-hidden="true" />
                </button>
                <BrandLogo portal="WORKER" size={28} />
              </div>
              <span style={{ fontWeight: 700, fontSize: '0.92rem' }}>{ctx.currentUser.name}</span>
            </header>

            <main id="main-content" className="portal-main-area" tabIndex={-1}>
              {mainContentNode}
            </main>
          </div>

          <nav className="mobile-bottom-nav" aria-label="劳务端底部导航">
            {workerMobileTabs.map((item) => (
              <button
                key={item.id}
                type="button"
                className="mobile-bottom-btn"
                aria-current={activeRoute === item.id ? 'page' : undefined}
                onClick={() => ctx.navigate(item.id)}
              >
                {item.icon}
                <span>{item.shortLabel}</span>
              </button>
            ))}
          </nav>
        </div>
      )}

      {/* ===== 03. ADMIN PORTAL ===== */}
      {role === 'ADMIN' && (
        <div className="sidebar-portal-shell">
          {renderAdminSidebarContent()}

          <div style={{ minWidth: 0, display: 'flex', flexDirection: 'column' }}>
            <header className="mobile-topbar admin">
              <div style={{ display: 'flex', alignItems: 'center', gap: '0.6rem' }}>
                <button
                  type="button"
                  aria-label="打开管理导航菜单"
                  onClick={() => setDrawerOpen(true)}
                  style={{
                    border: '1px solid rgba(255,255,255,0.28)',
                    background: 'rgba(255,255,255,0.1)',
                    color: '#fff',
                    borderRadius: 8,
                    width: 40,
                    height: 40,
                    display: 'grid',
                    placeItems: 'center',
                    cursor: 'pointer',
                  }}
                >
                  <Menu size={18} aria-hidden="true" />
                </button>
                <BrandLogo portal="ADMIN" size={28} />
              </div>
              <span style={{ fontWeight: 600, fontSize: '0.9rem' }}>{ctx.currentUser.name}</span>
            </header>

            <main id="main-content" className="portal-main-area" tabIndex={-1}>
              {mainContentNode}
            </main>
          </div>
        </div>
      )}

      {/* Responsive Collapsible Sidebar Drawer (768–1023px / Mobile Admin) */}
      {drawerOpen && role !== 'ELDER' && (
        <div
          className="drawer-backdrop"
          role="presentation"
          onClick={(e) => {
            if (e.target === e.currentTarget) setDrawerOpen(false);
          }}
        >
          <div className="drawer-panel" role="dialog" aria-label="侧栏导航">
            {role === 'WORKER' ? renderWorkerSidebarContent() : renderAdminSidebarContent()}
          </div>
        </div>
      )}

      {/* ===== Persistent Demo Mode Indicator & Collapsible Demo Control Panel ===== */}
      <button
        type="button"
        className={`demo-dock-trigger ${isMockMode ? 'is-mock' : ''}`}
        aria-expanded={demoOpen}
        aria-controls="demo-control-panel"
        onClick={() => setDemoOpen((v) => !v)}
      >
        <span className="demo-dock-dot" aria-hidden="true" />
        <SlidersHorizontal size={14} aria-hidden="true" />
        <span>{isMockMode ? '演示模式（离线 Mock）' : '课程演示 · 实时联调'}</span>
      </button>

      {demoOpen && (
        <section
          id="demo-control-panel"
          className="demo-panel-drawer"
          aria-label="演示与联调控制面板"
        >
          <div className="demo-panel-head">
            <h2>演示与联调控制面板</h2>
            <button
              type="button"
              className="btn btn-sm"
              aria-label="收起演示面板"
              onClick={() => setDemoOpen(false)}
            >
              <X size={15} aria-hidden="true" />
              收起
            </button>
          </div>

          <div
            style={{
              padding: '0.65rem 0.8rem',
              borderRadius: 10,
              background: isMockMode ? '#fff7e6' : '#edf8f3',
              border: `1px solid ${isMockMode ? '#f5c97a' : '#a8e1cb'}`,
              fontSize: '0.82rem',
            }}
          >
            <div style={{ fontWeight: 800 }}>
              {isMockMode
                ? '当前处于离线 Mock 模式（未连接后端）'
                : `实时联调中 · 数据库 ${ctx.backend.databaseStatus} · 已挂载 ${ctx.backend.mountedModules.length} 个后端模块`}
            </div>
            <div style={{ color: 'var(--ink-secondary)', marginTop: 2 }}>
              当前登录：{ctx.currentUser.name}（<span className="mono">{ctx.currentUser.userId}</span> ·{' '}
              {ROLE_LABELS[role]}）
            </div>
          </div>

          <div>
            <div className="demo-section-label">角色切换（实时模式自动 JWT 验密切换）</div>
            <div className="demo-chip-row" role="group" aria-label="切换三方业务角色端">
              <button
                type="button"
                className="demo-chip"
                aria-pressed={role === 'ELDER'}
                onClick={() => void handleRoleSwitch('ELDER')}
              >
                <UserRound size={14} aria-hidden="true" />
                老人端
              </button>
              <button
                type="button"
                className="demo-chip"
                aria-pressed={role === 'WORKER'}
                onClick={() => void handleRoleSwitch('WORKER')}
              >
                <Briefcase size={14} aria-hidden="true" />
                劳务端
              </button>
              <button
                type="button"
                className="demo-chip"
                aria-pressed={role === 'ADMIN'}
                onClick={() => void handleRoleSwitch('ADMIN')}
              >
                <ShieldCheck size={14} aria-hidden="true" />
                管理端
              </button>
            </div>
          </div>

          {sameRoleAccounts.length > 1 && (
            <div className="field">
              <label htmlFor="demo-account-select" style={{ fontSize: '0.82rem' }}>
                同角色账号切换
              </label>
              <select
                id="demo-account-select"
                value={ctx.currentUser.userId}
                onChange={(e) => {
                  void switchUserById(e.target.value);
                  setDemoOpen(false);
                }}
                style={{ minBlockSize: 38, fontSize: '0.85rem', padding: '0.3rem 0.6rem' }}
              >
                {sameRoleAccounts.map((acc) => (
                  <option key={acc.userId} value={acc.userId}>
                    {acc.name}（{acc.userId}）
                  </option>
                ))}
              </select>
            </div>
          )}

          <div>
            <div className="demo-section-label">字号与显示辅助</div>
            <div className="demo-chip-row">
              <button
                type="button"
                className="demo-chip"
                aria-pressed={a11yMode === 'standard'}
                onClick={() => onChangeA11yMode('standard')}
              >
                标准字号
              </button>
              <button
                type="button"
                className="demo-chip"
                aria-pressed={a11yMode === 'care-large'}
                onClick={() => onChangeA11yMode('care-large')}
              >
                大字模式
              </button>
              <button
                type="button"
                className="demo-chip"
                aria-pressed={a11yMode === 'high-contrast'}
                onClick={() => onChangeA11yMode('high-contrast')}
              >
                高对比度
              </button>
            </div>
          </div>

          <div>
            <div className="demo-section-label">联调与验收工具</div>
            <div className="demo-chip-row">
              <button
                type="button"
                className="demo-chip"
                onClick={() => {
                  setLoginOpen(true);
                  setDemoOpen(false);
                }}
              >
                <Lock size={14} aria-hidden="true" />
                JWT 实名登录
              </button>
              <button
                type="button"
                className="demo-chip"
                onClick={() => void handleLogout()}
              >
                <LogOut size={14} aria-hidden="true" />
                退出登录
              </button>
              <button
                type="button"
                className="demo-chip"
                onClick={() => {
                  ctx.navigate('m1-data-model');
                  setDemoOpen(false);
                }}
              >
                <Database size={14} aria-hidden="true" />
                数据建模视图
              </button>
              <button
                type="button"
                className="demo-chip"
                onClick={() => void ctx.actions.refreshFromBackend()}
              >
                <RefreshCw size={14} aria-hidden="true" />
                刷新后端状态
              </button>
              <button
                type="button"
                className="demo-chip"
                onClick={() => ctx.actions.resetDemoData()}
                title="仅重置本地浏览器 Mock 演示数据，不影响真实 PG16 数据库"
              >
                <RotateCcw size={14} aria-hidden="true" />
                重置本地演示数据
              </button>
            </div>
          </div>

          {restrictedRoutes.length > 0 && (
            <div>
              <div className="demo-section-label">权限守卫自检（点击将触发 403 拦截）</div>
              <div className="demo-chip-row">
                {restrictedRoutes.slice(0, 3).map((r) => (
                  <button
                    key={r.id}
                    type="button"
                    className="demo-chip"
                    onClick={() => {
                      ctx.navigate(r.id);
                      setDemoOpen(false);
                    }}
                  >
                    <Lock size={13} aria-hidden="true" />
                    {r.label}
                  </button>
                ))}
              </div>
            </div>
          )}

          {ctx.backend.mountedModules.length > 0 && (
            <div style={{ fontSize: '0.78rem', color: 'var(--ink-secondary)' }}>
              已接入后端模块：
              {ctx.backend.mountedModules.map((m) => `${m.id}(${m.mode})`).join('、')}
            </div>
          )}
        </section>
      )}

      {/* Unified Login Modal */}
      <ModalDialog
        open={loginOpen}
        title="三方统一身份登录（BCrypt + JWT）"
        onClose={() => setLoginOpen(false)}
      >
        <form className="form-grid" onSubmit={handleManualLogin}>
          <p className="field-hint" style={{ margin: 0 }}>
            支持输入账号 ID（如 <code className="mono">U-ELDER-01</code>、
            <code className="mono">U-WORKER-01</code>、<code className="mono">U-ADMIN-01</code>
            ）或手机号。
          </p>
          <div className="field">
            <label htmlFor="login-account">用户 ID 或手机号</label>
            <input
              id="login-account"
              type="text"
              required
              value={loginAccount}
              onChange={(e) => setLoginAccount(e.target.value)}
            />
          </div>
          <div className="field">
            <label htmlFor="login-password">登录密码</label>
            <input
              id="login-password"
              type="password"
              required
              value={loginPassword}
              onChange={(e) => setLoginPassword(e.target.value)}
            />
          </div>
          <button type="submit" className="btn btn-primary btn-full" disabled={loginBusy}>
            {loginBusy ? '正在校验凭证...' : '登录并签发 JWT'}
          </button>
        </form>
      </ModalDialog>

      {/* Accessible Non-Auto-Dismiss Alert Modal */}
      <ModalDialog
        open={Boolean(modalAlert)}
        title={
          modalAlert?.tone === 'error'
            ? '操作提醒（需注意）'
            : modalAlert?.tone === 'success'
              ? '办理成功'
              : '系统提示'
        }
        onClose={onDismissModalAlert}
      >
        {modalAlert && (
          <div className="alert-modal-box">
            <div className={`alert-modal-icon ${modalAlert.tone}`} aria-hidden="true">
              {modalAlert.tone === 'error' ? (
                <AlertTriangle size={28} />
              ) : modalAlert.tone === 'success' ? (
                <CheckCircle2 size={28} />
              ) : (
                <Info size={28} />
              )}
            </div>
            <p style={{ margin: 0, fontSize: '1.04rem', fontWeight: 600, lineHeight: 1.6 }}>
              {modalAlert.text}
            </p>
            <button
              type="button"
              className="btn btn-primary btn-full"
              onClick={onDismissModalAlert}
            >
              我知道了
            </button>
          </div>
        )}
      </ModalDialog>
    </div>
  );
}

export function App() {
  const plugins = useMemo(() => resolveModulePlugins(), []);
  const allRouteSpecs = useMemo(() => plugins.flatMap((p) => p.routes), [plugins]);
  const allRouteMapRef = useRef(new Map(allRouteSpecs.map((r) => [r.id, r])));
  allRouteMapRef.current = new Map(allRouteSpecs.map((r) => [r.id, r]));

  const [activeRoute, setActiveRouteState] = useState<string>(() => {
    const fromHash = readHashRoute();
    return fromHash && allRouteSpecs.some((r) => r.id === fromHash) ? fromHash : 'm1-elder-hall';
  });
  const [routeParams, setRouteParams] = useState<Record<string, string> | undefined>(undefined);
  const [a11yMode, setA11yMode] = useState<A11yMode>(() => readSavedA11yMode());
  const [modalAlert, setModalAlert] = useState<{
    text: string;
    tone: 'info' | 'success' | 'error';
  } | null>(null);

  const navigate = useCallback((routeId: string, params?: Record<string, string>) => {
    setRouteParams(params);
    setActiveRouteState(routeId);
    writeHashRoute(routeId);
  }, []);

  // Sync browser back/forward hash navigation (pushState fires popstate; manual hash edits fire hashchange)
  useEffect(() => {
    const syncFromHash = () => {
      const next = readHashRoute();
      if (next && allRouteMapRef.current.has(next)) {
        setActiveRouteState(next);
      }
    };
    window.addEventListener('hashchange', syncFromHash);
    window.addEventListener('popstate', syncFromHash);
    return () => {
      window.removeEventListener('hashchange', syncFromHash);
      window.removeEventListener('popstate', syncFromHash);
    };
  }, []);

  // Restore legal route on session init / refresh (pure state update; no side-effects in updater)
  const handleSessionUserResolved = useCallback((user: User) => {
    setActiveRouteState((prev) => {
      const spec = allRouteMapRef.current.get(prev);
      if (spec && spec.allowedRoles.includes(user.role)) {
        return prev;
      }
      return defaultRouteForRole(user.role);
    });
  }, []);

  // Keep URL hash aligned when activeRoute changes without overwriting pushState history
  useEffect(() => {
    const target = `#/${activeRoute}`;
    if (window.location.hash !== target) {
      writeHashRoute(activeRoute, true);
    }
  }, [activeRoute]);

  useEffect(() => {
    document.documentElement.dataset.a11yMode = a11yMode;
    try {
      window.localStorage.setItem(A11Y_STORAGE_KEY, a11yMode);
    } catch {
      // ignore storage errors
    }
  }, [a11yMode]);

  const notify = useCallback((text: string, tone: 'info' | 'success' | 'error' = 'info') => {
    if (tone === 'info' && text.startsWith('已切换')) {
      return;
    }
    setModalAlert({ text, tone });
  }, []);

  return (
    <MockShellProvider
      activeRoute={activeRoute}
      routeParams={routeParams}
      onNavigate={navigate}
      onNotify={notify}
      onSessionUserResolved={handleSessionUserResolved}
      a11yMode={a11yMode}
      setA11yMode={setA11yMode}
    >
      <ShellFrame
        a11yMode={a11yMode}
        onChangeA11yMode={setA11yMode}
        modalAlert={modalAlert}
        onDismissModalAlert={() => setModalAlert(null)}
      />
    </MockShellProvider>
  );
}
