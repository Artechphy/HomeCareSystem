import { useCallback, useEffect, useMemo, useState } from 'react';
import {
  Accessibility,
  AlertTriangle,
  ArrowUp,
  Briefcase,
  CalendarClock,
  CheckCircle2,
  ClipboardCheck,
  Database,
  FileText,
  HeartHandshake,
  Home,
  Info,
  Lock,
  Monitor,
  ShieldCheck,
  Smartphone,
  UserRound,
} from 'lucide-react';
import { ModalDialog } from './components/ModalDialog';
import { MockShellProvider, useShell } from './mock/mockStore';
import { ROLE_LABELS } from './mock/seedData';
import { resolveModulePlugins } from './registry/moduleRegistry';
import type { ModuleRouteSpec, RoleCode } from './types/domain';

type A11yMode = 'standard' | 'care-large' | 'high-contrast';
type ViewportPref = 'auto' | 'mobile' | 'wide';

function defaultRouteForRole(role: RoleCode): string {
  if (role === 'ELDER') return 'm1-elder-hall';
  if (role === 'WORKER') return 'm1-worker-desk';
  return 'm1-admin-console';
}

function getTabIcon(routeId: string) {
  switch (routeId) {
    case 'm1-elder-hall':
      return <Home size={20} aria-hidden="true" />;
    case 'm1-worker-desk':
      return <Briefcase size={20} aria-hidden="true" />;
    case 'm2-dispatch-view':
      return <CalendarClock size={20} aria-hidden="true" />;
    case 'm3-fulfillment-view':
      return <ClipboardCheck size={20} aria-hidden="true" />;
    case 'm4-contract-view':
      return <FileText size={20} aria-hidden="true" />;
    default:
      return <Database size={20} aria-hidden="true" />;
  }
}

function getShortTabLabel(route: ModuleRouteSpec): string {
  if (route.id === 'm1-elder-hall') return '服务大厅';
  if (route.id === 'm1-worker-desk') return '工作台';
  if (route.id === 'm2-dispatch-view') return '时间窗口';
  if (route.id === 'm3-fulfillment-view') return '工单确认';
  if (route.id === 'm4-contract-view') return '长期合同';
  return route.label;
}

