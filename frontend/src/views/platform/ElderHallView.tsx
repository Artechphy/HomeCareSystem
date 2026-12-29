import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertTriangle,
  CalendarCheck2,
  CheckCircle2,
  ChevronRight,
  Clock,
  HelpCircle,
  QrCode,
  RefreshCw,
  ShieldAlert,
  Sparkles,
} from 'lucide-react';
import elderHeroLiving from '@/media/elder-hero-living.jpg';
import { ApiClientError } from '@/api/client';
import { m2Api, type M2QuoteDto, type M2ReservationDto } from '@/api/m2Api';
import { SunriseGreetingIcon } from '@/components/BrandLogo';
import { ModalDialog } from '@/components/ModalDialog';
import {
  buildWeekDays,
  elderStatusLabel,
  formatCurrency,
  isNearVisitWindow,
  pickPrimaryVisit,
  relativeVisitDateLabel,
  resolveDisplayName,
  shanghaiNowParts,
  sortOrdersBySchedule,
  summarizeOrderServices,
  timeGreeting,
  timeMinutes,
} from '@/components/portalHelpers';
import { PendingDocIcon, ServiceArtIcon } from '@/components/ServiceArtIcon';
import type { ServiceItem, ShellRuntimeContext } from '@/types/domain';
import {
  frequencySummary,
  m4Api,
  newRequestId,
  type ContractView,
} from '@/views/agreement/m4Api';
import {
  formatTime,
  m3Api,
  SOURCE_LABELS,
  type PassView,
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

export function ElderHallView({ ctx }: { ctx: ShellRuntimeContext }) {
  const { db, currentUser, backend, actions, notify, navigate } = ctx;
  const isLive = backend.mode === 'LIVE_API';

  const nowParts = shanghaiNowParts();
  const todayIso = nowParts.isoDate;
  const weekDays = useMemo(() => buildWeekDays(todayIso), [todayIso]);

  const [selectedDay, setSelectedDay] = useState<string>(todayIso);
  const [orders, setOrders] = useState<VisitView[]>([]);
  const [contracts, setContracts] = useState<ContractView[]>([]);
  const [reservations, setReservations] = useState<M2ReservationDto[]>([]);
  const [loading, setLoading] = useState<boolean>(isLive);
  const [loadErrors, setLoadErrors] = useState<string[]>([]);

  // Active modals
  const [detailOrder, setDetailOrder] = useState<VisitView | null>(null);
  const [detailRecord, setDetailRecord] = useState<RecordView | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);

  const [codeOrder, setCodeOrder] = useState<VisitView | null>(null);
  const [codePass, setCodePass] = useState<PassView | null>(null);
  const [codeLoading, setCodeLoading] = useState(false);
  const [codeError, setCodeError] = useState('');

  const [confirmOrder, setConfirmOrder] = useState<VisitView | null>(null);
  const [confirmRecord, setConfirmRecord] = useState<RecordView | null>(null);
  const [confirmBusy, setConfirmBusy] = useState(false);
  const [disputeOpen, setDisputeOpen] = useState(false);
  const [disputeReason, setDisputeReason] = useState('');

  // Quick 3-step booking modal (wired to real M2 preview + create in LIVE_API mode)
  const [bookingService, setBookingService] = useState<ServiceItem | null>(null);
  const [bookingStep, setBookingStep] = useState<1 | 2 | 3>(1);
  const [serviceDate, setServiceDate] = useState(todayIso);
  const [windowStart, setWindowStart] = useState('13:00');
  const [windowEnd, setWindowEnd] = useState('15:00');
  const [requiredMinutes, setRequiredMinutes] = useState(120);
  const [note, setNote] = useState('');
  const [liveQuote, setLiveQuote] = useState<M2QuoteDto | null>(null);
  const [quoteLoading, setQuoteLoading] = useState(false);
  const [quoteError, setQuoteError] = useState('');
  const [bookingRequestId, setBookingRequestId] = useState(() => newRequestId());
  const [bookingSubmitting, setBookingSubmitting] = useState(false);
  const [retryingId, setRetryingId] = useState<string | null>(null);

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

  const loadLiveHome = useCallback(async () => {
    if (!isLive) {
      setLoading(false);
      setLoadErrors([]);
      return;
    }
    const seq = ++reqSeqRef.current;
    const ownerUid = currentUser.userId;
    setLoading(true);
    const errors: string[] = [];

    const [ordersRes, contractsRes, reservationsRes] = await Promise.allSettled([
      m3Api.listOrders({ pageSize: 100 }),
      m4Api.listContracts({ pageSize: 50 }),
      m2Api.listReservations({ pageSize: 50 }),
    ]);

    if (reqSeqRef.current !== seq || uidRef.current !== ownerUid) return;

    if (ordersRes.status === 'fulfilled') {
      setOrders(ordersRes.value.data.items);
    } else {
      setOrders([]);
      errors.push(`上门安排加载失败：${describeErr(ordersRes.reason)}`);
    }

    if (contractsRes.status === 'fulfilled') {
      setContracts(contractsRes.value.data.items);
    } else {
      setContracts([]);
      errors.push(`固定服务约定加载失败：${describeErr(contractsRes.reason)}`);
    }

    if (reservationsRes.status === 'fulfilled') {
      setReservations(reservationsRes.value.data.items);
    } else {
      setReservations([]);
      errors.push(`预约记录加载失败：${describeErr(reservationsRes.reason)}`);
    }

    setLoadErrors(errors);
    setLoading(false);
  }, [currentUser.userId, isLive]);

  useEffect(() => {
    void loadLiveHome();
  }, [loadLiveHome]);

  // Effective data: LIVE_API uses only real HTTP responses; MOCK_FALLBACK adapts local store
  const effectiveOrders: VisitView[] = useMemo(() => {
    if (isLive) return orders;
    return db.workOrders
      .filter((w) => w.elderId === currentUser.userId)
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

  const effectivePendingContracts = useMemo(() => {
    if (isLive) {
      return contracts.filter((c) => c.status === 'PENDING_CONFIRM' || Boolean(c.pendingChangeId));
    }
    return db.serviceContracts
      .filter((c) => c.elderId === currentUser.userId && c.status === 'PENDING_CONFIRM')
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

  const noCandidateReservations = useMemo(() => {
    if (isLive) {
      return reservations.filter((r) => r.status === 'NO_CANDIDATE');
    }
    return db.reservations
      .filter((r) => r.elderId === currentUser.userId && r.status === 'NO_CANDIDATE')
      .map((r) => ({
        reservationId: r.reservationId,
        elderId: r.elderId,
        status: r.status,
        items: [{ serviceId: r.serviceId, minutes: r.requiredMinutes, hourlyRate: 0 }],
        workerId: null,
        orderId: null,
        note: r.note ?? null,
        serviceDate: r.serviceDate,
        startTime: r.windowStart,
        endTime: r.windowEnd,
      }));
  }, [currentUser.userId, db.reservations, isLive, reservations]);

  const primaryVisit = useMemo(
    () => pickPrimaryVisit(effectiveOrders, todayIso),
    [effectiveOrders, todayIso]
  );

  const nearPrimaryVisit = useMemo(
    () => (primaryVisit ? isNearVisitWindow(primaryVisit, Date.now()) : false),
    [primaryVisit]
  );

  const activeOrdersSorted = useMemo(
    () =>
      sortOrdersBySchedule(
        effectiveOrders.filter((o) => !['CANCELLED', 'TERMINATED'].includes(o.status))
      ),
    [effectiveOrders]
  );

  const weekDateSet = useMemo(() => new Set(weekDays.map((d) => d.isoDate)), [weekDays]);
  const datesWithVisits = useMemo(
    () => new Set(activeOrdersSorted.map((o) => o.serviceDate)),
    [activeOrdersSorted]
  );

  const agendaRows = useMemo(() => {
    const onSelectedDay = activeOrdersSorted.filter((o) => o.serviceDate === selectedDay);
    if (onSelectedDay.length > 0) return onSelectedDay.slice(0, 3);
    const inThisWeek = activeOrdersSorted.filter((o) => weekDateSet.has(o.serviceDate));
    if (inThisWeek.length > 0) return inThisWeek.slice(0, 3);
    // If current week has no visits, show nearest upcoming scheduled visits with explicit dates
    const upcoming = activeOrdersSorted.filter((o) => o.serviceDate >= todayIso);
    return upcoming.slice(0, 3);
  }, [activeOrdersSorted, selectedDay, todayIso, weekDateSet]);

  const topServices = useMemo(
    () => db.serviceItems.filter((s) => s.isActive).slice(0, 4),
    [db.serviceItems]
  );

  const pendingConfirmOrders = useMemo(
    () => effectiveOrders.filter((o) => o.status === 'PENDING_CONFIRM'),
    [effectiveOrders]
  );
  const exceptionOrders = useMemo(
    () => effectiveOrders.filter((o) => o.status === 'EXCEPTION'),
    [effectiveOrders]
  );

  // Open detail modal & fetch fulfillment record
  const openOrderDetail = async (order: VisitView) => {
    setDetailOrder(order);
    setDetailRecord(null);
    if (!isLive) return;
    setDetailLoading(true);
    try {
      const res = await m3Api.getRecord(order.orderId);
      setDetailRecord(res.data);
    } catch {
      setDetailRecord(null);
    } finally {
      setDetailLoading(false);
    }
  };

  // Issue 6-digit service code via real M3 API (never exposed on homepage)
  const openServiceCodeModal = async (order: VisitView) => {
    setCodeOrder(order);
    setCodePass(null);
    setCodeError('');
    if (!isLive) {
      const mockWo = db.workOrders.find((w) => w.orderId === order.orderId);
      setCodePass({
        code: mockWo?.checkinCode ?? '------',
        expiresAt: '离线演示模式（10 分钟有效）',
      });
      return;
    }
    setCodeLoading(true);
    try {
      const res = await m3Api.issueCode(order.orderId);
      setCodePass(res.data);
    } catch (err) {
      setCodeError(describeErr(err));
    } finally {
      setCodeLoading(false);
    }
  };

  // Open confirm / dispute modal
  const openConfirmModal = async (order: VisitView) => {
    setConfirmOrder(order);
    setConfirmRecord(null);
    setDisputeOpen(false);
    setDisputeReason('');
    if (!isLive) return;
    try {
      const res = await m3Api.getRecord(order.orderId);
      setConfirmRecord(res.data);
    } catch {
      setConfirmRecord(null);
    }
  };

  const handleConfirmDone = async () => {
    if (!confirmOrder) return;
    setConfirmBusy(true);
    try {
      if (isLive) {
        await m3Api.confirm(confirmOrder.orderId);
        notify(`已确认上门服务完成（工单 ${confirmOrder.orderId}）。您可在「我的日程」中评价本次服务。`, 'success');
        setConfirmOrder(null);
        await loadLiveHome();
      } else {
        const res = actions.elderConfirmCompletion(confirmOrder.orderId, 5, '已确认完成');
        notify(res.message, res.ok ? 'success' : 'error');
        if (res.ok) setConfirmOrder(null);
      }
    } catch (err) {
      notify(`确认失败：${describeErr(err)}`, 'error');
    } finally {
      setConfirmBusy(false);
    }
  };

  const handleRaiseDispute = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!confirmOrder || !disputeReason.trim()) return;
    setConfirmBusy(true);
    try {
      if (isLive) {
        await m3Api.reportException(confirmOrder.orderId, 'DISPUTE', disputeReason.trim());
        notify(`已提交异议说明（工单 ${confirmOrder.orderId}），平台将尽快核查裁决。`, 'success');
        setConfirmOrder(null);
        await loadLiveHome();
      } else {
        const res = actions.raiseException(confirmOrder.orderId, disputeReason.trim());
        notify(res.message, res.ok ? 'success' : 'error');
        if (res.ok) setConfirmOrder(null);
      }
    } catch (err) {
      notify(`提交异议失败：${describeErr(err)}`, 'error');
    } finally {
      setConfirmBusy(false);
    }
  };

  const handleRetryReservation = async (reservationId: string) => {
    if (!isLive) {
      notify('离线模式下请前往「找服务」调整时间窗口后重新预约。', 'info');
      return;
    }
    setRetryingId(reservationId);
    try {
      const res = await m2Api.retryReservation(reservationId);
      if (res.data.status === 'NO_CANDIDATE' || !res.data.workerId) {
        notify('重新匹配后当前时段仍暂无合适服务人员，建议前往「找服务」更换时间。', 'error');
      } else {
        notify(
          `匹配成功！已为您安排 ${resolveDisplayName(res.data.workerId, nameDirectory)}，生成工单 ${res.data.orderId ?? ''}。`,
          'success'
        );
      }
      await loadLiveHome();
    } catch (err) {
      notify(`重新匹配失败：${describeErr(err)}`, 'error');
    } finally {
      setRetryingId(null);
    }
  };

  // Booking wizard helpers
  const openBooking = (svc: ServiceItem) => {
    setBookingService(svc);
    setBookingStep(1);
    setRequiredMinutes(svc.defaultDurationMin);
    setServiceDate(todayIso);
    setWindowStart('13:00');
    setWindowEnd('15:00');
    setNote('');
    setLiveQuote(null);
    setQuoteError('');
    setBookingRequestId(newRequestId());
  };

  const runLiveQuotePreview = async () => {
    if (!bookingService) return;
    const windowMins = timeMinutes(windowEnd) - timeMinutes(windowStart);
    if (windowMins <= 0) {
      setQuoteError('结束时间必须晚于开始时间。');
      return;
    }
    if (requiredMinutes > windowMins) {
      setQuoteError(`所选服务需要 ${requiredMinutes} 分钟，当前窗口仅 ${windowMins} 分钟（差 ${requiredMinutes - windowMins} 分钟），请调整时长或时间段。`);
      return;
    }
    setQuoteError('');
    if (!isLive) {
      setBookingStep(3);
      return;
    }
    setQuoteLoading(true);
    try {
      const res = await m2Api.previewReservation({
        serviceDate,
        startTime: windowStart,
        endTime: windowEnd,
        items: [{ serviceId: bookingService.serviceId, minutes: requiredMinutes }],
        note: note.trim() || undefined,
      });
      setLiveQuote(res.data);
      setBookingStep(3);
    } catch (err) {
      setQuoteError(describeErr(err));
    } finally {
      setQuoteLoading(false);
    }
  };

  const submitBooking = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!bookingService) return;
    if (!isLive) {
      const res = actions.createReservation({
        serviceId: bookingService.serviceId,
        serviceDate,
        windowStart,
        windowEnd,
        requiredMinutes,
        note,
      });
      if (res.ok) setBookingService(null);
      notify(res.message, res.ok ? 'success' : 'error');
      return;
    }
    if (!liveQuote) {
      setQuoteError('请先核对报价与可匹配人数后再提交。');
      return;
    }
    setBookingSubmitting(true);
    try {
      const res = await m2Api.createReservation({
        serviceDate,
        startTime: windowStart,
        endTime: windowEnd,
        items: liveQuote.items,
        note: note.trim() || undefined,
        requestId: bookingRequestId,
      });
      setBookingService(null);
      if (res.data.status === 'NO_CANDIDATE' || !res.data.workerId) {
        notify(
          `预约单 ${res.data.reservationId} 已保留，但当前时段暂时没有合适的服务人员（未指派），您可在首页点击「重新匹配」或调整时间。`,
          'error'
        );
      } else {
        notify(
          `预约成功！已指派 ${resolveDisplayName(res.data.workerId, nameDirectory)}，生成工单 ${res.data.orderId ?? ''}。`,
          'success'
        );
      }
      await loadLiveHome();
    } catch (err) {
      notify(`提交预约失败：${describeErr(err)}`, 'error');
    } finally {
      setBookingSubmitting(false);
    }
  };

  const mockPreview = useMemo(() => {
    if (isLive || !bookingService) return null;
    return actions.previewMatch(
      bookingService.serviceId,
      serviceDate,
      windowStart,
      windowEnd,
      currentUser.userId
    );
  }, [actions, bookingService, currentUser.userId, isLive, serviceDate, windowEnd, windowStart]);

  const primaryWorkerName = primaryVisit
    ? resolveDisplayName(primaryVisit.workerId, nameDirectory, db.users)
    : '';
  const primaryServiceText = primaryVisit ? summarizeOrderServices(primaryVisit, serviceMap) : '';

  return (
    <div className="elder-home">
      {/* Greeting Bar */}
      <div className="elder-greeting-bar">
        <SunriseGreetingIcon size={38} />
        <h1 className="elder-greeting-title">
          {timeGreeting(nowParts.hour)}，{currentUser.name}
        </h1>
        <span className="elder-greeting-sep" aria-hidden="true" />
        <span className="elder-greeting-date">{nowParts.shortDateLabel}</span>
      </div>

      {/* Honest API Error Notice (Never hidden or replaced with mock data) */}
      {loadErrors.length > 0 && (
        <div className="callout danger" role="alert" style={{ marginBottom: 0 }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '0.75rem', flexWrap: 'wrap' }}>
            <div>
              <strong>部分实时数据未能加载：</strong>
              {loadErrors.join('；')}
            </div>
            <button type="button" className="btn btn-sm" onClick={() => void loadLiveHome()}>
              <RefreshCw size={15} aria-hidden="true" />
              重试加载
            </button>
          </div>
        </div>
      )}

      {/* Top Bento Row: Next Visit Hero + This Week Schedule */}
      <section className="elder-bento-top" aria-label="下一次上门与本周日程">
        {/* Top-Left Hero Card */}
        <article className="elder-hero-card">
          <div className="elder-hero-art-wrap" aria-hidden="true">
            <img src={elderHeroLiving} alt="" className="elder-hero-art" />
          </div>
          <div className="elder-hero-scrim" aria-hidden="true" />

          <div className="elder-hero-body">
            <div>
              <div className="elder-hero-eyebrow">下一次上门</div>

              {loading ? (
                <p className="elder-hero-service" style={{ marginTop: '0.8rem' }}>
                  正在核对您的上门安排...
                </p>
              ) : primaryVisit ? (
                <>
                  <h2 className="elder-hero-time">
                    {relativeVisitDateLabel(primaryVisit.serviceDate, todayIso)}{' '}
                    {primaryVisit.startTime}-{primaryVisit.endTime}
                  </h2>
                  <p className="elder-hero-service">
                    {primaryServiceText} · {primaryWorkerName}
                  </p>
                  <div className="elder-hero-status">
                    {primaryVisit.status === 'EXCEPTION' ? (
                      <AlertTriangle size={19} color="#B74336" aria-hidden="true" />
                    ) : primaryVisit.status === 'PENDING_CONFIRM' ? (
                      <CheckCircle2 size={19} color="#185E99" aria-hidden="true" />
                    ) : primaryVisit.status === 'IN_SERVICE' ? (
                      <Sparkles size={19} color="#137A5D" aria-hidden="true" />
                    ) : nearPrimaryVisit ? (
                      <Clock size={19} color="#2F5472" aria-hidden="true" />
                    ) : (
                      <CalendarCheck2 size={19} color="#185E99" aria-hidden="true" />
                    )}
                    <span>{elderStatusLabel(primaryVisit.status, nearPrimaryVisit)}</span>
                  </div>
                </>
              ) : noCandidateReservations.length > 0 ? (
                <>
                  <h2 className="elder-hero-time">暂时没有合适的人</h2>
                  <p className="elder-hero-service">
                    {noCandidateReservations[0].serviceDate}{' '}
                    {noCandidateReservations[0].startTime}-{noCandidateReservations[0].endTime} 预约待匹配
                  </p>
                  <div className="elder-hero-status">
                    <ShieldAlert size={19} color="#B26510" aria-hidden="true" />
                    <span>已保留您的原需求，可重试匹配或更换时段</span>
                  </div>
                </>
              ) : (
                <>
                  <h2 className="elder-hero-time">近期暂无上门安排</h2>
                  <p className="elder-hero-service">
                    其余时间均归您自主安排，需要时随时预约
                  </p>
                  <div className="elder-hero-status">
                    <CheckCircle2 size={19} color="#137A5D" aria-hidden="true" />
                    <span>自主居家状态</span>
                  </div>
                </>
              )}
            </div>

            <div className="elder-hero-actions">
              {primaryVisit ? (
                primaryVisit.status === 'PENDING_VISIT' && nearPrimaryVisit ? (
                  <>
                    <button
                      type="button"
                      className="elder-primary-btn"
                      onClick={() => void openServiceCodeModal(primaryVisit)}
                    >
                      <QrCode size={22} aria-hidden="true" />
                      出示服务码
                    </button>
                    <button
                      type="button"
                      className="elder-link-btn"
                      onClick={() => void openOrderDetail(primaryVisit)}
                    >
                      查看安排
                      <ChevronRight size={19} aria-hidden="true" />
                    </button>
                  </>
                ) : primaryVisit.status === 'PENDING_VISIT' ? (
                  <>
                    <button
                      type="button"
                      className="elder-primary-btn"
                      onClick={() => void openOrderDetail(primaryVisit)}
                    >
                      查看安排
                    </button>
                    <button
                      type="button"
                      className="elder-link-btn"
                      onClick={() => navigate('m3-fulfillment-view')}
                    >
                      全部日程
                      <ChevronRight size={19} aria-hidden="true" />
                    </button>
                  </>
                ) : primaryVisit.status === 'IN_SERVICE' ? (
                  <>
                    <button
                      type="button"
                      className="elder-primary-btn"
                      onClick={() => void openOrderDetail(primaryVisit)}
                    >
                      查看进度
                    </button>
                    <button
                      type="button"
                      className="elder-link-btn"
                      onClick={() => navigate('m3-fulfillment-view')}
                    >
                      工单详情
                      <ChevronRight size={19} aria-hidden="true" />
                    </button>
                  </>
                ) : primaryVisit.status === 'PENDING_CONFIRM' ? (
                  <>
                    <button
                      type="button"
                      className="elder-primary-btn"
                      onClick={() => void openConfirmModal(primaryVisit)}
                    >
                      核对结果
                    </button>
                    <button
                      type="button"
                      className="elder-link-btn"
                      onClick={() => void openOrderDetail(primaryVisit)}
                    >
                      查看详情
                      <ChevronRight size={19} aria-hidden="true" />
                    </button>
                  </>
                ) : (
                  <>
                    <button
                      type="button"
                      className="elder-primary-btn"
                      onClick={() => navigate('m3-fulfillment-view')}
                    >
                      查看进度
                    </button>
                  </>
                )
              ) : noCandidateReservations.length > 0 ? (
                <>
                  <button
                    type="button"
                    className="elder-primary-btn"
                    disabled={retryingId === noCandidateReservations[0].reservationId}
                    onClick={() => void handleRetryReservation(noCandidateReservations[0].reservationId)}
                  >
                    {retryingId === noCandidateReservations[0].reservationId ? '匹配中...' : '重新匹配'}
                  </button>
                  <button
                    type="button"
                    className="elder-link-btn"
                    onClick={() => navigate('m1-elder-services')}
                  >
                    改选其他服务
                    <ChevronRight size={19} aria-hidden="true" />
                  </button>
                </>
              ) : (
                <button
                  type="button"
                  className="elder-primary-btn"
                  onClick={() => navigate('m1-elder-services')}
                >
                  去找服务
                </button>
              )}
            </div>
          </div>
        </article>

        {/* Top-Right Card: This Week Schedule */}
        <section className="elder-surface" aria-label="本周日程">
          <div className="elder-surface-head">
            <h2>本周日程</h2>
            <button
              type="button"
              className="elder-link-btn"
              style={{ minBlockSize: 36, fontSize: '0.96rem' }}
              onClick={() => navigate('m3-fulfillment-view')}
            >
              查看全部
              <ChevronRight size={18} aria-hidden="true" />
            </button>
          </div>

          <div className="elder-week-strip" role="group" aria-label="本周日期切换">
            {weekDays.map((day) => {
              const hasVisit = datesWithVisits.has(day.isoDate);
              const isSelected = selectedDay === day.isoDate;
              return (
                <button
                  key={day.isoDate}
                  type="button"
                  className="elder-day-btn"
                  aria-pressed={isSelected}
                  aria-label={`${day.isoDate} 周${day.weekdayShort}${hasVisit ? '，有上门安排' : ''}`}
                  onClick={() => setSelectedDay(day.isoDate)}
                >
                  <span className="elder-day-wd">{day.weekdayShort}</span>
                  <span className="elder-day-pill">
                    <span>{day.dayNum}</span>
                    {hasVisit ? (
                      <span className="elder-day-dot" aria-hidden="true" />
                    ) : (
                      <span className="elder-day-dot-spacer" aria-hidden="true" />
                    )}
                  </span>
                </button>
              );
            })}
          </div>

          <div className="elder-agenda-list">
            {agendaRows.length > 0 ? (
              agendaRows.map((order) => (
                <button
                  key={order.orderId}
                  type="button"
                  className="elder-agenda-row"
                  onClick={() => void openOrderDetail(order)}
                >
                  <span className="elder-agenda-left">
                    <span className="elder-agenda-time">
                      {relativeVisitDateLabel(order.serviceDate, todayIso)} {order.startTime}
                    </span>
                    <span className="elder-agenda-divider" aria-hidden="true" />
                    <span className="elder-agenda-title">
                      {summarizeOrderServices(order, serviceMap)}
                    </span>
                  </span>
                  <ChevronRight size={18} color="#7A95AD" aria-hidden="true" />
                </button>
              ))
            ) : (
              <p className="field-hint" style={{ margin: '1rem 0', textAlign: 'center' }}>
                本周暂无上门安排，您的时间完全自由。
              </p>
            )}
          </div>
        </section>
      </section>

      {/* Bottom Bento Row: Common Services + Pending Confirmations */}
      <section className="elder-bento-bottom" aria-label="常用服务与待确认事项">
        {/* Bottom-Left: Common Services */}
        <section className="elder-surface">
          <div className="elder-surface-head">
            <h2>常用服务</h2>
            <button
              type="button"
              className="elder-link-btn"
              style={{ minBlockSize: 36, fontSize: '0.96rem' }}
              onClick={() => navigate('m1-elder-services')}
            >
              更多服务
              <ChevronRight size={18} aria-hidden="true" />
            </button>
          </div>

          {topServices.length > 0 ? (
            <div className="elder-services-grid">
              {topServices.map((svc) => (
                <button
                  key={svc.serviceId}
                  type="button"
                  className="elder-svc-tile"
                  onClick={() => openBooking(svc)}
                >
                  <ServiceArtIcon category={svc.category} name={svc.name} />
                  <span className="elder-svc-name">{svc.name}</span>
                </button>
              ))}
            </div>
          ) : (
            <p className="field-hint" style={{ margin: '0.75rem 0' }}>
              暂无上架服务项目，请点击「更多服务」刷新查看。
            </p>
          )}
        </section>

        {/* Bottom-Right: Pending Confirmations */}
        <section className="elder-surface">
          <div className="elder-surface-head">
            <h2>待确认事项</h2>
          </div>

          <div className="elder-pending-list">
            {pendingConfirmOrders.slice(0, 2).map((order) => (
              <div key={order.orderId} className="elder-pending-row">
                <div className="elder-pending-left">
                  <PendingDocIcon />
                  <div>
                    <div className="elder-pending-title">服务结果待核对</div>
                    <div className="elder-pending-sub">
                      {summarizeOrderServices(order, serviceMap)} · {order.serviceDate}
                    </div>
                  </div>
                </div>
                <button
                  type="button"
                  className="elder-outline-btn"
                  onClick={() => void openConfirmModal(order)}
                >
                  核对结果
                </button>
              </div>
            ))}

            {effectivePendingContracts.slice(0, 2).map((c) => {
              const svcLabel = c.terms.items
                .map((it) => serviceMap.get(it.serviceId)?.name ?? it.serviceId)
                .join('、');
              return (
                <div key={c.contractId} className="elder-pending-row">
                  <div className="elder-pending-left">
                    <PendingDocIcon />
                    <div>
                      <div className="elder-pending-title">固定服务约定</div>
                      <div className="elder-pending-sub">
                        {svcLabel} · {frequencySummary(c.terms)}
                      </div>
                    </div>
                  </div>
                  <button
                    type="button"
                    className="elder-outline-btn"
                    onClick={() => navigate('m4-contract-view')}
                  >
                    核对约定
                  </button>
                </div>
              );
            })}

            {noCandidateReservations.slice(0, 1).map((r) => (
              <div key={r.reservationId} className="elder-pending-row">
                <div className="elder-pending-left">
                  <PendingDocIcon />
                  <div>
                    <div className="elder-pending-title">暂时没有合适的人</div>
                    <div className="elder-pending-sub">
                      {r.serviceDate} {r.startTime}-{r.endTime}
                    </div>
                  </div>
                </div>
                <button
                  type="button"
                  className="elder-outline-btn"
                  disabled={retryingId === r.reservationId}
                  onClick={() => void handleRetryReservation(r.reservationId)}
                >
                  {retryingId === r.reservationId ? '匹配中...' : '重新匹配'}
                </button>
              </div>
            ))}

            {exceptionOrders.slice(0, 1).map((order) => (
              <div key={order.orderId} className="elder-pending-row">
                <div className="elder-pending-left">
                  <PendingDocIcon />
                  <div>
                    <div className="elder-pending-title">服务问题处理中</div>
                    <div className="elder-pending-sub">
                      {summarizeOrderServices(order, serviceMap)} · {order.serviceDate}
                    </div>
                  </div>
                </div>
                <button
                  type="button"
                  className="elder-outline-btn"
                  onClick={() => navigate('m3-fulfillment-view')}
                >
                  查看进度
                </button>
              </div>
            ))}

            {pendingConfirmOrders.length === 0 &&
              effectivePendingContracts.length === 0 &&
              noCandidateReservations.length === 0 &&
              exceptionOrders.length === 0 && (
                <div className="elder-pending-row">
                  <div className="elder-pending-left">
                    <PendingDocIcon />
                    <div>
                      <div className="elder-pending-title">暂无待确认事项</div>
                      <div className="elder-pending-sub">
                        固定合同与服务确认会第一时间出现在这里
                      </div>
                    </div>
                  </div>
                  <button
                    type="button"
                    className="elder-outline-btn"
                    onClick={() => navigate('m4-contract-view')}
                  >
                    固定服务
                  </button>
                </div>
              )}
          </div>
        </section>
      </section>

      {/* Modal 1: Issue Service Code (Plaintext code ONLY inside explicit modal) */}
      <ModalDialog
        open={Boolean(codeOrder)}
        title="出示六位上门服务码"
        onClose={() => {
          setCodeOrder(null);
          setCodePass(null);
          setCodeError('');
        }}
      >
        {codeOrder && (
          <div className="form-grid">
            <div className="callout" style={{ marginBottom: 0 }}>
              <div>
                <strong>约定人员：</strong>
                {resolveDisplayName(codeOrder.workerId, nameDirectory, db.users)}
              </div>
              <div>
                <strong>服务项目：</strong>
                {summarizeOrderServices(codeOrder, serviceMap)}
              </div>
              <div>
                <strong>上门时间：</strong>
                {codeOrder.serviceDate} {codeOrder.startTime}–{codeOrder.endTime}
              </div>
            </div>

            {codeLoading ? (
              <p style={{ textAlign: 'center', fontWeight: 700 }}>正在签发一次性服务码...</p>
            ) : codeError ? (
              <div className="callout danger" role="alert" style={{ marginBottom: 0 }}>
                <strong>暂无法签发服务码：</strong>
                {codeError}
                <div className="field-hint" style={{ marginTop: 6, color: 'inherit' }}>
                  提示：服务码仅可在约定上门前 15 分钟至服务结束前签发。如现场遇到无法核码情况，请联系服务人员通过异常登记走人工核实，切勿跳过核码。
                </div>
              </div>
            ) : codePass ? (
              <div style={{ display: 'flex', flexDirection: 'column', gap: '0.75rem', alignItems: 'center' }}>
                <div className="service-code-digits" aria-label={`六位服务码 ${codePass.code}`}>
                  {codePass.code}
                </div>
                <div className="field-hint">
                  有效期至：{formatTime(codePass.expiresAt)} · 请仅当面告知本人约定人员
                </div>
                <button
                  type="button"
                  className="btn btn-sm"
                  onClick={() => void openServiceCodeModal(codeOrder)}
                >
                  <RefreshCw size={15} aria-hidden="true" />
                  刷新服务码
                </button>
              </div>
            ) : null}

            <div className="field-hint" style={{ display: 'flex', alignItems: 'flex-start', gap: 6 }}>
              <HelpCircle size={16} style={{ flexShrink: 0, marginTop: 3 }} aria-hidden="true" />
              <span>如果服务人员到场后无法使用服务码，请让对方点击「无法核码？」登记异常由平台人工核实。</span>
            </div>
          </div>
        )}
      </ModalDialog>

      {/* Modal 2: Visit Detail Modal */}
      <ModalDialog
        open={Boolean(detailOrder)}
        title="本次上门安排详情"
        onClose={() => setDetailOrder(null)}
      >
        {detailOrder && (
          <div className="form-grid">
            <div className="callout" style={{ marginBottom: 0 }}>
              <div>
                <strong>上门时间：</strong>
                {detailOrder.serviceDate} {detailOrder.startTime}–{detailOrder.endTime}
              </div>
              <div>
                <strong>服务人员：</strong>
                {resolveDisplayName(detailOrder.workerId, nameDirectory, db.users)}
              </div>
              <div>
                <strong>服务来源：</strong>
                {SOURCE_LABELS[detailOrder.sourceType]}
              </div>
              <div>
                <strong>当前状态：</strong>
                {elderStatusLabel(detailOrder.status, isNearVisitWindow(detailOrder))}
              </div>
            </div>

            <div>
              <strong>约定服务项目（计划约定，不代替完成证明）：</strong>
              <ul style={{ margin: '0.4rem 0 0', paddingLeft: '1.25rem' }}>
                {detailOrder.items.map((it) => (
                  <li key={it.serviceId}>
                    {it.serviceName}（约 {it.minutes} 分钟）
                  </li>
                ))}
              </ul>
            </div>

            {detailLoading ? (
              <p className="field-hint">正在读取履约记录...</p>
            ) : detailRecord && (detailRecord.checkinAt || detailRecord.checkoutAt) ? (
              <div className="card" style={{ marginBottom: 0 }}>
                <div><strong>实际签到：</strong>{formatTime(detailRecord.checkinAt)}</div>
                <div><strong>实际签退：</strong>{formatTime(detailRecord.checkoutAt)}</div>
                {detailRecord.actualMinutes !== undefined && (
                  <div><strong>实际时长：</strong>{detailRecord.actualMinutes} 分钟</div>
                )}
                {detailRecord.summary && (
                  <div><strong>劳务说明：</strong>{detailRecord.summary}</div>
                )}
              </div>
            ) : null}

            <div style={{ display: 'flex', flexWrap: 'wrap', gap: '0.6rem' }}>
              {detailOrder.status === 'PENDING_VISIT' && (
                <button
                  type="button"
                  className="btn btn-primary"
                  onClick={() => {
                    const target = detailOrder;
                    setDetailOrder(null);
                    void openServiceCodeModal(target);
                  }}
                >
                  <QrCode size={17} aria-hidden="true" />
                  获取服务码
                </button>
              )}
              {detailOrder.status === 'PENDING_CONFIRM' && (
                <button
                  type="button"
                  className="btn btn-primary"
                  onClick={() => {
                    const target = detailOrder;
                    setDetailOrder(null);
                    void openConfirmModal(target);
                  }}
                >
                  核对并确认结果
                </button>
              )}
              <button
                type="button"
                className="btn"
                onClick={() => {
                  setDetailOrder(null);
                  navigate('m3-fulfillment-view');
                }}
              >
                前往我的日程管理
              </button>
            </div>
          </div>
        )}
      </ModalDialog>

      {/* Modal 3: Elder Confirm / Dispute Service Result */}
      <ModalDialog
        open={Boolean(confirmOrder)}
        title="核对服务结果"
        onClose={() => setConfirmOrder(null)}
      >
        {confirmOrder && (
          <div className="form-grid">
            <div className="callout" style={{ marginBottom: 0 }}>
              <div>
                <strong>计划窗口：</strong>
                {confirmOrder.serviceDate} {confirmOrder.startTime}–{confirmOrder.endTime}
              </div>
              <div>
                <strong>约定项目：</strong>
                {summarizeOrderServices(confirmOrder, serviceMap)}
              </div>
              <div>
                <strong>服务人员：</strong>
                {resolveDisplayName(confirmOrder.workerId, nameDirectory, db.users)}
              </div>
            </div>

            <div className="card" style={{ marginBottom: 0 }}>
              <div style={{ fontWeight: 700, marginBottom: '0.4rem' }}>本次实际履约凭证</div>
              <div>实际签到：{formatTime(confirmRecord?.checkinAt)}</div>
              <div>实际签退：{formatTime(confirmRecord?.checkoutAt)}</div>
              <div>
                实际时长：
                {confirmRecord?.actualMinutes !== undefined
                  ? `${confirmRecord.actualMinutes} 分钟`
                  : '待核实（缺少完整签退凭证时不按计划时长补填）'}
              </div>
              <div>劳务服务说明：{confirmRecord?.summary || '未填写'}</div>
            </div>

            {!disputeOpen ? (
              <div style={{ display: 'flex', flexWrap: 'wrap', gap: '0.75rem' }}>
                <button
                  type="button"
                  className="btn btn-primary"
                  style={{ flex: 1 }}
                  disabled={confirmBusy}
                  onClick={() => void handleConfirmDone()}
                >
                  {confirmBusy ? '提交中...' : '服务已完成'}
                </button>
                <button
                  type="button"
                  className="btn btn-danger"
                  style={{ flex: 1 }}
                  disabled={confirmBusy}
                  onClick={() => setDisputeOpen(true)}
                >
                  有问题需要说明
                </button>
              </div>
            ) : (
              <form className="form-grid" onSubmit={(e) => void handleRaiseDispute(e)}>
                <div className="field">
                  <label htmlFor="elder-dispute-reason">请说明遇到的问题</label>
                  <textarea
                    id="elder-dispute-reason"
                    rows={3}
                    required
                    placeholder="例如：约定衣物未清洗完成、服务时长不足等"
                    value={disputeReason}
                    onChange={(e) => setDisputeReason(e.target.value)}
                  />
                </div>
                <div style={{ display: 'flex', gap: '0.6rem' }}>
                  <button
                    type="button"
                    className="btn"
                    onClick={() => setDisputeOpen(false)}
                  >
                    返回
                  </button>
                  <button
                    type="submit"
                    className="btn btn-danger"
                    style={{ flex: 1 }}
                    disabled={confirmBusy}
                  >
                    {confirmBusy ? '提交中...' : '提交问题由平台核查'}
                  </button>
                </div>
              </form>
            )}
          </div>
        )}
      </ModalDialog>

      {/* Modal 4: 3-Step Real M2 Reservation Modal */}
      <ModalDialog
        open={Boolean(bookingService)}
        title={bookingService ? `预约服务：${bookingService.name}` : '预约服务'}
        onClose={() => setBookingService(null)}
      >
        {bookingService && (
          <form className="form-grid" onSubmit={(e) => void submitBooking(e)}>
            <ol className="stepper" aria-label="预约步骤进度">
              <li className={`stepper-item ${bookingStep === 1 ? 'active' : 'done'}`}>① 选项目与时长</li>
              <li className={`stepper-item ${bookingStep === 2 ? 'active' : bookingStep > 2 ? 'done' : ''}`}>
                ② 选上门时间
              </li>
              <li className={`stepper-item ${bookingStep === 3 ? 'active' : ''}`}>③ 核对并提交</li>
            </ol>

            {bookingStep === 1 && (
              <>
                <div className="callout" style={{ marginBottom: 0 }}>
                  <div style={{ fontWeight: 800 }}>
                    {bookingService.name}（¥{bookingService.hourlyRate} / 小时）
                  </div>
                  <div>{bookingService.description}</div>
                </div>
                <div className="field">
                  <label htmlFor="book-mins">所需服务时长（分钟）</label>
                  <input
                    id="book-mins"
                    type="number"
                    min={30}
                    max={240}
                    step={30}
                    required
                    value={requiredMinutes}
                    onChange={(e) => setRequiredMinutes(Number(e.target.value))}
                  />
                </div>
                <div className="field">
                  <label htmlFor="book-note">特别说明（选填）</label>
                  <textarea
                    id="book-note"
                    rows={2}
                    placeholder="例如：少油少盐、不需要整理书房"
                    value={note}
                    onChange={(e) => setNote(e.target.value)}
                  />
                </div>
                <button
                  type="button"
                  className="btn btn-primary btn-full"
                  onClick={() => setBookingStep(2)}
                >
                  下一步：选择上门时间
                </button>
              </>
            )}

            {bookingStep === 2 && (
              <>
                <div className="field">
                  <label htmlFor="book-date">上门日期</label>
                  <input
                    id="book-date"
                    type="date"
                    required
                    value={serviceDate}
                    onChange={(e) => setServiceDate(e.target.value)}
                  />
                </div>
                <div className="form-row-2">
                  <div className="field">
                    <label htmlFor="book-start">开始时间</label>
                    <input
                      id="book-start"
                      type="time"
                      required
                      value={windowStart}
                      onChange={(e) => setWindowStart(e.target.value)}
                    />
                  </div>
                  <div className="field">
                    <label htmlFor="book-end">结束时间</label>
                    <input
                      id="book-end"
                      type="time"
                      required
                      value={windowEnd}
                      onChange={(e) => setWindowEnd(e.target.value)}
                    />
                  </div>
                </div>
                {quoteError && (
                  <div className="callout danger" role="alert" style={{ marginBottom: 0 }}>
                    {quoteError}
                  </div>
                )}
                <div style={{ display: 'flex', gap: '0.6rem' }}>
                  <button type="button" className="btn" style={{ flex: 1 }} onClick={() => setBookingStep(1)}>
                    上一步
                  </button>
                  <button
                    type="button"
                    className="btn btn-primary"
                    style={{ flex: 2 }}
                    disabled={quoteLoading}
                    onClick={() => void runLiveQuotePreview()}
                  >
                    {quoteLoading ? '正在核对费用与人选...' : '下一步：核对费用与匹配'}
                  </button>
                </div>
              </>
            )}

            {bookingStep === 3 && (
              <>
                <div className="callout" style={{ marginBottom: 0 }}>
                  <div><strong>服务项目：</strong>{bookingService.name}（{requiredMinutes} 分钟）</div>
                  <div><strong>约定窗口：</strong>{serviceDate} {windowStart}–{windowEnd}</div>
                  {isLive && liveQuote && (
                    <>
                      <div><strong>预计费用：</strong>{formatCurrency(liveQuote.amount)}</div>
                      <div>
                        <strong>当前可匹配人数：</strong>
                        {liveQuote.eligibleCount > 0
                          ? `${liveQuote.eligibleCount} 位符合条件的服务人员`
                          : '当前时段暂时没有符合条件的服务人员（提交后将保留为待匹配状态）'}
                      </div>
                    </>
                  )}
                  {!isLive && mockPreview?.elderConflict && (
                    <div style={{ color: 'var(--status-danger)', fontWeight: 700 }}>
                      冲突提示：{mockPreview.elderConflict}
                    </div>
                  )}
                </div>
                <div style={{ display: 'flex', gap: '0.6rem' }}>
                  <button type="button" className="btn" style={{ flex: 1 }} onClick={() => setBookingStep(2)}>
                    修改时间
                  </button>
                  <button
                    type="submit"
                    className="btn btn-primary"
                    style={{ flex: 2 }}
                    disabled={bookingSubmitting}
                  >
                    {bookingSubmitting ? '正在提交预约...' : '确认提交预约'}
                  </button>
                </div>
              </>
            )}
          </form>
        )}
      </ModalDialog>
    </div>
  );
}
