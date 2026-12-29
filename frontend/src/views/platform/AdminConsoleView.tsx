import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  Calendar,
  ChevronLeft,
  ChevronRight,
  ClipboardList,
  FileSearch,
  Home,
  RefreshCw,
  Scale,
} from 'lucide-react';
import { ApiClientError } from '@/api/client';
import { m2Api, type M2ReservationDto, type M2SettlementDto } from '@/api/m2Api';
import {
  formatCompactClock,
  resolveDisplayName,
  shanghaiNowParts,
  summarizeOrderServices,
} from '@/components/portalHelpers';
import type { ServiceItem, ShellRuntimeContext } from '@/types/domain';
import { m4Api, type PayrollView } from '@/views/agreement/m4Api';
import {
  CASE_KIND_LABELS,
  m3Api,
  type CaseView,
  type VisitView,
} from '@/views/fulfillment/m3Api';

interface PendingMatterRow {
  id: string;
  kind: 'DISPUTE' | 'DISPATCH' | 'REVIEW';
  typeLabel: string;
  target: string;
  timeLabel: string;
  sortKey: string;
  actionLabel: string;
  targetRoute: string;
}

interface ActivityEvent {
  id: string;
  timeLabel: string;
  sortKey: string;
  text: string;
}

function describeErr(err: unknown): string {
  if (err instanceof ApiClientError) {
    return `${err.message}（错误码 ${err.code}${err.traceId ? ` · ${err.traceId}` : ''}）`;
  }
  if (err instanceof Error) return err.message;
  return '请求失败';
}

const PAGE_SIZE = 6;

