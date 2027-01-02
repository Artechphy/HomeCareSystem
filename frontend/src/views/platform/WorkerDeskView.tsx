import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertTriangle,
  BarChart3,
  Bell,
  Calendar,
  CheckCircle2,
  ChevronRight,
  ClipboardCheck,
  Clock,
  Coins,
  MapPin,
  RefreshCw,
} from 'lucide-react';
import { ApiClientError, m1Api } from '@/api/client';
import { m2Api } from '@/api/m2Api';
import { ModalDialog } from '@/components/ModalDialog';
import {
  formatCurrency,
  formatDuration,
  formatTotalHours,
  pickPrimaryVisit,
  relativeVisitDateLabel,
  resolveDisplayName,
  shanghaiNowParts,
  sortOrdersBySchedule,
  summarizeOrderServices,
  timeMinutes,
  workerStatusLabel,
} from '@/components/portalHelpers';
import type { ServiceItem, SettlementRecord, ShellRuntimeContext } from '@/types/domain';
import {
  frequencySummary,
  m4Api,
  type ContractView,
} from '@/views/agreement/m4Api';
import {
  CASE_KIND_LABELS,
  formatTime,
  m3Api,
  SOURCE_LABELS,
  type CaseKind,
  type RecordView,
  type VisitView,
} from '@/views/fulfillment/m3Api';

function describeErr(err: unknown): string {
  if (err instanceof ApiClientError) {
    return `${err.message}（错误码 ${err.code}${err.traceId ? ` · ${err.traceId}` : ''}）`;
  }
  if (err instanceof Error) return err.message;
  return '请求失败，请稍后重试';
}

