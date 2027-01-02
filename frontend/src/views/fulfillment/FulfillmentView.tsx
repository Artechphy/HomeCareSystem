import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertTriangle,
  CheckCircle2,
  ClipboardList,
  Clock,
  KeyRound,
  LogIn,
  LogOut,
  RefreshCw,
  ShieldCheck,
  Star,
} from 'lucide-react';
import { ApiClientError } from '@/api/client';
import { m2Api } from '@/api/m2Api';
import { ModalDialog } from '@/components/ModalDialog';
import type { ShellRuntimeContext } from '@/types/domain';
import {
  CASE_KIND_LABELS,
  DECISION_LABELS,
  ORDER_STATUS_LABELS,
  SOURCE_LABELS,
  formatClock,
  formatTime,
  m3Api,
  windowEndInstant,
} from './m3Api';
import type {
  AuditView,
  CaseKind,
  CaseView,
  OrderStatus,
  PassView,
  RecordView,
  ReviewDecision,
  VisitSource,
  VisitView,
} from './m3Api';

type Notify = ShellRuntimeContext['notify'];

function describeError(error: unknown): string {
  if (error instanceof ApiClientError) {
    const trace = error.traceId ? `，追踪号 ${error.traceId}` : '';
    return `${error.message}（错误码 ${error.code}${trace}）`;
  }
  if (error instanceof Error) return error.message;
  return '请求失败，请稍后重试';
}

function statusBadgeClass(status: OrderStatus): string {
  switch (status) {
    case 'COMPLETED':
      return 'badge badge-ok';
    case 'EXCEPTION':
      return 'badge badge-danger';
    case 'PENDING_CONFIRM':
      return 'badge badge-warn';
    case 'IN_SERVICE':
      return 'badge badge-brand';
    case 'CANCELLED':
    case 'TERMINATED':
      return 'badge badge-neutral';
    default:
      return 'badge badge-temp';
  }
}

function itemsSummary(order: VisitView): string {
  return order.items.map((item) => `${item.serviceName} ${item.minutes} 分钟`).join('、');
}