function ShellFrame({
  a11yMode,
  onChangeA11yMode,
  showA11yBar,
  onToggleA11yBar,
  viewportPref,
  onChangeViewportPref,
  modalAlert,
  onDismissModalAlert,
}: {
  a11yMode: A11yMode;
  onChangeA11yMode: (mode: A11yMode) => void;
  showA11yBar: boolean;
  onToggleA11yBar: () => void;
  viewportPref: ViewportPref;
  onChangeViewportPref: (pref: ViewportPref) => void;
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

  // 自动双端形态：老人端/劳务端默认移动 App 形态，管理后台与 Mock 数据视图默认宽屏 Web 中台
  const isDataOrAdminRoute =
    activeRoute === 'm1-data-model' ||
    activeRoute === 'm1-admin-console' ||
    ctx.currentUser.role === 'ADMIN';

  const useMobileAppFrame =
    !isDataOrAdminRoute &&
    (viewportPref === 'mobile' || (viewportPref === 'auto' && ctx.currentUser.role !== 'ADMIN'));

  const mobileTabs = authorizedRoutes.filter((r) => r.id !== 'm1-data-model').slice(0, 4);

  const [loginOpen, setLoginOpen] = useState(false);
  const [loginAccount, setLoginAccount] = useState('U-ADMIN-01');
  const [loginPassword, setLoginPassword] = useState('HomeCare@2026');
  const [loginBusy, setLoginBusy] = useState(false);

  const handleRoleSwitch = (role: RoleCode) => {
    void switchUserByRole(role);
    // 切换至老人端时，默认引导进入大字关怀体验（用户可随时在工具条切回标准）
    if (role === 'ELDER' && a11yMode === 'standard') {
      onChangeA11yMode('care-large');
    }
    ctx.navigate(defaultRouteForRole(role));
  };

  const handleManualLogin = async (e: React.FormEvent) => {
    e.preventDefault();
    setLoginBusy(true);
    const res = await ctx.actions.loginWithPassword(loginAccount, loginPassword);
    setLoginBusy(false);
    if (res.ok) {
      setLoginOpen(false);
      const targetUser = ctx.db.users.find(
        (u) => u.userId === loginAccount.trim() || u.phone === loginAccount.trim()
      );
      if (targetUser) {
        ctx.navigate(defaultRouteForRole(targetUser.role));
      }
    }
    ctx.notify(res.message, res.ok ? 'success' : 'error');
  };

  const renderUnauthorized = () => (
    <section className="card" role="alert">
      <span className="badge badge-danger">403 Forbidden · 路由级 + 后端双层 RBAC 拦截</span>
      <h1 style={{ marginTop: '0.65rem' }}>当前角色无权访问「{currentRoute.label}」</h1>
      <p className="page-subtitle" style={{ marginBottom: '1rem' }}>
        当前会话角色为 <strong className="mono">{ctx.currentUser.role}</strong>，该视图仅允许{' '}
        <strong className="mono">{currentRoute.allowedRoles.join(' / ')}</strong> 访问。本界面演示平台框架不依赖“仅隐藏前端按钮”实现权限控制。
      </p>
      <div style={{ display: 'flex', gap: '0.6rem', flexWrap: 'wrap' }}>
        <button
          type="button"
          className="btn btn-primary"
          onClick={() => ctx.navigate(defaultRouteForRole(ctx.currentUser.role))}
        >
          返回我的合法工作入口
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

  return (
    <div className="app-shell" id="page-top">
      <a href="#main-content" className="skip-link visually-hidden">
        跳至主内容区
      </a>

      {/* 铁路 12306 风格：无障碍适老工具条 */}
      {showA11yBar && (
        <div className="a11y-toolbar" role="region" aria-label="适老化与无障碍调节工具栏">
          <div className="a11y-toolbar-group">
            <span style={{ fontWeight: 700, display: 'inline-flex', alignItems: 'center', gap: 6 }}>
              <Accessibility size={16} aria-hidden="true" />
              无障碍关怀工具栏：
            </span>
            <button
              type="button"
              className="a11y-chip"
              aria-pressed={a11yMode === 'standard'}
              onClick={() => onChangeA11yMode('standard')}
            >
              标准字号
            </button>
            <button
              type="button"
              className="a11y-chip"
              aria-pressed={a11yMode === 'care-large'}
              onClick={() => onChangeA11yMode('care-large')}
            >
              大字关怀版
            </button>
            <button
              type="button"
              className="a11y-chip"
              aria-pressed={a11yMode === 'high-contrast'}
              onClick={() => onChangeA11yMode('high-contrast')}
            >
              超高对比度
            </button>
          </div>

          <div className="a11y-toolbar-group">
            {!isDataOrAdminRoute && (
              <>
                <button
                  type="button"
                  className="a11y-chip"
                  aria-pressed={useMobileAppFrame}
                  onClick={() => onChangeViewportPref('mobile')}
                >
                  <Smartphone size={14} aria-hidden="true" />
                  App 手机视图
                </button>
                <button
                  type="button"
                  className="a11y-chip"
                  aria-pressed={!useMobileAppFrame}
                  onClick={() => onChangeViewportPref('wide')}
                >
                  <Monitor size={14} aria-hidden="true" />
                  宽屏展开
                </button>
              </>
            )}
            <button
              type="button"
              className="a11y-chip"
              onClick={() => {
                onChangeA11yMode('standard');
                onChangeViewportPref('auto');
              }}
            >
              恢复默认
            </button>
          </div>
        </div>
      )}

      {/* 政务信任蓝主顶栏 */}
      <header className="topbar">
        <div className="brand-group">
          <div className="brand-mark" aria-hidden="true">
            <HeartHandshake size={24} />
          </div>
          <div>
            <div className="brand-title">安居照护 · 居家养老服务平台</div>
            <div className="brand-sub">
              {ctx.backend.mode === 'LIVE_API'
                ? `Spring Boot 3 + PG16 实时联调中 · 数据库 ${ctx.backend.databaseStatus} · 已挂载 ${ctx.backend.mountedModules.length} 个后端模块`
                : '政务适老化风格样张 · 本地 Mock 离线模式（未连接 8080 后端）'}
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
              老人端 App
            </button>
            <button
              type="button"
              className="role-btn"
              aria-pressed={ctx.currentUser.role === 'WORKER'}
              onClick={() => handleRoleSwitch('WORKER')}
            >
              <Briefcase size={15} aria-hidden="true" />
              劳务端 App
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
            className="topbar-ghost-btn"
            aria-pressed={showA11yBar}
            onClick={onToggleA11yBar}
          >
            <Accessibility size={16} aria-hidden="true" />
            关怀工具条
          </button>

          <button
            type="button"
            className="topbar-ghost-btn"
            onClick={() => setLoginOpen(true)}
          >
            <Lock size={16} aria-hidden="true" />
            {ctx.backend.mode === 'LIVE_API' ? 'JWT 实名登录' : '账号登录'}
          </button>

          <button
            type="button"
            className="topbar-ghost-btn"
            aria-pressed={activeRoute === 'm1-data-model'}
            onClick={() => ctx.navigate('m1-data-model')}
          >
            <Database size={16} aria-hidden="true" />
            Mock 数据视图
          </button>
        </div>
      </header>

      {/* 双端自适应承载区 */}
      {useMobileAppFrame ? (
        <div className="mobile-stage">
          <div className="mobile-device">
            <div className="mobile-status-bar">
              <span>
                {ctx.currentUser.role === 'ELDER' ? '安居照护 · 长辈关怀版' : '安居照护 · 劳务工作台'}
              </span>
              <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                {sameRoleAccounts.length > 1 && (
                  <label style={{ display: 'inline-flex', alignItems: 'center', gap: 4 }}>
                    <span className="visually-hidden">切换账号</span>
                    <select
                      aria-label="切换当前角色账号"
                      value={ctx.currentUser.userId}
                      onChange={(e) => switchUserById(e.target.value)}
                      style={{
                        fontSize: '0.75rem',
                        borderRadius: 6,
                        border: '1px solid rgba(255,255,255,0.45)',
                        background: 'rgba(255,255,255,0.16)',
                        color: '#fff',
                        padding: '2px 6px',
                      }}
                    >
                      {sameRoleAccounts.map((acc) => (
                        <option key={acc.userId} value={acc.userId} style={{ color: '#111827' }}>
                          {acc.name}
                        </option>
                      ))}
                    </select>
                  </label>
                )}
                <span>{a11yMode === 'care-large' ? '大字版' : a11yMode === 'high-contrast' ? '高对比' : '标准'}</span>
              </div>
            </div>

            <main id="main-content" className="mobile-scroll-body" tabIndex={-1}>
              {isAllowed ? (
                activeRoute === 'm1-elder-hall' ? (
                  currentRoute.render(ctx)
                ) : (
                  <div className="mobile-inner-pad">{currentRoute.render(ctx)}</div>
                )
              ) : (
                <div className="mobile-inner-pad">{renderUnauthorized()}</div>
              )}
            </main>

            <nav className="mobile-tabbar" aria-label="App 底部主导航">
              {mobileTabs.map((route) => {
                const count = route.badgeCount ? route.badgeCount(ctx) : 0;
                return (
                  <button
                    key={route.id}
                    type="button"
                    className="mobile-tab-btn"
                    aria-current={activeRoute === route.id ? 'page' : undefined}
                    onClick={() => ctx.navigate(route.id)}
                  >
                    {getTabIcon(route.id)}
                    <span>{getShortTabLabel(route)}</span>
                    {count > 0 && <span className="mobile-tab-badge">{count}</span>}
                  </button>
                );
              })}
            </nav>
          </div>
        </div>
      ) : (
        <div className="shell-body">
          <aside className="sidebar" aria-label="模块导航与角色账号切换">
            <div>
              <p className="nav-section-title">
                {ctx.backend.mode === 'LIVE_API'
                  ? '当前登录态（Spring Boot JWT）'
                  : '当前登录态（Mock 会话）'}
              </p>
              <div
                style={{
                  padding: '0.7rem 0.8rem',
                  borderRadius: 'var(--radius-sm)',
                  background: 'var(--brand-soft)',
                  border: '1px solid var(--brand-border)',
                }}
              >
                <div style={{ fontWeight: 800, fontSize: '0.96rem' }}>
                  {ctx.currentUser.name}{' '}
                  <span className="mono" style={{ fontWeight: 500, color: 'var(--ink-secondary)' }}>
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
                      style={{ minBlockSize: 38, fontSize: '0.86rem', padding: '0.25rem 0.5rem' }}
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
                        <Lock size={15} aria-hidden="true" />
                      </button>
                    </li>
                  ))}
                </ul>
              </nav>
            )}
          </aside>

          <main id="main-content" className="main-content" tabIndex={-1}>
            {isAllowed ? currentRoute.render(ctx) : renderUnauthorized()}
          </main>
        </div>
      )}

      {/* 支付宝关怀版参考：右下角一键回顶 */}
      <button
        type="button"
        className="fab-top"
        aria-label="回到页面顶部"
        onClick={() => window.scrollTo({ top: 0, behavior: 'smooth' })}
      >
        <ArrowUp size={18} aria-hidden="true" />
        回顶部
      </button>

      <ModalDialog
        open={loginOpen}
        title="三方统一身份登录（BCrypt + JWT）"
        onClose={() => setLoginOpen(false)}
      >
        <form className="form-grid" onSubmit={handleManualLogin}>
          <p className="field-hint" style={{ margin: 0 }}>
            支持输入账号 ID（如 <code className="mono">U-ELDER-01</code>、<code className="mono">U-WORKER-01</code>、<code className="mono">U-ADMIN-01</code>）或手机号，演示种子默认密码 <code className="mono">HomeCare@2026</code>。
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

      {/* T/NIFA 27-2023 适老化规范：用带「我知道了」按钮的模态弹窗替代自动消失的 Toast */}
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
  const [activeRoute, setActiveRoute] = useState<string>('m1-elder-hall');
  const [a11yMode, setA11yMode] = useState<A11yMode>('care-large');
  const [showA11yBar, setShowA11yBar] = useState<boolean>(true);
  const [viewportPref, setViewportPref] = useState<ViewportPref>('auto');
  const [modalAlert, setModalAlert] = useState<{
    text: string;
    tone: 'info' | 'success' | 'error';
  } | null>(null);

  useEffect(() => {
    document.documentElement.dataset.a11yMode = a11yMode;
  }, [a11yMode]);

  const notify = useCallback((text: string, tone: 'info' | 'success' | 'error' = 'info') => {
    // 切换身份的轻通知不强制弹窗打断，业务提交/冲突报错/成功结果均用非自动消失弹窗
    if (tone === 'info' && text.startsWith('已切换')) {
      return;
    }
    setModalAlert({ text, tone });
  }, []);

  return (
    <MockShellProvider
      activeRoute={activeRoute}
      onNavigate={setActiveRoute}
      onNotify={notify}
    >
      <ShellFrame
        a11yMode={a11yMode}
        onChangeA11yMode={setA11yMode}
        showA11yBar={showA11yBar}
        onToggleA11yBar={() => setShowA11yBar((v) => !v)}
        viewportPref={viewportPref}
        onChangeViewportPref={setViewportPref}
        modalAlert={modalAlert}
        onDismissModalAlert={() => setModalAlert(null)}
      />
    </MockShellProvider>
  );
}