export function WorkerDeskView({ ctx }: { ctx: ShellRuntimeContext }) {
  const { db, currentUser, backend, actions, notify, navigate } = ctx;
  const isLive = backend.mode === 'LIVE_API';

  const [nowTick, setNowTick] = useState(() => Date.now());
  useEffect(() => {
    const timer = window.setInterval(() => setNowTick(Date.now()), 30000);
    return () => window.clearInterval(timer);
  }, []);

  const nowParts = useMemo(() => shanghaiNowParts(new Date(nowTick)), [nowTick]);
  const todayIso = nowParts.isoDate;

  const [orders, setOrders] = useState<VisitView[]>([]);
  const [contracts, setContracts] = useState<ContractView[]>([]);
  const [settlements, setSettlements] = useState<SettlementRecord[]>([]);
  const [payrollFailed, setPayrollFailed] = useState(false);
  const [loading, setLoading] = useState(isLive);
  const [loadErrors, setLoadErrors] = useState<string[]>([]);
  const [selectedOrderId, setSelectedOrderId] = useState<string | null>(null);

  // Action Modals
  const [checkInOrder, setCheckInOrder] = useState<VisitView | null>(null);
  const [checkInCode, setCheckInCode] = useState('');
  const [checkInBusy, setCheckInBusy] = useState(false);

  const [checkOutOrder, setCheckOutOrder] = useState<VisitView | null>(null);
  const [checkOutSummary, setCheckOutSummary] = useState('');
  const [checkOutBusy, setCheckOutBusy] = useState(false);

  const [exceptionOrder, setExceptionOrder] = useState<VisitView | null>(null);
  const [exceptionKind, setExceptionKind] = useState<CaseKind>('MISSED');
  const [exceptionReason, setExceptionReason] = useState('');
  const [exceptionBusy, setExceptionBusy] = useState(false);

  const [detailOrder, setDetailOrder] = useState<VisitView | null>(null);
  const [detailRecord, setDetailRecord] = useState<RecordView | null>(null);

  const [contactOpen, setContactOpen] = useState(false);
  const [contactData, setContactData] = useState<{ phone: string; address: string } | null>(null);
  const [contactLoading, setContactLoading] = useState(false);
  const [contactErr, setContactErr] = useState('');

  const [returnOrder, setReturnOrder] = useState<VisitView | null>(null);
  const [returnReason, setReturnReason] = useState('');
  const [returnBusy, setReturnBusy] = useState(false);

  const openVisitContact = async (orderId: string) => {
    setContactOpen(true);
    setContactData(null);
    setContactErr('');
    setContactLoading(true);
    try {
      const res = await m1Api.fetchVisitContact(orderId);
      setContactData(res.data);
    } catch (err) {
      setContactErr(describeErr(err));
    } finally {
      setContactLoading(false);
    }
  };

  const closeVisitContact = () => {
    setContactOpen(false);
    setContactData(null);
    setContactErr('');
  };

  const handleReturnOrder = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!returnOrder || !returnReason.trim()) return;
    setReturnBusy(true);
    try {
      await m2Api.returnAssignment(returnOrder.visitId, returnReason.trim());
      notify(`已提交退单申请（指派 ${returnOrder.visitId}），系统将自动释放时段并尝试重派。`, 'success');
      setReturnOrder(null);
      setReturnReason('');
      await loadLiveDesk();
    } catch (err) {
      notify(`退单失败：${describeErr(err)}`, 'error');
      if (err instanceof ApiClientError && err.httpStatus === 409) {
        await loadLiveDesk();
      }
    } finally {
      setReturnBusy(false);
    }
  };

  const uidRef = useRef(currentUser.userId);
  uidRef.current = currentUser.userId;
  const reqSeqRef = useRef(0);

  const nameDirectory = useMemo(() => {
    const map = new Map<string, string>();
    for (const u of db.users) map.set(u.userId, u.name);
    return map;
  }, [db.users]);

  const serviceMap = useMemo(() => {
    const map = new Map<string, ServiceItem>();
    for (const s of db.serviceItems) map.set(s.serviceId, s);
    return map;
  }, [db.serviceItems]);

  const loadLiveDesk = useCallback(async () => {
    if (!isLive) {
      setLoading(false);
      setLoadErrors([]);
      return;
    }
    const seq = ++reqSeqRef.current;
    const ownerUid = currentUser.userId;
    setLoading(true);
    const errors: string[] = [];

    const [ordersRes, contractsRes, settlementsRes] = await Promise.allSettled([
      m3Api.listOrders({ pageSize: 100 }),
      m4Api.listContracts({ pageSize: 50 }),
      m1Api.fetchUnifiedSettlements({ pageSize: 100 }),
    ]);

    if (reqSeqRef.current !== seq || uidRef.current !== ownerUid) return;

    if (ordersRes.status === 'fulfilled') {
      setOrders(ordersRes.value.data.items);
    } else {
      setOrders([]);
      errors.push(`任务列表加载失败：${describeErr(ordersRes.reason)}`);
    }

    if (contractsRes.status === 'fulfilled') {
      setContracts(contractsRes.value.data.items);
    } else {
      setContracts([]);
      errors.push(`固定合同加载失败：${describeErr(contractsRes.reason)}`);
    }

    if (settlementsRes.status === 'fulfilled') {
      setSettlements(settlementsRes.value.data.items);
      setPayrollFailed(false);
    } else {
      setSettlements([]);
      setPayrollFailed(true);
      errors.push(`统一收入账单加载失败：${describeErr(settlementsRes.reason)}`);
    }

    setLoadErrors(errors);
    setLoading(false);
  }, [currentUser.userId, isLive]);

  useEffect(() => {
    void loadLiveDesk();
  }, [loadLiveDesk]);

  const effectiveOrders: VisitView[] = useMemo(() => {
    if (isLive) return orders;
    return db.workOrders
      .filter((w) => w.workerId === currentUser.userId)
      .map((w) => ({
        orderId: w.orderId,
        sourceType: w.sourceType,
        sourceId: w.sourceId,
        visitId: w.idempotencyKey,
        status: w.status,
        items: w.serviceIds.map((id) => ({
          serviceId: id,
          minutes: Math.max(30, timeMinutes(w.windowEnd) - timeMinutes(w.windowStart)),
          serviceName: serviceMap.get(id)?.name ?? id,
        })),
        elderId: w.elderId,
        workerId: w.workerId,
        serviceDate: w.serviceDate,
        startTime: w.windowStart,
        endTime: w.windowEnd,
      }));
  }, [currentUser.userId, db.workOrders, isLive, orders, serviceMap]);

  const todayOrders = useMemo(
    () =>
      sortOrdersBySchedule(
        effectiveOrders.filter(
          (o) => o.serviceDate === todayIso && !['CANCELLED', 'TERMINATED'].includes(o.status)
        )
      ),
    [effectiveOrders, todayIso]
  );

  // If today has tasks, display today's timeline; otherwise display upcoming scheduled tasks with explicit dates
  const timelineOrders = useMemo(() => {
    if (todayOrders.length > 0) return todayOrders;
    return sortOrdersBySchedule(
      effectiveOrders.filter(
        (o) => o.serviceDate >= todayIso && !['CANCELLED', 'TERMINATED'].includes(o.status)
      )
    ).slice(0, 5);
  }, [effectiveOrders, todayIso, todayOrders]);

  const defaultCurrentOrder = useMemo(
    () => pickPrimaryVisit(effectiveOrders, todayIso),
    [effectiveOrders, todayIso]
  );

  const currentOrder = useMemo(() => {
    if (selectedOrderId) {
      const hit = effectiveOrders.find((o) => o.orderId === selectedOrderId);
      if (hit) return hit;
    }
    return defaultCurrentOrder;
  }, [defaultCurrentOrder, effectiveOrders, selectedOrderId]);

  const statsSource = todayOrders.length > 0 ? todayOrders : timelineOrders;
  const statsScopeLabel = todayOrders.length > 0 ? '今日任务' : '近期已排';
  const totalMinutes = statsSource.reduce(
    (sum, o) => sum + Math.max(0, timeMinutes(o.endTime) - timeMinutes(o.startTime)),
    0
  );
  const completedCount = statsSource.filter((o) => o.status === 'COMPLETED').length;

  const pendingInvites = useMemo(() => {
    if (isLive) {
      return contracts.filter((c) => c.status === 'PENDING_CONFIRM' || Boolean(c.pendingChangeId));
    }
    return db.serviceContracts
      .filter((c) => c.workerId === currentUser.userId && c.status === 'PENDING_CONFIRM')
      .map((c) => ({
        contractId: c.contractId,
        status: c.status,
        startDate: c.startDate,
        endDate: c.endDate,
        planId: 'MOCK',
        versionNo: 1,
        terms: {
          frequency: 'WEEKLY' as const,
          weekdays: c.weekdays,
          startTime: c.windowStart,
          endTime: c.windowEnd,
          items: c.serviceIds.map((id) => ({ serviceId: id, minutes: 60 })),
          monthlySalary: c.monthlySalary,
        },
        elderId: c.elderId,
        workerId: c.workerId,
      }));
  }, [contracts, currentUser.userId, db.serviceContracts, isLive]);

  const currentMonthPrefix = todayIso.slice(0, 7);
  const incomeSummary = useMemo(() => {
    if (isLive) {
      if (payrollFailed) return { confirmed: null, pending: null, monthOnly: false };
      const monthMatched = settlements.filter((s) =>
        (s.periodLabel || '').startsWith(currentMonthPrefix)
      );
      const scope = monthMatched.length > 0 ? monthMatched : settlements;
      const confirmed = scope
        .filter((s) => s.status === 'RECORDED' || s.status === 'ADJUSTED')
        .reduce((sum, s) => sum + Number(s.amount || 0), 0);
      const pending = scope
        .filter((s) => s.status === 'PENDING')
        .reduce((sum, s) => sum + Number(s.amount || 0), 0);
      return { confirmed, pending, monthOnly: monthMatched.length > 0 };
    }
    const mine = db.settlementRecords.filter((s) => s.workerId === currentUser.userId);
    const confirmed = mine
      .filter((s) => s.status === 'RECORDED')
      .reduce((sum, s) => sum + s.amount, 0);
    const pending = mine
      .filter((s) => s.status === 'PENDING')
      .reduce((sum, s) => sum + s.amount, 0);
    return { confirmed, pending, monthOnly: false };
  }, [currentMonthPrefix, currentUser.userId, db.settlementRecords, isLive, payrollFailed, settlements]);

  const openDetail = async (order: VisitView) => {
    setDetailOrder(order);
    setDetailRecord(null);
    if (!isLive) return;
    try {
      const res = await m3Api.getRecord(order.orderId);
      setDetailRecord(res.data);
    } catch {
      setDetailRecord(null);
    }
  };

  const handleCheckIn = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!checkInOrder) return;
    setCheckInBusy(true);
    try {
      if (isLive) {
        await m3Api.checkIn(checkInOrder.orderId, checkInCode.trim());
        notify(`签到成功！工单 ${checkInOrder.orderId} 已进入「服务中」。`, 'success');
        setCheckInOrder(null);
        setCheckInCode('');
        await loadLiveDesk();
      } else {
        const res = actions.workerCheckIn(checkInOrder.orderId, checkInCode.trim());
        notify(res.message, res.ok ? 'success' : 'error');
        if (res.ok) {
          setCheckInOrder(null);
          setCheckInCode('');
        }
      }
    } catch (err) {
      notify(`服务码核验失败：${describeErr(err)}`, 'error');
    } finally {
      setCheckInBusy(false);
    }
  };

  const handleCheckOut = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!checkOutOrder || !checkOutSummary.trim()) return;
    setCheckOutBusy(true);
    try {
      if (isLive) {
        await m3Api.checkOut(checkOutOrder.orderId, checkOutSummary.trim());
        notify(`已签退提交（工单 ${checkOutOrder.orderId}），等待老人确认服务结果。`, 'success');
        setCheckOutOrder(null);
        setCheckOutSummary('');
        await loadLiveDesk();
      } else {
        const res = actions.workerCheckOut(checkOutOrder.orderId, checkOutSummary.trim());
        notify(res.message, res.ok ? 'success' : 'error');
        if (res.ok) {
          setCheckOutOrder(null);
          setCheckOutSummary('');
        }
      }
    } catch (err) {
      notify(`签退失败：${describeErr(err)}`, 'error');
    } finally {
      setCheckOutBusy(false);
    }
  };

  const handleReportException = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!exceptionOrder || !exceptionReason.trim()) return;
    setExceptionBusy(true);
    try {
      if (isLive) {
        await m3Api.reportException(exceptionOrder.orderId, exceptionKind, exceptionReason.trim());
        notify(`已登记异常（工单 ${exceptionOrder.orderId}），将由平台人工核实留痕，未跳过核码。`, 'success');
        setExceptionOrder(null);
        setExceptionReason('');
        await loadLiveDesk();
      } else {
        const res = actions.raiseException(exceptionOrder.orderId, exceptionReason.trim());
        notify(res.message, res.ok ? 'success' : 'error');
        if (res.ok) {
          setExceptionOrder(null);
          setExceptionReason('');
        }
      }
    } catch (err) {
      notify(`异常登记失败：${describeErr(err)}`, 'error');
    } finally {
      setExceptionBusy(false);
    }
  };

  return (
    <div className="worker-main-inner">
      {/* Top Bar */}
      <div className="worker-topbar-row">
        <div className="worker-title-group">
          <h1>今日工作</h1>
          <span className="worker-date-sep" aria-hidden="true" />
          <span className="worker-date-text">{nowParts.fullDateLabel}</span>
        </div>
        <div className="worker-live-clock" aria-label={`当前时间 ${nowParts.clock}`}>
          <Clock size={22} aria-hidden="true" />
          <span>{nowParts.clock}</span>
        </div>
      </div>

      {/* Honest Error Notice */}
      {loadErrors.length > 0 && (
        <div className="callout danger" role="alert" style={{ marginBottom: 0 }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '0.75rem', flexWrap: 'wrap' }}>
            <div>
              <strong>部分工作数据加载失败：</strong>
              {loadErrors.join('；')}
            </div>
            <button type="button" className="btn btn-sm" onClick={() => void loadLiveDesk()}>
              <RefreshCw size={15} aria-hidden="true" />
              重新加载
            </button>
          </div>
        </div>
      )}

      {/* Main 2-Column Asymmetric Grid */}
      <div className="worker-grid">
        {/* Left Column: Current Task + Today Timeline */}
        <div className="worker-col-stack">
          <section className="worker-current-card" aria-label="当前任务">
            <div className="worker-card-head">
              <h2 className="worker-card-title">
                <ClipboardCheck size={20} color="#1F7083" aria-hidden="true" />
                当前任务
              </h2>
              {currentOrder && (
                <span className="worker-status-pill">
                  <Clock size={15} aria-hidden="true" />
                  {workerStatusLabel(currentOrder.status)}
                </span>
              )}
            </div>

            {loading ? (
              <p className="field-hint">正在加载您的当日工作任务...</p>
            ) : currentOrder ? (
              <>
                <div className="worker-time-hero">
                  <span className="worker-time-range">
                    {currentOrder.startTime}–{currentOrder.endTime}
                  </span>
                  <span className="worker-time-divider" aria-hidden="true" />
                  <span className="worker-duration-label">
                    {formatDuration(currentOrder.startTime, currentOrder.endTime)}
                  </span>
                  {currentOrder.serviceDate !== todayIso && (
                    <span className="badge badge-brand">
                      {relativeVisitDateLabel(currentOrder.serviceDate, todayIso)} · {currentOrder.serviceDate}
                    </span>
                  )}
                </div>

                <p className="worker-task-subject">
                  {resolveDisplayName(currentOrder.elderId, nameDirectory, db.users)} ·{' '}
                  {summarizeOrderServices(currentOrder, serviceMap)}
                </p>

                <div className="worker-task-meta">
                  <span style={{ display: 'inline-flex', alignItems: 'center', gap: 5 }}>
                    <MapPin size={16} color="#1F7083" aria-hidden="true" />
                    {SOURCE_LABELS[currentOrder.sourceType]} · 受限上门资料按需核验（不在首页明文展示）
                  </span>
                </div>

                <div className="worker-action-row">
                  {currentOrder.status === 'PENDING_VISIT' && (
                    <>
                      <button
                        type="button"
                        className="worker-btn-primary"
                        onClick={() => {
                          setCheckInOrder(currentOrder);
                          setCheckInCode('');
                        }}
                      >
                        输入服务码
                      </button>
                      {isLive && currentOrder.serviceDate === todayIso && (
                        <button
                          type="button"
                          className="worker-btn-outline"
                          onClick={() => void openVisitContact(currentOrder.orderId)}
                        >
                          查看上门资料
                        </button>
                      )}
                      <button
                        type="button"
                        className="worker-btn-outline"
                        onClick={() => void openDetail(currentOrder)}
                      >
                        查看详情
                      </button>
                      {isLive && currentOrder.sourceType === 'RESERVATION' && (
                        <button
                          type="button"
                          className="worker-text-action"
                          onClick={() => {
                            setReturnOrder(currentOrder);
                            setReturnReason('');
                          }}
                        >
                          申请退单
                        </button>
                      )}
                      <button
                        type="button"
                        className="worker-text-action"
                        onClick={() => {
                          setExceptionOrder(currentOrder);
                          setExceptionKind('MISSED');
                          setExceptionReason('');
                        }}
                      >
                        无法核码?
                      </button>
                    </>
                  )}

                  {currentOrder.status === 'IN_SERVICE' && (
                    <>
                      <button
                        type="button"
                        className="worker-btn-primary"
                        onClick={() => {
                          setCheckOutOrder(currentOrder);
                          setCheckOutSummary('');
                        }}
                      >
                        填写说明签退
                      </button>
                      {isLive && currentOrder.serviceDate === todayIso && (
                        <button
                          type="button"
                          className="worker-btn-outline"
                          onClick={() => void openVisitContact(currentOrder.orderId)}
                        >
                          查看上门资料
                        </button>
                      )}
                      <button
                        type="button"
                        className="worker-btn-outline"
                        onClick={() => void openDetail(currentOrder)}
                      >
                        查看详情
                      </button>
                      <button
                        type="button"
                        className="worker-text-action"
                        onClick={() => {
                          setExceptionOrder(currentOrder);
                          setExceptionKind('INCOMPLETE');
                          setExceptionReason('');
                        }}
                      >
                        上报异常
                      </button>
                    </>
                  )}

                  {currentOrder.status !== 'PENDING_VISIT' && currentOrder.status !== 'IN_SERVICE' && (
                    <>
                      <button
                        type="button"
                        className="worker-btn-outline"
                        onClick={() => void openDetail(currentOrder)}
                      >
                        查看详情
                      </button>
                      <button
                        type="button"
                        className="worker-text-action"
                        onClick={() => navigate('m3-fulfillment-view')}
                      >
                        前往我的任务
                      </button>
                    </>
                  )}
                </div>
              </>
            ) : (
              <div>
                <p className="worker-task-subject" style={{ marginBottom: '0.5rem' }}>
                  当前暂无待执行任务
                </p>
                <p className="field-hint" style={{ marginBottom: '1rem' }}>
                  您可以在工作日历发布可用时间段，或在固定合同中查看待处理邀请。
                </p>
                <button
                  type="button"
                  className="worker-btn-primary"
                  onClick={() => navigate('m1-worker-calendar')}
                >
                  去工作日历发布时段
                </button>
              </div>
            )}
          </section>

          {/* Today Timeline */}
          <section className="worker-surface" aria-label="今日时间轴">
            <div className="worker-card-head">
              <h2 className="worker-card-title">
                <Calendar size={20} color="#1F7083" aria-hidden="true" />
                {todayOrders.length > 0 ? '今日时间轴' : '近期排班时间轴'}
              </h2>
              <button
                type="button"
                className="elder-link-btn"
                style={{ color: '#1F7083', minBlockSize: 34, fontSize: '0.92rem' }}
                onClick={() => navigate('m1-worker-calendar')}
              >
                工作日历
                <ChevronRight size={17} aria-hidden="true" />
              </button>
            </div>

            {timelineOrders.length > 0 ? (
              <ul className="worker-timeline">
                {timelineOrders.map((order, idx) => {
                  const prev = idx > 0 ? timelineOrders[idx - 1] : null;
                  const tightTransition =
                    prev &&
                    prev.serviceDate === order.serviceDate &&
                    prev.endTime === order.startTime;
                  const isActive = currentOrder?.orderId === order.orderId;
                  return (
                    <li key={order.orderId}>
                      {tightTransition && (
                        <div
                          className="field-hint"
                          style={{
                            color: '#B26510',
                            paddingLeft: '2.35rem',
                            paddingBottom: '0.2rem',
                            fontSize: '0.82rem',
                            fontWeight: 600,
                          }}
                        >
                          衔接提醒：紧接上一单 {prev.endTime} 结束，请预留出行衔接
                        </div>
                      )}
                      <button
                        type="button"
                        className={`worker-tl-item ${isActive ? 'is-active' : ''}`}
                        style={{ width: '100%', textAlign: 'left', background: isActive ? undefined : 'transparent' }}
                        onClick={() => setSelectedOrderId(order.orderId)}
                      >
                        <span className="worker-tl-rail" aria-hidden="true">
                          <span className="worker-tl-dot" />
                        </span>
                        <span className="worker-tl-content">
                          <span className="worker-tl-left">
                            <span className="worker-tl-time">
                              {order.serviceDate !== todayIso
                                ? `${relativeVisitDateLabel(order.serviceDate, todayIso)} `
                                : ''}
                              {order.startTime}–{order.endTime}
                            </span>
                            <span className="worker-tl-sep" aria-hidden="true" />
                            <span style={{ fontWeight: 700, color: 'var(--worker-ink)' }}>
                              {summarizeOrderServices(order, serviceMap)}
                            </span>
                            <span style={{ color: 'var(--worker-ink-muted)', fontWeight: 600 }}>
                              {resolveDisplayName(order.elderId, nameDirectory, db.users)}
                            </span>
                          </span>
                          <span
                            className={`worker-tl-tag ${
                              order.sourceType === 'RESERVATION' ? 'temp' : 'contract'
                            }`}
                          >
                            {order.sourceType === 'RESERVATION' ? '临时任务' : '固定任务'}
                          </span>
                        </span>
                      </button>
                    </li>
                  );
                })}
              </ul>
            ) : (
              <p className="field-hint" style={{ margin: '0.5rem 0' }}>
                今日与近期均无待上门任务，点击右上角「工作日历」可发布空闲时段。
              </p>
            )}
          </section>
        </div>

        {/* Right Column: Overview + Pending Invites + Monthly Income */}
        <div className="worker-col-stack">
          {/* Card 1: Overview */}
          <section className="worker-surface" aria-label="工作概况">
            <div className="worker-card-head" style={{ marginBottom: '0.65rem' }}>
              <h2 className="worker-card-title">
                <BarChart3 size={20} color="#1F7083" aria-hidden="true" />
                工作概况
              </h2>
              <span className="field-hint" style={{ fontSize: '0.8rem' }}>
                {todayOrders.length > 0 ? '今日统计' : '近期排班'}
              </span>
            </div>
            <div className="worker-metrics-3">
              <div className="worker-metric-cell">
                <ClipboardCheck size={20} color="#1F7083" aria-hidden="true" />
                <div className="worker-metric-val">
                  {statsSource.length}
                  <span className="worker-metric-unit">项</span>
                </div>
                <div className="worker-metric-label">{statsScopeLabel}</div>
              </div>
              <div className="worker-metric-cell">
                <Clock size={20} color="#1F7083" aria-hidden="true" />
                <div className="worker-metric-val">{formatTotalHours(totalMinutes)}</div>
                <div className="worker-metric-label">总时长</div>
              </div>
              <div className="worker-metric-cell">
                <CheckCircle2 size={20} color="#1F7083" aria-hidden="true" />
                <div className="worker-metric-val">
                  {completedCount}
                  <span className="worker-metric-unit">项</span>
                </div>
                <div className="worker-metric-label">已完成</div>
              </div>
            </div>
          </section>

          {/* Card 2: Pending Contract Invites */}
          <section className="worker-surface" aria-label="待处理邀请">
            <div className="worker-card-head" style={{ marginBottom: '0.7rem' }}>
              <h2 className="worker-card-title">
                <Bell size={20} color="#1F7083" aria-hidden="true" />
                待处理邀请
                <span className="worker-count-badge">{pendingInvites.length}</span>
              </h2>
            </div>

            {pendingInvites.length > 0 ? (
              <div style={{ display: 'flex', flexDirection: 'column', gap: '0.65rem' }}>
                {pendingInvites.slice(0, 2).map((c) => {
                  const svcLabel = c.terms.items
                    .map((it) => serviceMap.get(it.serviceId)?.name ?? it.serviceId)
                    .join('、');
                  return (
                    <div key={c.contractId} className="worker-invite-row">
                      <div style={{ minWidth: 0 }}>
                        <div style={{ fontWeight: 700, color: 'var(--worker-ink)', fontSize: '0.96rem' }}>
                          固定服务 · {svcLabel}
                        </div>
                        <div className="field-hint" style={{ marginTop: 3 }}>
                          {frequencySummary(c.terms)} {c.terms.startTime}–{c.terms.endTime}
                        </div>
                      </div>
                      <button
                        type="button"
                        className="btn btn-sm"
                        style={{ borderColor: '#1F7083', color: '#1F7083' }}
                        onClick={() => navigate('m4-contract-view')}
                      >
                        查看邀请
                      </button>
                    </div>
                  );
                })}
              </div>
            ) : (
              <p className="field-hint" style={{ margin: '0.35rem 0 0' }}>
                暂无待确认的固定合同邀请或变更申请。
              </p>
            )}
          </section>

          {/* Card 3: Monthly Income (Honest real M4 data + explicit M2 gap note) */}
          <section className="worker-surface" aria-label="本月收入">
            <div className="worker-card-head" style={{ marginBottom: '0.5rem' }}>
              <h2 className="worker-card-title">
                <Coins size={20} color="#1F7083" aria-hidden="true" />
                本月收入
              </h2>
              <button
                type="button"
                className="elder-link-btn"
                style={{ color: '#1F7083', minBlockSize: 32, fontSize: '0.9rem' }}
                onClick={() => navigate('m1-worker-income')}
              >
                查看明细
                <ChevronRight size={16} aria-hidden="true" />
              </button>
            </div>

            {payrollFailed ? (
              <p className="field-hint" style={{ color: 'var(--status-danger)', margin: '0.5rem 0' }}>
                双轨收入账单查询失败，未以零替代。请刷新重试。
              </p>
            ) : (
              <>
                <div className="worker-income-row">
                  <span style={{ fontWeight: 600, color: 'var(--worker-ink-muted)' }}>已确认收入</span>
                  <span className="worker-income-confirmed">
                    {formatCurrency(incomeSummary.confirmed)}
                  </span>
                </div>
                <div className="worker-income-row">
                  <span style={{ fontWeight: 600, color: 'var(--worker-ink-muted)' }}>待核对</span>
                  <span className="worker-income-pending">
                    {formatCurrency(incomeSummary.pending)}
                  </span>
                </div>
              </>
            )}

            {isLive && (
              <p className="field-hint" style={{ margin: '0.55rem 0 0', fontSize: '0.78rem', lineHeight: 1.45 }}>
                口径说明：已接入统一双轨只读账单（按次预约 M2 + 固定合同月薪 M4，
                {incomeSummary.monthOnly ? `当前统计 ${currentMonthPrefix}` : '当前汇总已入账与待核对记录'}
                ），待核对金额不计入实收。
              </p>
            )}
          </section>
        </div>
      </div>

      {/* Modal 1: Check-In with 6-Digit Service Code */}
      <ModalDialog
        open={Boolean(checkInOrder)}
        title="输入服务码签到"
        onClose={() => setCheckInOrder(null)}
      >
        {checkInOrder && (
          <form className="form-grid" onSubmit={(e) => void handleCheckIn(e)}>
            <div className="callout" style={{ marginBottom: 0 }}>
              <div><strong>工单号：</strong><span className="mono">{checkInOrder.orderId}</span></div>
              <div>
                <strong>服务对象：</strong>
                {resolveDisplayName(checkInOrder.elderId, nameDirectory, db.users)} ·{' '}
                {summarizeOrderServices(checkInOrder, serviceMap)}
              </div>
              <div>
                <strong>约定窗口：</strong>
                {checkInOrder.serviceDate} {checkInOrder.startTime}–{checkInOrder.endTime}
              </div>
            </div>

            <div className="field">
              <label htmlFor="m3-checkin-code">请输入老人当面出示的 6 位数字服务码</label>
              <input
                id="m3-checkin-code"
                type="text"
                inputMode="numeric"
                autoComplete="one-time-code"
                maxLength={6}
                required
                placeholder="例如：6 位数字服务码"
                value={checkInCode}
                onChange={(e) => setCheckInCode(e.target.value.replace(/\s+/g, ''))}
              />
              <span className="field-hint">
                连续输错 5 次将被锁定；如老人无法提供服务码，请关闭本窗口并点击「无法核码?」登记异常。
              </span>
            </div>

            <button type="submit" className="worker-btn-primary btn-full" disabled={checkInBusy}>
              {checkInBusy ? '核验签到中...' : '确认签到'}
            </button>
          </form>
        )}
      </ModalDialog>

      {/* Modal 2: Check-Out with Summary */}
      <ModalDialog
        open={Boolean(checkOutOrder)}
        title="填写服务说明并签退"
        onClose={() => setCheckOutOrder(null)}
      >
        {checkOutOrder && (
          <form className="form-grid" onSubmit={(e) => void handleCheckOut(e)}>
            <div className="field">
              <label htmlFor="m3-checkout-summary">本次服务完成说明（必填）</label>
              <textarea
                id="m3-checkout-summary"
                rows={3}
                required
                placeholder="请简述实际完成的服务内容、特别注意项及交接情况"
                value={checkOutSummary}
                onChange={(e) => setCheckOutSummary(e.target.value)}
              />
            </div>
            <button type="submit" className="worker-btn-primary btn-full" disabled={checkOutBusy}>
              {checkOutBusy ? '提交签退中...' : '确认签退'}
            </button>
          </form>
        )}
      </ModalDialog>

      {/* Modal 3: Unable to Verify Code -> Exception Reporting (NEVER bypasses check-in!) */}
      <ModalDialog
        open={Boolean(exceptionOrder)}
        title="无法核码 / 异常登记与人工核实"
        onClose={() => setExceptionOrder(null)}
      >
        {exceptionOrder && (
          <form className="form-grid" onSubmit={(e) => void handleReportException(e)}>
            <div className="callout warn" style={{ marginBottom: 0 }}>
              <AlertTriangle size={17} style={{ verticalAlign: 'text-bottom', marginRight: 6 }} aria-hidden="true" />
              <strong>业务规则提示：</strong>
              无法核码时不允许直接签到。提交异常登记后将留痕并交由平台人工核实。
            </div>
            <div className="field">
              <label htmlFor="worker-exc-kind">异常类型</label>
              <select
                id="worker-exc-kind"
                value={exceptionKind}
                onChange={(e) => setExceptionKind(e.target.value as CaseKind)}
              >
                {(Object.keys(CASE_KIND_LABELS) as CaseKind[]).map((k) => (
                  <option key={k} value={k}>
                    {CASE_KIND_LABELS[k]}
                  </option>
                ))}
              </select>
            </div>
            <div className="field">
              <label htmlFor="worker-exc-reason">现场情况说明（必填）</label>
              <textarea
                id="worker-exc-reason"
                rows={3}
                required
                placeholder="例如：老人手机没电无法查看服务码，已现场核实身份，申请平台人工核验"
                value={exceptionReason}
                onChange={(e) => setExceptionReason(e.target.value)}
              />
            </div>
            <button type="submit" className="btn btn-danger btn-full" disabled={exceptionBusy}>
              {exceptionBusy ? '提交登记中...' : '提交异常登记'}
            </button>
          </form>
        )}
      </ModalDialog>

      {/* Modal 4: Task Detail */}
      <ModalDialog
        open={Boolean(detailOrder)}
        title="任务详情"
        onClose={() => setDetailOrder(null)}
      >
        {detailOrder && (
          <div className="form-grid">
            <div className="callout" style={{ marginBottom: 0 }}>
              <div><strong>工单号：</strong><span className="mono">{detailOrder.orderId}</span></div>
              <div><strong>来源：</strong>{SOURCE_LABELS[detailOrder.sourceType]}</div>
              <div><strong>状态：</strong>{workerStatusLabel(detailOrder.status)}</div>
              <div>
                <strong>服务对象：</strong>
                {resolveDisplayName(detailOrder.elderId, nameDirectory, db.users)}
              </div>
              <div>
                <strong>时间窗口：</strong>
                {detailOrder.serviceDate} {detailOrder.startTime}–{detailOrder.endTime}
              </div>
            </div>

            <div>
              <strong>约定项目与时长：</strong>
              <ul style={{ margin: '0.4rem 0 0', paddingLeft: '1.25rem' }}>
                {detailOrder.items.map((it) => (
                  <li key={it.serviceId}>
                    {it.serviceName}（{it.minutes} 分钟）
                  </li>
                ))}
              </ul>
            </div>

            {detailRecord && (detailRecord.checkinAt || detailRecord.checkoutAt) && (
              <div className="card" style={{ marginBottom: 0 }}>
                <div>签到时间：{formatTime(detailRecord.checkinAt)}</div>
                <div>签退时间：{formatTime(detailRecord.checkoutAt)}</div>
                {detailRecord.summary && <div>服务说明：{detailRecord.summary}</div>}
              </div>
            )}

            <button
              type="button"
              className="btn"
              onClick={() => {
                setDetailOrder(null);
                navigate('m3-fulfillment-view', { orderId: detailOrder.orderId });
              }}
            >
              前往「我的任务」查看更多记录
            </button>
          </div>
        )}
      </ModalDialog>

      {/* Modal 5: Restricted Visit Contact (Cache-Control: no-store, cleared on close) */}
      <ModalDialog
        open={contactOpen}
        title="当次上门联系资料（受限授权）"
        onClose={closeVisitContact}
      >
        <div className="form-grid">
          <div className="callout" style={{ marginBottom: 0 }}>
            仅限当次有效指派劳务在服务当天且未签退前按需查看，不落盘缓存，关闭弹窗后立即清除。
          </div>
          {contactLoading ? (
            <p className="field-hint">正在向平台核验工单归属并读取受限资料...</p>
          ) : contactErr ? (
            <div className="callout danger" role="alert" style={{ marginBottom: 0 }}>
              {contactErr}
            </div>
          ) : contactData ? (
            <div className="card" style={{ marginBottom: 0 }}>
              <div><strong>联系电话：</strong><span className="mono">{contactData.phone}</span></div>
              <div style={{ marginTop: 6 }}><strong>上门住址：</strong>{contactData.address}</div>
            </div>
          ) : null}
          <button type="button" className="btn btn-primary btn-full" onClick={closeVisitContact}>
            关闭并清除显示
          </button>
        </div>
      </ModalDialog>

      {/* Modal 6: Worker Return/Give-Back Temporary Order */}
      <ModalDialog
        open={Boolean(returnOrder)}
        title={`临时单退单申请：${returnOrder?.orderId ?? ''}`}
        onClose={() => setReturnOrder(null)}
      >
        {returnOrder && (
          <form className="form-grid" onSubmit={(e) => void handleReturnOrder(e)}>
            <div className="callout warn" style={{ marginBottom: 0 }}>
              退单仅限开工签到前操作；提交后旧工单立即撤销、您的该时段占用释放，系统将自动尝试匹配其他劳务，同一预约不再派回给您。
            </div>
            <div className="field">
              <label htmlFor="worker-return-reason">退单原因（必填）</label>
              <textarea
                id="worker-return-reason"
                rows={3}
                required
                placeholder="例如：突发交通延误无法按时上门"
                value={returnReason}
                onChange={(e) => setReturnReason(e.target.value)}
              />
            </div>
            <div style={{ display: 'flex', gap: '0.6rem', justifyContent: 'flex-end' }}>
              <button type="button" className="btn" onClick={() => setReturnOrder(null)}>
                取消
              </button>
              <button type="submit" className="btn btn-danger" disabled={returnBusy}>
                {returnBusy ? '提交中...' : '确认退单'}
              </button>
            </div>
          </form>
        )}
      </ModalDialog>
    </div>
  );
}