/** M3 履约工作面：按当前登录角色展示老人端 / 劳务端 / 管理端操作，数据全部来自 /api/m3。 */
export function FulfillmentView({ ctx }: { ctx: ShellRuntimeContext }) {
  const { currentUser } = ctx;
  const isElder = currentUser.role === 'ELDER';
  const isWorker = currentUser.role === 'WORKER';
  const isAdmin = currentUser.role === 'ADMIN';

  const [orders, setOrders] = useState<VisitView[]>([]);
  const [cases, setCases] = useState<CaseView[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState('');
  const [statusFilter, setStatusFilter] = useState<OrderStatus | ''>('');
  const [dateFilter, setDateFilter] = useState('');
  const [sourceFilter, setSourceFilter] = useState<VisitSource | ''>('');
  const [detailOrderId, setDetailOrderId] = useState<string | null>(ctx.routeParams?.orderId ?? null);
  const [resolveCase, setResolveCase] = useState<CaseView | null>(null);
  const reqSeqRef = useRef(0);

  useEffect(() => {
    if (ctx.routeParams?.orderId) {
      setDetailOrderId(ctx.routeParams.orderId);
    }
  }, [ctx.routeParams?.orderId]);

  const reload = useCallback(async () => {
    const seq = ++reqSeqRef.current;
    setLoading(true);
    try {
      const orderRes = await m3Api.listOrders({
        status: statusFilter,
        serviceDate: dateFilter,
        sourceType: sourceFilter,
        pageSize: 100,
      });
      if (reqSeqRef.current !== seq) return;
      setOrders(orderRes.data.items);
      if (isAdmin) {
        const caseRes = await m3Api.listExceptions({ pageSize: 100 });
        if (reqSeqRef.current !== seq) return;
        setCases(caseRes.data.items);
      }
      setLoadError('');
    } catch (error) {
      if (reqSeqRef.current !== seq) return;
      setLoadError(describeError(error));
    } finally {
      if (reqSeqRef.current === seq) {
        setLoading(false);
      }
    }
  }, [dateFilter, isAdmin, sourceFilter, statusFilter]);

  useEffect(() => {
    void reload();
  }, [reload]);

  const title = isElder ? '老人端 · 履约确认' : isWorker ? '劳务端 · 上门打卡' : '管理端 · 履约监督与异常裁决';
  const subtitle = isElder
    ? '待上门时向劳务出示服务码，服务结束后核对凭证并确认完成、评价一次'
    : isWorker
      ? '凭服务码签到、到达约定结束时间后填写说明签退，异常可随时上报'
      : '统一工单总览、异常事实裁决与全流程审计追溯';

  const pendingResolveCount = useMemo(() => cases.filter((item) => !item.decision).length, [cases]);

  return (
    <div>
      <div className="page-header">
        <div>
          <h1>{title}</h1>
          <p className="page-subtitle">{subtitle}</p>
        </div>
        <button type="button" className="btn" onClick={() => void reload()} disabled={loading}>
          <RefreshCw size={16} aria-hidden="true" />
          {loading ? '刷新中…' : '刷新'}
        </button>
      </div>

      {loadError && (
        <div className="callout" role="alert" style={{ marginBottom: '1rem' }}>
          <AlertTriangle size={16} aria-hidden="true" /> 无法读取履约数据：{loadError}
        </div>
      )}

      {isElder && (
        <ElderPanel orders={orders} notify={ctx.notify} reload={reload} onDetail={setDetailOrderId} />
      )}
      {isWorker && (
        <WorkerPanel orders={orders} notify={ctx.notify} reload={reload} onDetail={setDetailOrderId} />
      )}
      {isAdmin && (
        <AdminPanel
          orders={orders}
          cases={cases}
          loading={loading}
          pendingResolveCount={pendingResolveCount}
          filters={{
            status: statusFilter,
            date: dateFilter,
            source: sourceFilter,
            onStatus: setStatusFilter,
            onDate: setDateFilter,
            onSource: setSourceFilter,
          }}
          onDetail={setDetailOrderId}
          onResolve={setResolveCase}
        />
      )}

      {detailOrderId && (
        <DetailDialog orderId={detailOrderId} onClose={() => setDetailOrderId(null)} />
      )}
      {resolveCase && (
        <ResolveDialog
          target={resolveCase}
          notify={ctx.notify}
          onClose={() => setResolveCase(null)}
          onDone={() => {
            setResolveCase(null);
            void reload();
          }}
        />
      )}
    </div>
  );
}

// ------------------------------------------------------------------ 老人端

function ElderPanel({
  orders,
  notify,
  reload,
  onDetail,
}: {
  orders: VisitView[];
  notify: Notify;
  reload: () => Promise<void>;
  onDetail: (orderId: string) => void;
}) {
  const [codeOrder, setCodeOrder] = useState<VisitView | null>(null);
  const [confirmOrder, setConfirmOrder] = useState<VisitView | null>(null);
  const [ratingOrder, setRatingOrder] = useState<VisitView | null>(null);
  const [reportOrder, setReportOrder] = useState<VisitView | null>(null);
  const [records, setRecords] = useState<Record<string, RecordView>>({});

  const pendingVisit = orders.filter((order) => order.status === 'PENDING_VISIT');
  const inService = orders.filter((order) => order.status === 'IN_SERVICE');
  const pendingConfirm = orders.filter((order) => order.status === 'PENDING_CONFIRM');
  const exceptionOrders = orders.filter((order) => order.status === 'EXCEPTION');
  const completedOrders = orders.filter((order) => order.status === 'COMPLETED');
  const closedOrders = orders.filter(
    (order) => order.status === 'CANCELLED' || order.status === 'TERMINATED'
  );
  const completedKey = completedOrders.map((order) => order.orderId).join(',');

  useEffect(() => {
    let cancelled = false;
    const missing = completedOrders.filter((order) => !records[order.orderId]);
    void Promise.all(
      missing.map(async (order) => {
        try {
          const res = await m3Api.getRecord(order.orderId);
          if (!cancelled) {
            setRecords((prev) => ({ ...prev, [order.orderId]: res.data }));
          }
        } catch {
          // 单条凭证读取失败不阻塞列表，详情弹窗可重试
        }
      })
    );
    return () => {
      cancelled = true;
    };
    // records 仅作为补拉判断，不作为重拉触发源
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [completedKey]);

  return (
    <div>
      <section className="card" style={{ marginBottom: '1rem' }}>
        <div className="card-head">
          <h2>
            <KeyRound size={18} aria-hidden="true" /> 待上门工单（{pendingVisit.length}）
          </h2>
        </div>
        {pendingVisit.length === 0 && <p className="field-hint">暂无待上门工单。</p>}
        <div className="grid-2">
          {pendingVisit.map((order) => (
            <div key={order.orderId} className="card" style={{ background: 'var(--color-bg, #f8fafc)' }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', gap: 8 }}>
                <strong>
                  {order.serviceDate} {order.startTime}–{order.endTime}
                </strong>
                <span className={statusBadgeClass(order.status)}>{ORDER_STATUS_LABELS[order.status]}</span>
              </div>
              <p className="field-hint">
                {SOURCE_LABELS[order.sourceType]} · 上门劳务 {order.workerId}
              </p>
              <p style={{ margin: '0.4rem 0' }}>{itemsSummary(order)}</p>
              <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
                <button type="button" className="btn btn-primary btn-sm" onClick={() => setCodeOrder(order)}>
                  <KeyRound size={15} aria-hidden="true" /> 出示服务码
                </button>
                <button type="button" className="btn btn-sm" onClick={() => onDetail(order.orderId)}>
                  <ClipboardList size={15} aria-hidden="true" /> 详情
                </button>
                <button type="button" className="btn btn-sm" onClick={() => setReportOrder(order)}>
                  <AlertTriangle size={15} aria-hidden="true" /> 登记异常
                </button>
              </div>
            </div>
          ))}
        </div>
      </section>

      <section className="card" style={{ marginBottom: '1rem' }}>
        <div className="card-head">
          <h2>
            <Clock size={18} aria-hidden="true" /> 服务中工单（{inService.length}）
          </h2>
        </div>
        {inService.length === 0 && <p className="field-hint">当前暂无正在服务中的工单。</p>}
        <div className="grid-2">
          {inService.map((order) => (
            <div key={order.orderId} className="card" style={{ background: 'var(--color-bg, #f8fafc)' }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', gap: 8 }}>
                <strong>
                  {order.serviceDate} {order.startTime}–{order.endTime}
                </strong>
                <span className={statusBadgeClass(order.status)}>{ORDER_STATUS_LABELS[order.status]}</span>
              </div>
              <p className="field-hint">
                {SOURCE_LABELS[order.sourceType]} · 上门劳务 {order.workerId} 已核码签到，正在履约中
              </p>
              <p style={{ margin: '0.4rem 0' }}>{itemsSummary(order)}</p>
              <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
                <button type="button" className="btn btn-sm" onClick={() => onDetail(order.orderId)}>
                  <ClipboardList size={15} aria-hidden="true" /> 详情
                </button>
                <button type="button" className="btn btn-sm" onClick={() => setReportOrder(order)}>
                  <AlertTriangle size={15} aria-hidden="true" /> 登记异常
                </button>
              </div>
            </div>
          ))}
        </div>
      </section>

      <section className="card" style={{ marginBottom: '1rem' }}>
        <div className="card-head">
          <h2>
            <CheckCircle2 size={18} aria-hidden="true" /> 待确认完成（{pendingConfirm.length}）
          </h2>
        </div>
        {pendingConfirm.length === 0 && <p className="field-hint">暂无待确认工单。</p>}
        <div className="grid-2">
          {pendingConfirm.map((order) => (
            <div key={order.orderId} className="card" style={{ background: 'var(--color-bg, #f8fafc)' }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', gap: 8 }}>
                <strong>
                  {order.serviceDate} {order.startTime}–{order.endTime}
                </strong>
                <span className={statusBadgeClass(order.status)}>{ORDER_STATUS_LABELS[order.status]}</span>
              </div>
              <p className="field-hint">
                劳务 {order.workerId} 已签退，请核对上门凭证后确认完成
              </p>
              <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
                <button type="button" className="btn btn-primary btn-sm" onClick={() => setConfirmOrder(order)}>
                  <CheckCircle2 size={15} aria-hidden="true" /> 核对并确认完成
                </button>
                <button type="button" className="btn btn-sm" onClick={() => onDetail(order.orderId)}>
                  <ClipboardList size={15} aria-hidden="true" /> 详情
                </button>
                <button type="button" className="btn btn-sm" onClick={() => setReportOrder(order)}>
                  <AlertTriangle size={15} aria-hidden="true" /> 登记异议/异常
                </button>
              </div>
            </div>
          ))}
        </div>
      </section>

      {exceptionOrders.length > 0 && (
        <section className="card" style={{ marginBottom: '1rem' }}>
          <div className="card-head">
            <h2>
              <AlertTriangle size={18} aria-hidden="true" /> 异常处理中（{exceptionOrders.length}）
            </h2>
          </div>
          <div className="table-wrapper">
            <table className="data-table">
              <thead>
                <tr>
                  <th>工单</th>
                  <th>服务窗口</th>
                  <th>来源</th>
                  <th>说明</th>
                  <th>操作</th>
                </tr>
              </thead>
              <tbody>
                {exceptionOrders.map((order) => (
                  <tr key={order.orderId}>
                    <td className="mono">{order.orderId}</td>
                    <td>
                      {order.serviceDate} {order.startTime}–{order.endTime}
                    </td>
                    <td>{SOURCE_LABELS[order.sourceType]}</td>
                    <td className="field-hint">已登记异常，等待平台裁决</td>
                    <td>
                      <button type="button" className="btn btn-sm" onClick={() => onDetail(order.orderId)}>
                        详情
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>
      )}

      <section className="card" style={{ marginBottom: '1rem' }}>
        <div className="card-head">
          <h2>
            <Star size={18} aria-hidden="true" /> 已完成与评价（{completedOrders.length}）
          </h2>
        </div>
        {completedOrders.length === 0 && <p className="field-hint">暂无已完成工单。</p>}
        {completedOrders.length > 0 && (
          <div className="table-wrapper">
            <table className="data-table">
              <thead>
                <tr>
                  <th>工单</th>
                  <th>服务窗口</th>
                  <th>实际时长</th>
                  <th>评价</th>
                  <th>操作</th>
                </tr>
              </thead>
              <tbody>
                {completedOrders.map((order) => {
                  const record = records[order.orderId];
                  return (
                    <tr key={order.orderId}>
                      <td className="mono">{order.orderId}</td>
                      <td>
                        {order.serviceDate} {order.startTime}–{order.endTime}
                      </td>
                      <td>{record?.actualMinutes !== undefined ? `${record.actualMinutes} 分钟` : '…'}</td>
                      <td>
                        {record?.rating !== undefined ? (
                          <span className="badge badge-ok">已评价 ★{record.rating}</span>
                        ) : (
                          <span className="badge badge-warn">待评价</span>
                        )}
                      </td>
                      <td style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
                        {record?.rating === undefined && (
                          <button type="button" className="btn btn-primary btn-sm" onClick={() => setRatingOrder(order)}>
                            <Star size={15} aria-hidden="true" /> 评价
                          </button>
                        )}
                        <button type="button" className="btn btn-sm" onClick={() => onDetail(order.orderId)}>
                          详情
                        </button>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </section>

      {closedOrders.length > 0 && (
        <section className="card">
          <div className="card-head">
            <h2>已撤销 / 已终止（{closedOrders.length}）</h2>
          </div>
          <div className="table-wrapper">
            <table className="data-table">
              <thead>
                <tr>
                  <th>工单</th>
                  <th>服务窗口</th>
                  <th>状态</th>
                  <th>操作</th>
                </tr>
              </thead>
              <tbody>
                {closedOrders.map((order) => (
                  <tr key={order.orderId}>
                    <td className="mono">{order.orderId}</td>
                    <td>
                      {order.serviceDate} {order.startTime}–{order.endTime}
                    </td>
                    <td>
                      <span className={statusBadgeClass(order.status)}>{ORDER_STATUS_LABELS[order.status]}</span>
                    </td>
                    <td>
                      <button type="button" className="btn btn-sm" onClick={() => onDetail(order.orderId)}>
                        详情
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>
      )}

      {codeOrder && <CodeDialog order={codeOrder} onClose={() => setCodeOrder(null)} />}
      {confirmOrder && (
        <ConfirmDialog
          order={confirmOrder}
          notify={notify}
          onClose={() => setConfirmOrder(null)}
          onDone={() => {
            setConfirmOrder(null);
            void reload();
          }}
        />
      )}
      {ratingOrder && (
        <RatingDialog
          order={ratingOrder}
          notify={notify}
          onClose={() => setRatingOrder(null)}
          onDone={() => {
            const ratedId = ratingOrder.orderId;
            setRatingOrder(null);
            setRecords((prev) => {
              const next = { ...prev };
              delete next[ratedId];
              return next;
            });
            void m3Api.getRecord(ratedId).then((res) => {
              setRecords((prev) => ({ ...prev, [ratedId]: res.data }));
            }).catch(() => {});
            void reload();
          }}
        />
      )}
      {reportOrder && (
        <ReportDialog
          order={reportOrder}
          notify={notify}
          defaultKind="DISPUTE"
          onClose={() => setReportOrder(null)}
          onDone={() => {
            setReportOrder(null);
            void reload();
          }}
        />
      )}
    </div>
  );
}

// ------------------------------------------------------------------ 劳务端

function WorkerPanel({
  orders,
  notify,
  reload,
  onDetail,
}: {
  orders: VisitView[];
  notify: Notify;
  reload: () => Promise<void>;
  onDetail: (orderId: string) => void;
}) {
  const [checkInOrder, setCheckInOrder] = useState<VisitView | null>(null);
  const [checkOutOrder, setCheckOutOrder] = useState<VisitView | null>(null);
  const [reportOrder, setReportOrder] = useState<VisitView | null>(null);
  const [returnOrder, setReturnOrder] = useState<VisitView | null>(null);
  const [returnReason, setReturnReason] = useState('');
  const [returnBusy, setReturnBusy] = useState(false);

  const submitReturn = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!returnOrder || !returnReason.trim()) return;
    setReturnBusy(true);
    try {
      await m2Api.returnAssignment(returnOrder.visitId, returnReason.trim());
      notify(`已退单（指派 ${returnOrder.visitId}），旧工单已取消并释放占用。`, 'success');
      setReturnOrder(null);
      setReturnReason('');
      await reload();
    } catch (error) {
      notify(`退单失败：${describeError(error)}`, 'error');
      if (error instanceof ApiClientError && error.httpStatus === 409) {
        await reload();
      }
    } finally {
      setReturnBusy(false);
    }
  };

  const pendingVisit = orders.filter((order) => order.status === 'PENDING_VISIT');
  const inService = orders.filter((order) => order.status === 'IN_SERVICE');
  const others = orders.filter(
    (order) => order.status !== 'PENDING_VISIT' && order.status !== 'IN_SERVICE'
  );

  return (
    <div>
      <section className="card" style={{ marginBottom: '1rem' }}>
        <div className="card-head">
          <h2>
            <LogIn size={18} aria-hidden="true" /> 待上门签到（{pendingVisit.length}）
          </h2>
        </div>
        {pendingVisit.length === 0 && <p className="field-hint">暂无待签到工单。</p>}
        <div className="grid-2">
          {pendingVisit.map((order) => (
            <div key={order.orderId} className="card" style={{ background: 'var(--color-bg, #f8fafc)' }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', gap: 8 }}>
                <strong>
                  {order.serviceDate} {order.startTime}–{order.endTime}
                </strong>
                <span className={statusBadgeClass(order.status)}>{ORDER_STATUS_LABELS[order.status]}</span>
              </div>
              <p className="field-hint">
                {SOURCE_LABELS[order.sourceType]} · 服务对象 {order.elderId}
              </p>
              <p style={{ margin: '0.4rem 0' }}>{itemsSummary(order)}</p>
              <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
                <button type="button" className="btn btn-primary btn-sm" onClick={() => setCheckInOrder(order)}>
                  <LogIn size={15} aria-hidden="true" /> 输入服务码签到
                </button>
                <button type="button" className="btn btn-sm" onClick={() => onDetail(order.orderId)}>
                  <ClipboardList size={15} aria-hidden="true" /> 详情
                </button>
                <button type="button" className="btn btn-sm" onClick={() => setReportOrder(order)}>
                  <AlertTriangle size={15} aria-hidden="true" /> 登记异常
                </button>
                {order.sourceType === 'RESERVATION' && (
                  <button
                    type="button"
                    className="btn btn-sm btn-danger"
                    onClick={() => {
                      setReturnOrder(order);
                      setReturnReason('');
                    }}
                  >
                    退单重派
                  </button>
                )}
              </div>
            </div>
          ))}
        </div>
      </section>

      <section className="card" style={{ marginBottom: '1rem' }}>
        <div className="card-head">
          <h2>
            <Clock size={18} aria-hidden="true" /> 服务中（{inService.length}）
          </h2>
        </div>
        {inService.length === 0 && <p className="field-hint">当前没有服务中的工单。</p>}
        <div className="grid-2">
          {inService.map((order) => {
            const ended = Date.now() >= windowEndInstant(order);
            return (
              <div key={order.orderId} className="card" style={{ background: 'var(--color-bg, #f8fafc)' }}>
                <div style={{ display: 'flex', justifyContent: 'space-between', gap: 8 }}>
                  <strong>
                    {order.serviceDate} {order.startTime}–{order.endTime}
                  </strong>
                  <span className={statusBadgeClass(order.status)}>{ORDER_STATUS_LABELS[order.status]}</span>
                </div>
                <p className="field-hint">
                  已签到，服务对象 {order.elderId} · {ended ? '已到约定结束时间，可填写说明签退' : `到达约定结束时间 ${order.endTime} 后才能签退`}
                </p>
                <p style={{ margin: '0.4rem 0' }}>{itemsSummary(order)}</p>
                <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
                  <button
                    type="button"
                    className="btn btn-primary btn-sm"
                    onClick={() => setCheckOutOrder(order)}
                    disabled={!ended}
                    title={ended ? '' : `到达约定结束时间 ${order.endTime} 后才能签退`}
                  >
                    <LogOut size={15} aria-hidden="true" /> 填写说明签退
                  </button>
                  <button type="button" className="btn btn-sm" onClick={() => onDetail(order.orderId)}>
                    <ClipboardList size={15} aria-hidden="true" /> 详情
                  </button>
                  <button type="button" className="btn btn-sm" onClick={() => setReportOrder(order)}>
                    <AlertTriangle size={15} aria-hidden="true" /> 登记异常
                  </button>
                </div>
              </div>
            );
          })}
        </div>
      </section>

      <section className="card">
        <div className="card-head">
          <h2>
            <ClipboardList size={18} aria-hidden="true" /> 其他工单记录（{others.length}）
          </h2>
        </div>
        {others.length === 0 && <p className="field-hint">暂无历史工单。</p>}
        {others.length > 0 && (
          <div className="table-wrapper">
            <table className="data-table">
              <thead>
                <tr>
                  <th>工单</th>
                  <th>服务窗口</th>
                  <th>来源</th>
                  <th>状态</th>
                  <th>操作</th>
                </tr>
              </thead>
              <tbody>
                {others.map((order) => (
                  <tr key={order.orderId}>
                    <td className="mono">{order.orderId}</td>
                    <td>
                      {order.serviceDate} {order.startTime}–{order.endTime}
                    </td>
                    <td>{SOURCE_LABELS[order.sourceType]}</td>
                    <td>
                      <span className={statusBadgeClass(order.status)}>{ORDER_STATUS_LABELS[order.status]}</span>
                    </td>
                    <td>
                      <button type="button" className="btn btn-sm" onClick={() => onDetail(order.orderId)}>
                        详情
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>

      {checkInOrder && (
        <CheckInDialog
          order={checkInOrder}
          notify={notify}
          onClose={() => setCheckInOrder(null)}
          onDone={() => {
            setCheckInOrder(null);
            void reload();
          }}
        />
      )}
      {checkOutOrder && (
        <CheckOutDialog
          order={checkOutOrder}
          notify={notify}
          onClose={() => setCheckOutOrder(null)}
          onDone={() => {
            setCheckOutOrder(null);
            void reload();
          }}
        />
      )}
      {reportOrder && (
        <ReportDialog
          order={reportOrder}
          notify={notify}
          defaultKind="INCOMPLETE"
          onClose={() => setReportOrder(null)}
          onDone={() => {
            setReportOrder(null);
            void reload();
          }}
        />
      )}
      <ModalDialog
        open={Boolean(returnOrder)}
        title={`临时单退单重派：${returnOrder?.orderId ?? ''}`}
        onClose={() => setReturnOrder(null)}
      >
        {returnOrder && (
          <form className="form-grid" onSubmit={(e) => void submitReturn(e)}>
            <div className="callout warn" style={{ marginBottom: 0 }}>
              仅待上门临时单可退单；已签到后系统将拒绝退单（12007）。退单后原工单作废、占用释放，同一预约不再派回给您。
            </div>
            <div className="field">
              <label htmlFor="m3-worker-return-reason">退单原因（必填）</label>
              <textarea
                id="m3-worker-return-reason"
                rows={3}
                required
                placeholder="请说明退单原因"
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

// ------------------------------------------------------------------ 管理端

function AdminPanel({
  orders,
  cases,
  loading,
  pendingResolveCount,
  filters,
  onDetail,
  onResolve,
}: {
  orders: VisitView[];
  cases: CaseView[];
  loading: boolean;
  pendingResolveCount: number;
  filters: {
    status: OrderStatus | '';
    date: string;
    source: VisitSource | '';
    onStatus: (value: OrderStatus | '') => void;
    onDate: (value: string) => void;
    onSource: (value: VisitSource | '') => void;
  };
  onDetail: (orderId: string) => void;
  onResolve: (item: CaseView) => void;
}) {
  const exceptionOrders = orders.filter((order) => order.status === 'EXCEPTION').length;
  const pendingConfirm = orders.filter((order) => order.status === 'PENDING_CONFIRM').length;
  const completed = orders.filter((order) => order.status === 'COMPLETED').length;

  return (
    <div>
      <div className="kpi-grid" style={{ marginBottom: '1rem' }}>
        <div className="kpi-card">
          <div className="kpi-label">未决异常</div>
          <div className="kpi-value">{pendingResolveCount}</div>
          <div className="kpi-foot">等待平台裁决</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-label">异常处理中工单</div>
          <div className="kpi-value">{exceptionOrders}</div>
          <div className="kpi-foot">当前筛选范围</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-label">待老人确认</div>
          <div className="kpi-value">{pendingConfirm}</div>
          <div className="kpi-foot">当前筛选范围</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-label">已完成</div>
          <div className="kpi-value">{completed}</div>
          <div className="kpi-foot">当前筛选范围</div>
        </div>
      </div>

      <section className="card" style={{ marginBottom: '1rem' }}>
        <div className="card-head">
          <h2>
            <ShieldCheck size={18} aria-hidden="true" /> 异常事实与裁决（{cases.length}）
          </h2>
        </div>
        {cases.length === 0 && <p className="field-hint">暂无异常记录。</p>}
        {cases.length > 0 && (
          <div className="table-wrapper">
            <table className="data-table">
              <thead>
                <tr>
                  <th>工单</th>
                  <th>类别</th>
                  <th>事实说明</th>
                  <th>登记人 / 时间</th>
                  <th>裁决</th>
                  <th>操作</th>
                </tr>
              </thead>
              <tbody>
                {cases.map((item) => (
                  <tr key={item.caseId}>
                    <td className="mono">{item.orderId}</td>
                    <td>
                      <span className={item.decision ? 'badge badge-neutral' : 'badge badge-danger'}>
                        {CASE_KIND_LABELS[item.kind]}
                      </span>
                    </td>
                    <td>{item.reason}</td>
                    <td className="field-hint">
                      {item.reportedBy}
                      <br />
                      {formatTime(item.createdAt)}
                    </td>
                    <td>
                      {item.decision ? (
                        <span className="badge badge-ok">{DECISION_LABELS[item.decision]}</span>
                      ) : (
                        <span className="badge badge-warn">未决</span>
                      )}
                    </td>
                    <td>
                      {item.decision ? (
                        <button type="button" className="btn btn-sm" onClick={() => onDetail(item.orderId)}>
                          查看工单
                        </button>
                      ) : (
                        <button type="button" className="btn btn-primary btn-sm" onClick={() => onResolve(item)}>
                          裁决
                        </button>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>

      <section className="card">
        <div className="card-head">
          <h2>
            <ClipboardList size={18} aria-hidden="true" /> 全部工单（{orders.length}）
          </h2>
        </div>
        <div className="form-grid" style={{ gridTemplateColumns: 'repeat(auto-fit, minmax(160px, 1fr))' }}>
          <label className="field">
            <span>工单状态</span>
            <select
              value={filters.status}
              onChange={(event) => filters.onStatus(event.target.value as OrderStatus | '')}
            >
              <option value="">全部状态</option>
              {(Object.keys(ORDER_STATUS_LABELS) as OrderStatus[]).map((status) => (
                <option key={status} value={status}>
                  {ORDER_STATUS_LABELS[status]}
                </option>
              ))}
            </select>
          </label>
          <label className="field">
            <span>服务日期</span>
            <input type="date" value={filters.date} onChange={(event) => filters.onDate(event.target.value)} />
          </label>
          <label className="field">
            <span>工单来源</span>
            <select
              value={filters.source}
              onChange={(event) => filters.onSource(event.target.value as VisitSource | '')}
            >
              <option value="">全部来源</option>
              <option value="RESERVATION">{SOURCE_LABELS.RESERVATION}</option>
              <option value="CONTRACT">{SOURCE_LABELS.CONTRACT}</option>
            </select>
          </label>
        </div>
        {loading && <p className="field-hint">加载中…</p>}
        {!loading && orders.length === 0 && <p className="field-hint">没有符合条件的工单。</p>}
        {orders.length > 0 && (
          <div className="table-wrapper">
            <table className="data-table">
              <thead>
                <tr>
                  <th>工单</th>
                  <th>服务日期 / 窗口</th>
                  <th>来源</th>
                  <th>老人 / 劳务</th>
                  <th>状态</th>
                  <th>操作</th>
                </tr>
              </thead>
              <tbody>
                {orders.map((order) => (
                  <tr key={order.orderId}>
                    <td className="mono">{order.orderId}</td>
                    <td>
                      {order.serviceDate} {order.startTime}–{order.endTime}
                    </td>
                    <td>{SOURCE_LABELS[order.sourceType]}</td>
                    <td>
                      {order.elderId} / {order.workerId}
                    </td>
                    <td>
                      <span className={statusBadgeClass(order.status)}>{ORDER_STATUS_LABELS[order.status]}</span>
                    </td>
                    <td>
                      <button type="button" className="btn btn-sm" onClick={() => onDetail(order.orderId)}>
                        详情与事件
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </div>
  );
}

// ------------------------------------------------------------------ 弹窗：服务码

function CodeDialog({ order, onClose }: { order: VisitView; onClose: () => void }) {
  const [pass, setPass] = useState<PassView | null>(null);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const [remain, setRemain] = useState(0);

  const issue = useCallback(async () => {
    setBusy(true);
    setError('');
    try {
      const res = await m3Api.issueCode(order.orderId);
      setPass(res.data);
    } catch (err) {
      setError(describeError(err));
    } finally {
      setBusy(false);
    }
  }, [order.orderId]);

  useEffect(() => {
    void issue();
  }, [issue]);

  useEffect(() => {
    if (!pass) return undefined;
    const tick = () => setRemain(Math.max(0, Math.floor((Date.parse(pass.expiresAt) - Date.now()) / 1000)));
    tick();
    const timer = window.setInterval(tick, 1000);
    return () => window.clearInterval(timer);
  }, [pass]);

  return (
    <ModalDialog open title="上门签到服务码" onClose={onClose}>
      <p className="field-hint">
        请把 6 位服务码当面告知上门劳务人员。服务码 10 分钟内有效且不得晚于服务窗口结束，刷新后旧码立即作废。
      </p>
      {error && (
        <div className="callout" role="alert" style={{ marginBottom: '0.75rem' }}>
          <AlertTriangle size={16} aria-hidden="true" /> {error}
        </div>
      )}
      {pass ? (
        <div style={{ textAlign: 'center', margin: '0.8rem 0' }}>
          <div className="service-code-digits" aria-label={`服务码 ${pass.code}`}>
            {pass.code}
          </div>
          <p style={{ marginTop: '0.6rem', fontWeight: 600 }}>
            {remain > 0 ? `有效至 ${formatClock(pass.expiresAt)}（剩余 ${remain} 秒）` : '服务码已过期，请刷新'}
          </p>
          <p className="field-hint">
            {order.serviceDate} {order.startTime}–{order.endTime} · 工单 {order.orderId}
          </p>
        </div>
      ) : (
        <p className="field-hint">{busy ? '正在签发…' : '尚未获得服务码'}</p>
      )}
      <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
        <button type="button" className="btn btn-primary" onClick={() => void issue()} disabled={busy}>
          <RefreshCw size={16} aria-hidden="true" /> {pass ? '刷新服务码（旧码作废）' : '重新签发'}
        </button>
        <button type="button" className="btn" onClick={onClose}>
          关闭
        </button>
      </div>
    </ModalDialog>
  );
}

// ------------------------------------------------------------------ 弹窗：签到 / 签退

function CheckInDialog({
  order,
  notify,
  onClose,
  onDone,
}: {
  order: VisitView;
  notify: Notify;
  onClose: () => void;
  onDone: () => void;
}) {
  const [code, setCode] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const valid = /^[0-9]{6}$/.test(code);

  const submit = async (event: React.FormEvent) => {
    event.preventDefault();
    if (!valid) return;
    setBusy(true);
    setError('');
    try {
      await m3Api.checkIn(order.orderId, code);
      notify('签到成功，工单进入服务中', 'success');
      onDone();
    } catch (err) {
      setError(describeError(err));
      notify(describeError(err), 'error');
    } finally {
      setBusy(false);
    }
  };

  return (
    <ModalDialog open title="输入服务码签到" onClose={onClose}>
      <p className="field-hint">
        {order.serviceDate} {order.startTime}–{order.endTime} · 请向老人索取当面出示的 6 位服务码。错码累计 5 次当前服务码失效。
      </p>
      <form onSubmit={(event) => void submit(event)}>
        <div className="field">
          <label htmlFor="m3-checkin-code">服务码</label>
          <input
            id="m3-checkin-code"
            className="mono"
            inputMode="numeric"
            autoComplete="one-time-code"
            maxLength={6}
            placeholder="6 位数字"
            value={code}
            onChange={(event) => setCode(event.target.value.replace(/[^0-9]/g, '').slice(0, 6))}
          />
        </div>
        {error && (
          <div className="callout" role="alert" style={{ margin: '0.6rem 0' }}>
            <AlertTriangle size={16} aria-hidden="true" /> {error}
          </div>
        )}
        <div style={{ display: 'flex', gap: 8, marginTop: '0.8rem' }}>
          <button type="submit" className="btn btn-primary" disabled={!valid || busy}>
            <LogIn size={16} aria-hidden="true" /> {busy ? '提交中…' : '确认签到'}
          </button>
          <button type="button" className="btn" onClick={onClose}>
            取消
          </button>
        </div>
      </form>
    </ModalDialog>
  );
}

function CheckOutDialog({
  order,
  notify,
  onClose,
  onDone,
}: {
  order: VisitView;
  notify: Notify;
  onClose: () => void;
  onDone: () => void;
}) {
  const [summary, setSummary] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const ended = Date.now() >= windowEndInstant(order);

  const submit = async (event: React.FormEvent) => {
    event.preventDefault();
    setBusy(true);
    setError('');
    try {
      await m3Api.checkOut(order.orderId, summary.trim());
      notify('签退成功，已生成履约凭证', 'success');
      onDone();
    } catch (err) {
      setError(describeError(err));
      notify(describeError(err), 'error');
    } finally {
      setBusy(false);
    }
  };

  return (
    <ModalDialog open title="填写服务说明并签退" onClose={onClose}>
      <p className="field-hint">
        签退须不早于约定结束时间 {order.endTime}；实际时长由系统按签到与签退时间自动计算，不能手填。晚于计划时间会自动记录为偏差并交由平台核查。
      </p>
      <form onSubmit={(event) => void submit(event)}>
        <div className="field">
          <label htmlFor="m3-checkout-summary">本次完成内容说明</label>
          <textarea
            id="m3-checkout-summary"
            rows={4}
            maxLength={2000}
            placeholder="例如：完成客厅卧室清洁、衣物洗护并归位"
            value={summary}
            onChange={(event) => setSummary(event.target.value)}
          />
        </div>
        {!ended && (
          <div className="callout" style={{ margin: '0.6rem 0' }}>
            <Clock size={16} aria-hidden="true" /> 尚未到达约定结束时间 {order.endTime}，届时才可签退。
          </div>
        )}
        {error && (
          <div className="callout" role="alert" style={{ margin: '0.6rem 0' }}>
            <AlertTriangle size={16} aria-hidden="true" /> {error}
          </div>
        )}
        <div style={{ display: 'flex', gap: 8, marginTop: '0.8rem' }}>
          <button type="submit" className="btn btn-primary" disabled={busy || !summary.trim() || !ended}>
            <LogOut size={16} aria-hidden="true" /> {busy ? '提交中…' : '确认签退'}
          </button>
          <button type="button" className="btn" onClick={onClose}>
            取消
          </button>
        </div>
      </form>
    </ModalDialog>
  );
}

// ------------------------------------------------------------------ 弹窗：确认 / 评价 / 登记异常

function ConfirmDialog({
  order,
  notify,
  onClose,
  onDone,
}: {
  order: VisitView;
  notify: Notify;
  onClose: () => void;
  onDone: () => void;
}) {
  const [record, setRecord] = useState<RecordView | null>(null);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    let cancelled = false;
    void (async () => {
      try {
        const res = await m3Api.getRecord(order.orderId);
        if (!cancelled) setRecord(res.data);
      } catch (err) {
        if (!cancelled) setError(describeError(err));
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [order.orderId]);

  const submit = async () => {
    setBusy(true);
    setError('');
    try {
      await m3Api.confirm(order.orderId);
      notify('已确认完成，可继续评价本次服务', 'success');
      onDone();
    } catch (err) {
      setError(describeError(err));
    } finally {
      setBusy(false);
    }
  };

  return (
    <ModalDialog open title="核对上门凭证并确认完成" onClose={onClose}>
      <p className="field-hint">
        {order.serviceDate} {order.startTime}–{order.endTime} · 劳务 {order.workerId}
      </p>
      {record ? (
        <div className="card" style={{ margin: '0.6rem 0' }}>
          <ul style={{ margin: 0, paddingLeft: '1.1rem', lineHeight: 1.9 }}>
            <li>签到时间：{formatTime(record.checkinAt)}</li>
            <li>签退时间：{formatTime(record.checkoutAt)}</li>
            <li>实际时长：{record.actualMinutes ?? '—'} 分钟</li>
            <li>服务说明：{record.summary ?? '—'}</li>
          </ul>
        </div>
      ) : (
        <p className="field-hint">正在读取凭证…</p>
      )}
      {error && (
        <div className="callout" role="alert" style={{ margin: '0.6rem 0' }}>
          <AlertTriangle size={16} aria-hidden="true" /> {error}
        </div>
      )}
      <div style={{ display: 'flex', gap: 8, marginTop: '0.8rem' }}>
        <button type="button" className="btn btn-primary" onClick={() => void submit()} disabled={busy}>
          <CheckCircle2 size={16} aria-hidden="true" /> {busy ? '提交中…' : '确认完成'}
        </button>
        <button type="button" className="btn" onClick={onClose}>
          取消
        </button>
      </div>
    </ModalDialog>
  );
}

function RatingDialog({
  order,
  notify,
  onClose,
  onDone,
}: {
  order: VisitView;
  notify: Notify;
  onClose: () => void;
  onDone: () => void;
}) {
  const [rating, setRating] = useState(5);
  const [comment, setComment] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  const submit = async (event: React.FormEvent) => {
    event.preventDefault();
    setBusy(true);
    setError('');
    try {
      await m3Api.rate(order.orderId, rating, comment.trim());
      notify('评价已提交，每单仅保留首次评价', 'success');
      onDone();
    } catch (err) {
      setError(describeError(err));
      notify(describeError(err), 'error');
    } finally {
      setBusy(false);
    }
  };

  return (
    <ModalDialog open title="评价本次服务" onClose={onClose}>
      <p className="field-hint">
        {order.serviceDate} 工单 {order.orderId} · 评价提交后不可修改，并计入该劳务的评分均值。
      </p>
      <form onSubmit={(event) => void submit(event)}>
        <div className="field">
          <span>满意度（1–5 星）</span>
          <div role="radiogroup" aria-label="满意度星级" style={{ display: 'flex', gap: 6 }}>
            {[1, 2, 3, 4, 5].map((value) => (
              <button
                key={value}
                type="button"
                role="radio"
                aria-checked={rating === value}
                aria-label={`${value} 星`}
                className={rating >= value ? 'btn btn-primary btn-sm' : 'btn btn-sm'}
                onClick={() => setRating(value)}
              >
                <Star size={15} aria-hidden="true" /> {value}
              </button>
            ))}
          </div>
        </div>
        <div className="field">
          <label htmlFor="m3-rating-comment">评价内容（可选）</label>
          <textarea
            id="m3-rating-comment"
            rows={3}
            maxLength={500}
            value={comment}
            onChange={(event) => setComment(event.target.value)}
            placeholder="可写下本次服务的感受与建议"
          />
        </div>
        {error && (
          <div className="callout" role="alert" style={{ margin: '0.6rem 0' }}>
            <AlertTriangle size={16} aria-hidden="true" /> {error}
          </div>
        )}
        <div style={{ display: 'flex', gap: 8, marginTop: '0.8rem' }}>
          <button type="submit" className="btn btn-primary" disabled={busy}>
            <Star size={16} aria-hidden="true" /> {busy ? '提交中…' : '提交评价'}
          </button>
          <button type="button" className="btn" onClick={onClose}>
            取消
          </button>
        </div>
      </form>
    </ModalDialog>
  );
}

function ReportDialog({
  order,
  notify,
  defaultKind,
  onClose,
  onDone,
}: {
  order: VisitView;
  notify: Notify;
  defaultKind: CaseKind;
  onClose: () => void;
  onDone: () => void;
}) {
  const [kind, setKind] = useState<CaseKind>(defaultKind);
  const [reason, setReason] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  const submit = async (event: React.FormEvent) => {
    event.preventDefault();
    setBusy(true);
    setError('');
    try {
      await m3Api.reportException(order.orderId, kind, reason.trim());
      notify('异常已登记，工单进入异常处理中并交由平台裁决', 'success');
      onDone();
    } catch (err) {
      setError(describeError(err));
      notify(describeError(err), 'error');
    } finally {
      setBusy(false);
    }
  };

  return (
    <ModalDialog open title="登记异常事实" onClose={onClose}>
      <p className="field-hint">
        同一工单同时只能有一条未决异常。登记后工单进入异常处理中，需等待平台裁决（不补造时长）。
      </p>
      <form onSubmit={(event) => void submit(event)}>
        <div className="field">
          <label htmlFor="m3-report-kind">异常类别</label>
          <select id="m3-report-kind" value={kind} onChange={(event) => setKind(event.target.value as CaseKind)}>
            {(Object.keys(CASE_KIND_LABELS) as CaseKind[]).map((value) => (
              <option key={value} value={value}>
                {CASE_KIND_LABELS[value]}
              </option>
            ))}
          </select>
        </div>
        <div className="field">
          <label htmlFor="m3-report-reason">事实说明</label>
          <textarea
            id="m3-report-reason"
            rows={3}
            maxLength={1000}
            value={reason}
            onChange={(event) => setReason(event.target.value)}
            placeholder="请客观描述发生的情况，例如：老人临时外出无法进门 / 厨房台面未清理"
          />
        </div>
        {error && (
          <div className="callout" role="alert" style={{ margin: '0.6rem 0' }}>
            <AlertTriangle size={16} aria-hidden="true" /> {error}
          </div>
        )}
        <div style={{ display: 'flex', gap: 8, marginTop: '0.8rem' }}>
          <button type="submit" className="btn btn-primary" disabled={busy || !reason.trim()}>
            <AlertTriangle size={16} aria-hidden="true" /> {busy ? '提交中…' : '登记异常'}
          </button>
          <button type="button" className="btn" onClick={onClose}>
            取消
          </button>
        </div>
      </form>
    </ModalDialog>
  );
}

// ------------------------------------------------------------------ 弹窗：平台裁决

function ResolveDialog({
  target,
  notify,
  onClose,
  onDone,
}: {
  target: CaseView;
  notify: Notify;
  onClose: () => void;
  onDone: () => void;
}) {
  const [order, setOrder] = useState<VisitView | null>(null);
  const [record, setRecord] = useState<RecordView | null>(null);
  const [decision, setDecision] = useState<ReviewDecision>('TERMINATE');
  const [note, setNote] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    let cancelled = false;
    void (async () => {
      try {
        const [orderRes, recordRes] = await Promise.all([
          m3Api.getOrder(target.orderId),
          m3Api.getRecord(target.orderId),
        ]);
        if (!cancelled) {
          setOrder(orderRes.data);
          setRecord(recordRes.data);
          const complete =
            Boolean(recordRes.data.checkinAt) &&
            Boolean(recordRes.data.checkoutAt) &&
            recordRes.data.actualMinutes !== undefined &&
            Boolean(recordRes.data.summary && recordRes.data.summary.trim());
          setDecision(complete ? 'TO_CONFIRM' : 'TERMINATE');
        }
      } catch (err) {
        if (!cancelled) setError(describeError(err));
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [target.orderId]);

  const complete =
    Boolean(record?.checkinAt) &&
    Boolean(record?.checkoutAt) &&
    record?.actualMinutes !== undefined &&
    Boolean(record?.summary && record.summary.trim());

  const submit = async (event: React.FormEvent) => {
    event.preventDefault();
    setBusy(true);
    setError('');
    try {
      await m3Api.resolveException(target.caseId, decision, note.trim());
      notify(
        decision === 'TO_CONFIRM' ? '已裁决：退回待老人确认' : '已裁决：终止工单（不补造时长）',
        'success'
      );
      onDone();
    } catch (err) {
      setError(describeError(err));
      notify(describeError(err), 'error');
    } finally {
      setBusy(false);
    }
  };

  return (
    <ModalDialog open title="异常裁决" onClose={onClose}>
      <div className="card" style={{ marginBottom: '0.8rem' }}>
        <p style={{ margin: '0 0 0.4rem' }}>
          <strong>{CASE_KIND_LABELS[target.kind]}</strong> · 工单 <span className="mono">{target.orderId}</span>
        </p>
        <p className="field-hint" style={{ margin: '0 0 0.4rem' }}>
          登记人 {target.reportedBy} · {formatTime(target.createdAt)}
        </p>
        <p style={{ margin: 0 }}>事实说明：{target.reason}</p>
      </div>
      <p className="field-hint">
        凭证核对：
        {order && record ? (
          <>
            签到 {formatTime(record.checkinAt)} / 签退 {formatTime(record.checkoutAt)} / 实耗{' '}
            {record.actualMinutes ?? '—'} 分钟 / 说明「{record.summary ?? '无'}」
          </>
        ) : (
          '读取中…'
        )}
      </p>
      <p className="field-hint">
        {complete
          ? '签到签退与说明完整：可选择退回待确认（由老人最终确认）或终止。'
          : '缺少有效签退或说明：凭证不完整，只能终止，不得补造服务时长。'}
      </p>
      <form onSubmit={(event) => void submit(event)}>
        <div className="field">
          <span>裁决结论</span>
          <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
            <button
              type="button"
              className={decision === 'TO_CONFIRM' ? 'btn btn-primary btn-sm' : 'btn btn-sm'}
              disabled={!complete}
              aria-pressed={decision === 'TO_CONFIRM'}
              onClick={() => setDecision('TO_CONFIRM')}
            >
              {DECISION_LABELS.TO_CONFIRM}
            </button>
            <button
              type="button"
              className={decision === 'TERMINATE' ? 'btn btn-primary btn-sm' : 'btn btn-sm'}
              aria-pressed={decision === 'TERMINATE'}
              onClick={() => setDecision('TERMINATE')}
            >
              {DECISION_LABELS.TERMINATE}
            </button>
          </div>
        </div>
        <div className="field">
          <label htmlFor="m3-resolve-note">裁决说明（必填，写入审计）</label>
          <textarea
            id="m3-resolve-note"
            rows={3}
            maxLength={1000}
            value={note}
            onChange={(event) => setNote(event.target.value)}
            placeholder="例如：签到签退完整，偏差已核实，退回老人确认"
          />
        </div>
        {error && (
          <div className="callout" role="alert" style={{ margin: '0.6rem 0' }}>
            <AlertTriangle size={16} aria-hidden="true" /> {error}
          </div>
        )}
        <div style={{ display: 'flex', gap: 8, marginTop: '0.8rem' }}>
          <button type="submit" className="btn btn-primary" disabled={busy || !note.trim()}>
            <ShieldCheck size={16} aria-hidden="true" /> {busy ? '提交中…' : '确认裁决'}
          </button>
          <button type="button" className="btn" onClick={onClose}>
            取消
          </button>
        </div>
      </form>
    </ModalDialog>
  );
}

// ------------------------------------------------------------------ 弹窗：详情与事件时间线

function DetailDialog({ orderId, onClose }: { orderId: string; onClose: () => void }) {
  const [order, setOrder] = useState<VisitView | null>(null);
  const [record, setRecord] = useState<RecordView | null>(null);
  const [events, setEvents] = useState<AuditView[]>([]);
  const [error, setError] = useState('');

  useEffect(() => {
    let cancelled = false;
    void (async () => {
      try {
        const [orderRes, recordRes, eventsRes] = await Promise.all([
          m3Api.getOrder(orderId),
          m3Api.getRecord(orderId),
          m3Api.getEvents(orderId),
        ]);
        if (!cancelled) {
          setOrder(orderRes.data);
          setRecord(recordRes.data);
          setEvents(eventsRes.data);
        }
      } catch (err) {
        if (!cancelled) setError(describeError(err));
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [orderId]);

  return (
    <ModalDialog open title="工单详情、履约凭证与事件" onClose={onClose}>
      {error && (
        <div className="callout" role="alert" style={{ marginBottom: '0.75rem' }}>
          <AlertTriangle size={16} aria-hidden="true" /> {error}
        </div>
      )}
      {!order && !error && <p className="field-hint">加载中…</p>}
      {order && (
        <>
          <div className="card" style={{ marginBottom: '0.8rem' }}>
            <p className="mono" style={{ margin: '0 0 0.3rem' }}>
              {order.orderId}
            </p>
            <p style={{ margin: '0 0 0.3rem' }}>
              <span className={statusBadgeClass(order.status)}>{ORDER_STATUS_LABELS[order.status]}</span>{' '}
              {SOURCE_LABELS[order.sourceType]}（来源单 {order.sourceId}
              {order.planId ? ` / 计划 ${order.planId}` : ''}）
            </p>
            <p className="field-hint" style={{ margin: '0 0 0.3rem' }}>
              {order.serviceDate} {order.startTime}–{order.endTime} · 老人 {order.elderId} · 劳务 {order.workerId}
            </p>
            <p style={{ margin: 0 }}>服务内容：{itemsSummary(order)}</p>
          </div>
          <div className="card" style={{ marginBottom: '0.8rem' }}>
            <strong>履约凭证</strong>
            {record ? (
              <ul style={{ margin: '0.4rem 0 0', paddingLeft: '1.1rem', lineHeight: 1.9 }}>
                <li>签到：{formatTime(record.checkinAt)}</li>
                <li>签退：{formatTime(record.checkoutAt)}</li>
                <li>实际时长：{record.actualMinutes !== undefined ? `${record.actualMinutes} 分钟` : '—'}</li>
                <li>服务说明：{record.summary ?? '—'}</li>
                <li>老人确认：{formatTime(record.confirmedAt)}</li>
                <li>
                  评价：
                  {record.rating !== undefined ? `★${record.rating}${record.comment ? `（${record.comment}）` : ''}` : '未评价'}
                </li>
              </ul>
            ) : (
              <p className="field-hint">暂无凭证</p>
            )}
          </div>
          <div className="card">
            <strong>状态审计（仅追加）</strong>
            <ol style={{ margin: '0.5rem 0 0', paddingLeft: '1.2rem', lineHeight: 1.9 }}>
              {events.map((event, index) => (
                <li key={`${event.createdAt}-${index}`}>
                  <span className="mono">{formatTime(event.createdAt)}</span>{' '}
                  {event.fromStatus ? `${ORDER_STATUS_LABELS[event.fromStatus]} → ` : '创建 → '}
                  <strong>{ORDER_STATUS_LABELS[event.toStatus]}</strong> · {event.actorId}：{event.reason}
                </li>
              ))}
            </ol>
          </div>
        </>
      )}
    </ModalDialog>
  );
}