export function AdminConsoleView({ ctx }: { ctx: ShellRuntimeContext }) {
  const { db, currentUser, backend, navigate } = ctx;
  const isLive = backend.mode === 'LIVE_API';
  const todayIso = shanghaiNowParts().isoDate;

  const [orders, setOrders] = useState<VisitView[]>([]);
  const [exceptions, setExceptions] = useState<CaseView[]>([]);
  const [reservations, setReservations] = useState<M2ReservationDto[]>([]);
  const [m2PendingBills, setM2PendingBills] = useState<M2SettlementDto[]>([]);
  const [m4Payrolls, setM4Payrolls] = useState<PayrollView[]>([]);
  const [loading, setLoading] = useState(isLive);
  const [loadErrors, setLoadErrors] = useState<string[]>([]);

  // Consistent filter state shared by KPI cards, pending table, donut chart & legend
  const [dateFilter, setDateFilter] = useState<string>('ALL');
  const [sourceFilter, setSourceFilter] = useState<'ALL' | 'RESERVATION' | 'CONTRACT'>('ALL');
  const [page, setPage] = useState<number>(1);
  const initializedDateRef = useRef(false);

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

  const loadLiveOverview = useCallback(async () => {
    if (!isLive) {
      setLoading(false);
      setLoadErrors([]);
      return;
    }
    const seq = ++reqSeqRef.current;
    const ownerUid = currentUser.userId;
    setLoading(true);
    const errors: string[] = [];

    const [ordersRes, excRes, resvRes, m2SettleRes, m4SettleRes] = await Promise.allSettled([
      m3Api.listOrders({ pageSize: 100 }),
      m3Api.listExceptions({ pageSize: 100 }),
      m2Api.listReservations({ pageSize: 100 }),
      m2Api.listPendingSettlements({ pageSize: 100 }),
      m4Api.listSettlements({ pageSize: 100 }),
    ]);

    if (reqSeqRef.current !== seq || uidRef.current !== ownerUid) return;

    if (ordersRes.status === 'fulfilled') {
      const items = ordersRes.value.data.items;
      setOrders(items);
      if (!initializedDateRef.current) {
        initializedDateRef.current = true;
        if (items.some((o) => o.serviceDate === todayIso)) {
          setDateFilter(todayIso);
        }
      }
    } else {
      setOrders([]);
      errors.push(`工单数据加载失败：${describeErr(ordersRes.reason)}`);
    }

    if (excRes.status === 'fulfilled') {
      setExceptions(excRes.value.data.items);
    } else {
      setExceptions([]);
      errors.push(`异常案件加载失败：${describeErr(excRes.reason)}`);
    }

    if (resvRes.status === 'fulfilled') {
      setReservations(resvRes.value.data.items);
    } else {
      setReservations([]);
      errors.push(`预约调度数据加载失败：${describeErr(resvRes.reason)}`);
    }

    if (m2SettleRes.status === 'fulfilled') {
      setM2PendingBills(m2SettleRes.value.data.items);
    } else {
      setM2PendingBills([]);
      errors.push(`按次待核账单加载失败：${describeErr(m2SettleRes.reason)}`);
    }

    if (m4SettleRes.status === 'fulfilled') {
      setM4Payrolls(m4SettleRes.value.data.items);
    } else {
      setM4Payrolls([]);
      errors.push(`合同月薪账单加载失败：${describeErr(m4SettleRes.reason)}`);
    }

    setLoadErrors(errors);
    setLoading(false);
  }, [currentUser.userId, isLive, todayIso]);

  useEffect(() => {
    void loadLiveOverview();
  }, [loadLiveOverview]);

  // Effective collections
  const effectiveOrders: VisitView[] = useMemo(() => {
    if (isLive) return orders;
    return db.workOrders.map((w) => ({
      orderId: w.orderId,
      sourceType: w.sourceType,
      sourceId: w.sourceId,
      visitId: w.idempotencyKey,
      status: w.status,
      items: w.serviceIds.map((id) => ({
        serviceId: id,
        minutes: 60,
        serviceName: serviceMap.get(id)?.name ?? id,
      })),
      elderId: w.elderId,
      workerId: w.workerId,
      serviceDate: w.serviceDate,
      startTime: w.windowStart,
      endTime: w.windowEnd,
    }));
  }, [db.workOrders, isLive, orders, serviceMap]);

  const effectiveReservations: M2ReservationDto[] = useMemo(() => {
    if (isLive) return reservations;
    return db.reservations.map((r) => ({
      reservationId: r.reservationId,
      elderId: r.elderId,
      status: r.status,
      items: [{ serviceId: r.serviceId, minutes: r.requiredMinutes, hourlyRate: 45 }],
      workerId: r.assignedWorkerId ?? null,
      orderId: null,
      note: r.note ?? null,
      serviceDate: r.serviceDate,
      startTime: r.windowStart,
      endTime: r.windowEnd,
    }));
  }, [db.reservations, isLive, reservations]);

  const effectiveExceptions: CaseView[] = useMemo(() => {
    if (isLive) return exceptions;
    return db.workOrders
      .filter((w) => w.status === 'EXCEPTION')
      .map((w) => ({
        caseId: `CASE-${w.orderId}`,
        orderId: w.orderId,
        kind: 'DISPUTE' as const,
        reason: db.fulfillmentRecords.find((r) => r.orderId === w.orderId)?.exceptionReason ?? '服务异议',
        reportedBy: w.elderId,
        createdAt: w.createdAt,
      }));
  }, [db.fulfillmentRecords, db.workOrders, exceptions, isLive]);

  const availableDates = useMemo(() => {
    const set = new Set<string>();
    set.add(todayIso);
    for (const o of effectiveOrders) set.add(o.serviceDate);
    for (const r of effectiveReservations) set.add(r.serviceDate);
    return Array.from(set).sort().reverse();
  }, [effectiveOrders, effectiveReservations, todayIso]);

  const orderById = useMemo(
    () => new Map(effectiveOrders.map((o) => [o.orderId, o])),
    [effectiveOrders]
  );

  // Filtered datasets sharing EXACT same date & source scope
  const filteredOrders = useMemo(() => {
    return effectiveOrders.filter((o) => {
      if (dateFilter !== 'ALL' && o.serviceDate !== dateFilter) return false;
      if (sourceFilter !== 'ALL' && o.sourceType !== sourceFilter) return false;
      return true;
    });
  }, [dateFilter, effectiveOrders, sourceFilter]);

  const filteredPendingDispatch = useMemo(() => {
    if (sourceFilter === 'CONTRACT') return [];
    return effectiveReservations.filter((r) => {
      if (!['NO_CANDIDATE', 'PENDING_MATCH'].includes(r.status)) return false;
      if (dateFilter !== 'ALL' && r.serviceDate !== dateFilter) return false;
      return true;
    });
  }, [dateFilter, effectiveReservations, sourceFilter]);

  const filteredUnresolvedExceptions = useMemo(() => {
    return effectiveExceptions.filter((c) => {
      if (c.decision) return false;
      const ord = orderById.get(c.orderId);
      if (dateFilter !== 'ALL') {
        const d = ord?.serviceDate ?? c.createdAt.slice(0, 10);
        if (d !== dateFilter) return false;
      }
      if (sourceFilter !== 'ALL' && ord && ord.sourceType !== sourceFilter) return false;
      return true;
    });
  }, [dateFilter, effectiveExceptions, orderById, sourceFilter]);

  const filteredPendingM2Bills = useMemo(() => {
    if (sourceFilter === 'CONTRACT') return [];
    if (!isLive) {
      return db.settlementRecords
        .filter((s) => s.settlementType === 'ONCE_ORDER' && s.status === 'PENDING')
        .map((s) => ({
          settlementId: s.settlementId,
          orderId: s.refId,
          elderId: s.elderId,
          workerId: s.workerId,
          periodLabel: s.periodLabel,
          amount: s.amount,
          status: s.status,
          reviewNote: null,
        }));
    }
    return m2PendingBills.filter((b) => {
      if (dateFilter === 'ALL') return true;
      const ord = orderById.get(b.orderId);
      return !ord || ord.serviceDate === dateFilter;
    });
  }, [dateFilter, db.settlementRecords, isLive, m2PendingBills, orderById, sourceFilter]);

  const filteredPendingM4Bills = useMemo(() => {
    if (sourceFilter === 'RESERVATION') return [];
    if (!isLive) {
      return db.settlementRecords
        .filter((s) => s.settlementType === 'CONTRACT_PERIOD' && s.status === 'PENDING')
        .map((s) => ({
          bill: {
            settlementId: s.settlementId,
            settlementType: 'CONTRACT_PERIOD' as const,
            refId: s.refId,
            elderId: s.elderId,
            workerId: s.workerId,
            periodLabel: s.periodLabel,
            amount: s.amount,
            status: 'PENDING' as const,
            createdAt: s.createdAt,
          },
          periodStart: s.periodLabel.slice(0, 7) + '-01',
          periodEnd: s.periodLabel.slice(0, 7) + '-28',
          baseAmount: s.amount,
          differences: [],
          adjustments: [],
        }));
    }
    return m4Payrolls.filter((p) => {
      if (p.bill.status !== 'PENDING') return false;
      if (dateFilter === 'ALL') return true;
      return dateFilter >= p.periodStart && dateFilter <= p.periodEnd;
    });
  }, [dateFilter, db.settlementRecords, isLive, m4Payrolls, sourceFilter]);

  const pendingReviewCount = filteredPendingM2Bills.length + filteredPendingM4Bills.length;

  // Pending Matters Table Rows
  const pendingMatters: PendingMatterRow[] = useMemo(() => {
    const rows: PendingMatterRow[] = [];

    for (const c of filteredUnresolvedExceptions) {
      rows.push({
        id: `exc-${c.caseId}`,
        kind: 'DISPUTE',
        typeLabel: '待裁决',
        target: `${CASE_KIND_LABELS[c.kind] ?? c.kind} · ${c.orderId}`,
        timeLabel: formatCompactClock(c.createdAt),
        sortKey: c.createdAt || '',
        actionLabel: '去裁决',
        targetRoute: 'm1-admin-exceptions',
      });
    }

    for (const r of filteredPendingDispatch) {
      const svcText =
        r.items.map((i) => serviceMap.get(i.serviceId)?.name ?? i.serviceId).join('、') || '上门服务';
      const hhmm = r.startTime.slice(0, 5);
      rows.push({
        id: `res-${r.reservationId}`,
        kind: 'DISPATCH',
        typeLabel: '待派单',
        target: `${svcText}（${r.serviceDate} ${hhmm}）`,
        timeLabel: hhmm,
        sortKey: `${r.serviceDate}T${hhmm}`,
        actionLabel: '去派单',
        targetRoute: 'm1-admin-dispatch',
      });
    }

    for (const p of filteredPendingM4Bills) {
      rows.push({
        id: `m4-${p.bill.settlementId}`,
        kind: 'REVIEW',
        typeLabel: '待复核',
        target: `${p.bill.periodLabel || '合同月薪'}（${p.bill.refId}）`,
        timeLabel: formatCompactClock(p.bill.createdAt),
        sortKey: p.bill.createdAt || p.periodStart,
        actionLabel: '去复核',
        targetRoute: 'm1-admin-settlements',
      });
    }

    for (const b of filteredPendingM2Bills) {
      rows.push({
        id: `m2-${b.settlementId}`,
        kind: 'REVIEW',
        typeLabel: '待复核',
        target: `按次费用 · ${b.periodLabel || b.orderId}`,
        timeLabel: b.orderId,
        sortKey: b.settlementId,
        actionLabel: '去复核',
        targetRoute: 'm1-admin-settlements',
      });
    }

    return rows.sort((a, b) => b.sortKey.localeCompare(a.sortKey));
  }, [
    filteredPendingDispatch,
    filteredPendingM2Bills,
    filteredPendingM4Bills,
    filteredUnresolvedExceptions,
    serviceMap,
  ]);

  const totalPages = Math.max(1, Math.ceil(pendingMatters.length / PAGE_SIZE));
  const safePage = Math.min(page, totalPages);
  const pagedMatters = pendingMatters.slice((safePage - 1) * PAGE_SIZE, safePage * PAGE_SIZE);

  useEffect(() => {
    setPage(1);
  }, [dateFilter, sourceFilter]);

  // Donut Chart Segments (strictly calculated from filteredOrders)
  const progressSegments = useMemo(() => {
    const pendingVisit = filteredOrders.filter((o) => o.status === 'PENDING_VISIT').length;
    const inService = filteredOrders.filter((o) => o.status === 'IN_SERVICE').length;
    const pendingConfirm = filteredOrders.filter((o) => o.status === 'PENDING_CONFIRM').length;
    const completed = filteredOrders.filter((o) => o.status === 'COMPLETED').length;
    const other =
      filteredOrders.length - pendingVisit - inService - pendingConfirm - completed;

    const base = [
      { key: 'PENDING_VISIT', label: '待履约', count: pendingVisit, color: '#1B75F0' },
      { key: 'IN_SERVICE', label: '履约中', count: inService, color: '#36BFA1' },
      { key: 'PENDING_CONFIRM', label: '待确认', count: pendingConfirm, color: '#F6C851' },
      { key: 'COMPLETED', label: '已完成', count: completed, color: '#D3DBE2' },
    ];
    if (other > 0) {
      base.push({ key: 'OTHER', label: '异常/终止', count: other, color: '#E05252' });
    }
    return base;
  }, [filteredOrders]);

  const donutArcs = useMemo(() => {
    const total = filteredOrders.length;
    const radius = 56;
    const circumference = 2 * Math.PI * radius;
    if (total === 0) return [];
    let offset = 0;
    return progressSegments
      .filter((seg) => seg.count > 0)
      .map((seg) => {
        const ratio = seg.count / total;
        const length = ratio * circumference;
        const arc = {
          ...seg,
          dasharray: `${length} ${circumference - length}`,
          dashoffset: -offset,
        };
        offset += length;
        return arc;
      });
  }, [filteredOrders.length, progressSegments]);

  // Recent Activity Feed (prioritize active live states & today's visits, crisp HH:mm times)
  const recentActivities: ActivityEvent[] = useMemo(() => {
    const list: ActivityEvent[] = [];

    const orderedVisits = [...filteredOrders].sort((a, b) => {
      const score = (o: VisitView) => {
        if (o.status === 'IN_SERVICE' || o.status === 'EXCEPTION' || o.status === 'PENDING_CONFIRM') return 0;
        if (o.serviceDate === todayIso) return 1;
        return 2;
      };
      const diff = score(a) - score(b);
      if (diff !== 0) return diff;
      return `${a.serviceDate}T${a.startTime}`.localeCompare(`${b.serviceDate}T${b.startTime}`);
    });

    for (const o of orderedVisits.slice(0, 6)) {
      const worker = resolveDisplayName(o.workerId, nameDirectory, db.users);
      const elder = resolveDisplayName(o.elderId, nameDirectory, db.users);
      const svc = summarizeOrderServices(o, serviceMap);
      const hhmm = o.startTime.slice(0, 5);
      const verb =
        o.status === 'COMPLETED'
          ? '已完成确认'
          : o.status === 'IN_SERVICE'
            ? '正在服务中'
            : o.status === 'PENDING_CONFIRM'
              ? '已签退待确认'
              : o.status === 'EXCEPTION'
                ? '进入异常处理'
                : '已获指派';
      const priorityPrefix =
        o.status === 'IN_SERVICE' || o.status === 'EXCEPTION' || o.status === 'PENDING_CONFIRM'
          ? '9-'
          : o.serviceDate === todayIso
            ? '8-'
            : '5-';
      list.push({
        id: `ord-${o.orderId}`,
        timeLabel: hhmm,
        sortKey: `${priorityPrefix}${o.serviceDate}T${hhmm}`,
        text: `${worker}${verb} · ${elder} ${o.serviceDate === todayIso ? '今天' : o.serviceDate} ${hhmm} ${svc}`,
      });
    }

    for (const c of filteredUnresolvedExceptions.slice(0, 3)) {
      list.push({
        id: `case-${c.caseId}`,
        timeLabel: formatCompactClock(c.createdAt),
        sortKey: `9-${c.createdAt || ''}`,
        text: `新增${CASE_KIND_LABELS[c.kind] ?? '履约异常'}（${c.orderId}）`,
      });
    }

    for (const r of filteredPendingDispatch.slice(0, 2)) {
      const svcText = r.items.map((i) => serviceMap.get(i.serviceId)?.name ?? i.serviceId).join('、');
      const hhmm = r.startTime.slice(0, 5);
      list.push({
        id: `resv-${r.reservationId}`,
        timeLabel: hhmm,
        sortKey: `7-${r.serviceDate}T${hhmm}`,
        text: `待派单预约 · ${svcText}（${r.serviceDate}）`,
      });
    }

    for (const p of filteredPendingM4Bills.slice(0, 2)) {
      list.push({
        id: `pay-${p.bill.settlementId}`,
        timeLabel: formatCompactClock(p.bill.createdAt),
        sortKey: `6-${p.bill.createdAt || p.periodStart}`,
        text: `${p.bill.periodLabel || '合同月薪'}待复核`,
      });
    }

    return list.sort((a, b) => b.sortKey.localeCompare(a.sortKey)).slice(0, 5);
  }, [
    db.users,
    filteredOrders,
    filteredPendingDispatch,
    filteredPendingM4Bills,
    filteredUnresolvedExceptions,
    nameDirectory,
    serviceMap,
    todayIso,
  ]);

  const scopeBadgeText = `${dateFilter === 'ALL' ? '全部日期' : dateFilter} · ${
    sourceFilter === 'ALL' ? '全部来源' : sourceFilter === 'RESERVATION' ? '临时预约' : '固定合同'
  }`;

  return (
    <div className="admin-overview">
      {/* Header & Consistent Scope Filters */}
      <div className="admin-header-row">
        <h1>工作概览</h1>

        <div className="admin-filter-bar" role="region" aria-label="统计日期与范围筛选">
          <label className="admin-filter-pill">
            <Calendar size={16} color="#4A6275" aria-hidden="true" />
            <span className="visually-hidden">筛选日期</span>
            <select
              aria-label="统计日期筛选"
              value={dateFilter}
              onChange={(e) => setDateFilter(e.target.value)}
            >
              <option value="ALL">全部日期</option>
              {availableDates.map((d) => (
                <option key={d} value={d}>
                  {d === todayIso ? `今天 (${d})` : d}
                </option>
              ))}
            </select>
          </label>

          <label className="admin-filter-pill">
            <span className="visually-hidden">业务范围筛选</span>
            <select
              aria-label="业务来源与社区范围"
              value={sourceFilter}
              onChange={(e) => setSourceFilter(e.target.value as 'ALL' | 'RESERVATION' | 'CONTRACT')}
            >
              <option value="ALL">全部社区 / 全部来源</option>
              <option value="RESERVATION">仅临时预约（M2）</option>
              <option value="CONTRACT">仅固定合同（M4）</option>
            </select>
          </label>

          <button
            type="button"
            className="admin-icon-btn"
            aria-label="刷新概览数据"
            disabled={loading}
            onClick={() => void loadLiveOverview()}
          >
            <RefreshCw size={17} aria-hidden="true" />
          </button>
        </div>
      </div>

      {/* Honest Partial-Failure Alert */}
      {loadErrors.length > 0 && (
        <div className="callout danger" role="alert" style={{ marginBottom: 0 }}>
          <strong>部分监管接口返回错误：</strong>
          {loadErrors.join('；')}
        </div>
      )}

      {/* 4 Clickable KPI Cards */}
      <section className="admin-kpi-row" aria-label="核心运营统计指标">
        <button
          type="button"
          className="admin-kpi-card"
          onClick={() => navigate('m3-fulfillment-view')}
        >
          <span className="admin-kpi-icon blue" aria-hidden="true">
            <Home size={24} />
          </span>
          <div>
            <div className="admin-kpi-label">{dateFilter === todayIso ? '今日服务' : '范围内服务'}</div>
            <div className="admin-kpi-num">{filteredOrders.length}</div>
            <div className="admin-kpi-scope">{scopeBadgeText}</div>
          </div>
        </button>

        <button
          type="button"
          className="admin-kpi-card"
          onClick={() => navigate('m1-admin-dispatch')}
        >
          <span className="admin-kpi-icon mint" aria-hidden="true">
            <ClipboardList size={24} />
          </span>
          <div>
            <div className="admin-kpi-label">待派单</div>
            <div className="admin-kpi-num">{filteredPendingDispatch.length}</div>
            <div className="admin-kpi-scope">无候选 / 待匹配</div>
          </div>
        </button>

        <button
          type="button"
          className="admin-kpi-card"
          onClick={() => navigate('m1-admin-exceptions')}
        >
          <span className="admin-kpi-icon amber" aria-hidden="true">
            <Scale size={24} />
          </span>
          <div>
            <div className="admin-kpi-label">待裁决</div>
            <div className="admin-kpi-num">{filteredUnresolvedExceptions.length}</div>
            <div className="admin-kpi-scope">未结履约异常</div>
          </div>
        </button>

        <button
          type="button"
          className="admin-kpi-card"
          onClick={() => navigate('m1-admin-settlements')}
        >
          <span className="admin-kpi-icon purple" aria-hidden="true">
            <FileSearch size={24} />
          </span>
          <div>
            <div className="admin-kpi-label">待复核</div>
            <div className="admin-kpi-num">{pendingReviewCount}</div>
            <div className="admin-kpi-scope">按次与月薪待核</div>
          </div>
        </button>
      </section>

      {/* Main Content Split: Pending Matters Table + Service Progress & Activity */}
      <div className="admin-main-grid">
        {/* Left: Pending Matters Table */}
        <section className="admin-surface" aria-label="待处理事项">
          <div className="admin-surface-head">
            <h2>待处理事项</h2>
            <button
              type="button"
              className="admin-action-link"
              onClick={() => navigate('m1-admin-exceptions')}
            >
              查看全部 &gt;
            </button>
          </div>

          <div className="table-wrapper" style={{ border: 0 }}>
            <table className="admin-pending-table">
              <thead>
                <tr>
                  <th scope="col">事项类型</th>
                  <th scope="col">关联对象</th>
                  <th scope="col">提交时间</th>
                  <th scope="col">操作</th>
                </tr>
              </thead>
              <tbody>
                {pagedMatters.length > 0 ? (
                  pagedMatters.map((row) => (
                    <tr key={row.id}>
                      <td>
                        <span className="admin-type-cell">
                          {row.kind === 'DISPUTE' ? (
                            <Scale size={18} color="#D9822B" aria-hidden="true" />
                          ) : row.kind === 'DISPATCH' ? (
                            <ClipboardList size={18} color="#1F9D75" aria-hidden="true" />
                          ) : (
                            <FileSearch size={18} color="#6E56CF" aria-hidden="true" />
                          )}
                          <span>{row.typeLabel}</span>
                        </span>
                      </td>
                      <td>{row.target}</td>
                      <td className="tabular-nums" style={{ color: 'var(--admin-ink-muted)' }}>
                        {row.timeLabel}
                      </td>
                      <td>
                        <button
                          type="button"
                          className="admin-action-link"
                          onClick={() => navigate(row.targetRoute)}
                        >
                          {row.actionLabel}
                        </button>
                      </td>
                    </tr>
                  ))
                ) : (
                  <tr>
                    <td colSpan={4} style={{ textAlign: 'center', color: 'var(--admin-ink-muted)', padding: '2rem 1rem' }}>
                      当前筛选范围内暂无待人工介入事项。
                    </td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>

          <div className="admin-pagination">
            <span className="tabular-nums">共{pendingMatters.length}条</span>
            <div className="admin-page-btns" role="navigation" aria-label="待处理事项分页">
              <button
                type="button"
                className="admin-page-btn"
                aria-label="上一页"
                disabled={safePage <= 1}
                onClick={() => setPage((p) => Math.max(1, p - 1))}
              >
                <ChevronLeft size={15} aria-hidden="true" />
              </button>
              {Array.from({ length: totalPages }, (_, i) => i + 1).map((pNum) => (
                <button
                  key={pNum}
                  type="button"
                  className="admin-page-btn"
                  aria-current={safePage === pNum ? 'page' : undefined}
                  onClick={() => setPage(pNum)}
                >
                  {pNum}
                </button>
              ))}
              <button
                type="button"
                className="admin-page-btn"
                aria-label="下一页"
                disabled={safePage >= totalPages}
                onClick={() => setPage((p) => Math.min(totalPages, p + 1))}
              >
                <ChevronRight size={15} aria-hidden="true" />
              </button>
            </div>
          </div>
        </section>

        {/* Right Column: Service Progress Donut + Recent Activity */}
        <div className="worker-col-stack">
          {/* Service Progress Donut */}
          <section className="admin-surface" aria-label="服务进度">
            <div className="admin-surface-head">
              <h2>服务进度</h2>
              <span className="field-hint" style={{ fontSize: '0.8rem' }}>
                {scopeBadgeText}
              </span>
            </div>

            <div className="admin-donut-layout">
              <div className="admin-donut-wrap">
                <svg viewBox="0 0 148 148" width="152" height="152" aria-hidden="true">
                  <circle
                    cx="74"
                    cy="74"
                    r="56"
                    fill="none"
                    stroke="#E8EEF4"
                    strokeWidth="22"
                  />
                  {donutArcs.map((arc) => (
                    <circle
                      key={arc.key}
                      cx="74"
                      cy="74"
                      r="56"
                      fill="none"
                      stroke={arc.color}
                      strokeWidth="22"
                      strokeDasharray={arc.dasharray}
                      strokeDashoffset={arc.dashoffset}
                      transform="rotate(-90 74 74)"
                    />
                  ))}
                </svg>
                <div className="admin-donut-center">
                  <span className="admin-donut-total">{filteredOrders.length}</span>
                </div>
              </div>

              <ul className="admin-legend-list">
                {progressSegments.map((seg) => (
                  <li key={seg.key} className="admin-legend-item">
                    <span className="admin-legend-left">
                      <span
                        className="admin-legend-dot"
                        style={{ background: seg.color }}
                        aria-hidden="true"
                      />
                      <span>{seg.label}</span>
                    </span>
                    <span className="admin-legend-num">{seg.count}</span>
                  </li>
                ))}
              </ul>
            </div>
          </section>

          {/* Recent Business Changes */}
          <section className="admin-surface" aria-label="最近业务变化">
            <div className="admin-surface-head">
              <h2>最近业务变化</h2>
            </div>

            {recentActivities.length > 0 ? (
              <ul className="admin-activity-list">
                {recentActivities.map((ev) => (
                  <li key={ev.id} className="admin-activity-item">
                    <span className="admin-activity-time">{ev.timeLabel}</span>
                    <span className="admin-activity-node" aria-hidden="true">
                      <span className="admin-activity-dot" />
                    </span>
                    <span className="admin-activity-text">{ev.text}</span>
                  </li>
                ))}
              </ul>
            ) : (
              <p className="field-hint" style={{ margin: '0.5rem 0' }}>
                当前筛选范围内暂无业务动态。
              </p>
            )}
          </section>
        </div>
      </div>
    </div>
  );
}
