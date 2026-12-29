import { useCallback, useEffect, useMemo, useState } from 'react';
import {
  CalendarPlus,
  Clock,
  RefreshCw,
  Trash2,
} from 'lucide-react';
import { ApiClientError, apiRequest, m1Api } from '@/api/client';
import {
  m2Api,
  type M2AssignmentDto,
  type M2AvailabilityDto,
  type M2QuoteDto,
  type M2ReservationDto,
  type M2SettlementDto,
  type M2SlotDto,
} from '@/api/m2Api';
import { ModalDialog } from '@/components/ModalDialog';
import {
  formatCurrency,
  resolveDisplayName,
  shanghaiNowParts,
  timeMinutes,
} from '@/components/portalHelpers';
import { ROLE_PERMISSIONS } from '@/mock/seedData';
import type { ServiceItem, SettlementRecord, ShellRuntimeContext } from '@/types/domain';
import {
  m4Api,
  newRequestId,
  PAYROLL_STATUS_LABELS,
  payrollStatusBadgeClass,
  type PayrollView,
} from '@/views/agreement/m4Api';
import {
  CASE_KIND_LABELS,
  DECISION_LABELS,
  formatTime,
  m3Api,
  type CaseView,
  type RecordView,
  type ReviewDecision,
} from '@/views/fulfillment/m3Api';

function describeErr(err: unknown): string {
  if (err instanceof ApiClientError) {
    return `${err.message}（错误码 ${err.code}${err.traceId ? ` · ${err.traceId}` : ''}）`;
  }
  if (err instanceof Error) return err.message;
  return '请求失败，请稍后重试';
}

/* ==========================================================================
   1. 老人端 · 找服务（组合选项目 + 真实 M2 试算与提交）
   ========================================================================== */
export function ElderServicesView({ ctx }: { ctx: ShellRuntimeContext }) {
  const { db, backend, actions, notify, navigate } = ctx;
  const isLive = backend.mode === 'LIVE_API';
  const todayIso = shanghaiNowParts().isoDate;

  const [category, setCategory] = useState('全部');
  const [selectedMins, setSelectedMins] = useState<Record<string, number>>({});
  const [serviceDate, setServiceDate] = useState(todayIso);
  const [startTime, setStartTime] = useState('13:00');
  const [endTime, setEndTime] = useState('15:00');
  const [note, setNote] = useState('');
  const [quote, setQuote] = useState<M2QuoteDto | null>(null);
  const [quoteBusy, setQuoteBusy] = useState(false);
  const [submitBusy, setSubmitBusy] = useState(false);
  const [errMsg, setErrMsg] = useState('');
  const [requestId, setRequestId] = useState(() => newRequestId());
  const [myReservations, setMyReservations] = useState<M2ReservationDto[]>([]);
  const [listLoading, setListLoading] = useState(isLive);
  const [cancelTarget, setCancelTarget] = useState<M2ReservationDto | null>(null);
  const [cancelReason, setCancelReason] = useState('');
  const [actionBusy, setActionBusy] = useState(false);

  const loadMyReservations = useCallback(async () => {
    if (!isLive) {
      setListLoading(false);
      return;
    }
    setListLoading(true);
    try {
      const res = await m2Api.listReservations({ pageSize: 50 });
      setMyReservations(res.data.items);
    } catch {
      // ignore initial list failure; booking form still usable
    } finally {
      setListLoading(false);
    }
  }, [isLive]);

  useEffect(() => {
    void loadMyReservations();
  }, [loadMyReservations]);

  const handleRetryReservation = async (reservationId: string) => {
    setActionBusy(true);
    try {
      const res = await m2Api.retryReservation(reservationId);
      if (res.data.status === 'MATCHED') {
        notify(`预约 ${reservationId} 重试成功，已指派新工单 ${res.data.orderId ?? ''}。`, 'success');
      } else {
        notify(`预约 ${reservationId} 仍暂无可用人选，可更换时段或取消预约。`, 'info');
      }
      await loadMyReservations();
    } catch (err) {
      notify(`重试失败：${describeErr(err)}`, 'error');
    } finally {
      setActionBusy(false);
    }
  };

  const handleConfirmCancel = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!cancelTarget || !cancelReason.trim()) return;
    setActionBusy(true);
    try {
      await m2Api.cancelReservation(cancelTarget.reservationId, cancelReason.trim());
      notify(`预约 ${cancelTarget.reservationId} 已取消，相关占用已释放。`, 'success');
      setCancelTarget(null);
      setCancelReason('');
      await loadMyReservations();
    } catch (err) {
      notify(`取消失败：${describeErr(err)}`, 'error');
      if (err instanceof ApiClientError && err.httpStatus === 409) {
        await loadMyReservations();
      }
    } finally {
      setActionBusy(false);
    }
  };

  const categories = ['全部', '保洁整理', '衣物洗护', '居家做饭', '日常协助'];
  const activeServices = db.serviceItems.filter(
    (s) => s.isActive && (category === '全部' || s.category === category)
  );

  const chosenItems = useMemo(
    () =>
      Object.entries(selectedMins)
        .filter(([, mins]) => mins > 0)
        .map(([serviceId, minutes]) => {
          const svc = db.serviceItems.find((s) => s.serviceId === serviceId);
          return { serviceId, minutes, svc };
        }),
    [db.serviceItems, selectedMins]
  );

  const totalMinutes = chosenItems.reduce((sum, i) => sum + i.minutes, 0);
  const windowMinutes = Math.max(0, timeMinutes(endTime) - timeMinutes(startTime));
  const estAmount = chosenItems.reduce(
    (sum, i) => sum + ((i.svc?.hourlyRate ?? 0) * i.minutes) / 60,
    0
  );

  const toggleService = (svc: ServiceItem) => {
    setQuote(null);
    setErrMsg('');
    setSelectedMins((prev) => {
      const next = { ...prev };
      if (next[svc.serviceId]) {
        delete next[svc.serviceId];
      } else {
        next[svc.serviceId] = svc.defaultDurationMin;
      }
      return next;
    });
  };

  const handlePreview = async () => {
    setErrMsg('');
    if (chosenItems.length === 0) {
      setErrMsg('请至少选择一项服务。');
      return;
    }
    if (windowMinutes <= 0) {
      setErrMsg('结束时间必须晚于开始时间。');
      return;
    }
    if (totalMinutes > windowMinutes) {
      setErrMsg(
        `所选项目合计需要 ${totalMinutes} 分钟，当前窗口仅 ${windowMinutes} 分钟（差 ${totalMinutes - windowMinutes} 分钟），请调整项目时长或放宽时间段。`
      );
      return;
    }
    if (!isLive) {
      notify('离线模式：请直接提交或在实时联调下查看 M2 精准报价。', 'info');
      return;
    }
    setQuoteBusy(true);
    try {
      const res = await m2Api.previewReservation({
        serviceDate,
        startTime,
        endTime,
        items: chosenItems.map((i) => ({ serviceId: i.serviceId, minutes: i.minutes })),
        note: note.trim() || undefined,
      });
      setQuote(res.data);
      setRequestId(newRequestId());
    } catch (err) {
      setQuote(null);
      setErrMsg(describeErr(err));
    } finally {
      setQuoteBusy(false);
    }
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!isLive) {
      const first = chosenItems[0];
      if (!first) return;
      const res = actions.createReservation({
        serviceId: first.serviceId,
        serviceDate,
        windowStart: startTime,
        windowEnd: endTime,
        requiredMinutes: totalMinutes,
        note,
      });
      notify(res.message, res.ok ? 'success' : 'error');
      return;
    }
    if (!quote) {
      setErrMsg('请先点击「核对费用与可匹配人数」获取最新报价后再提交。');
      return;
    }
    setSubmitBusy(true);
    try {
      const res = await m2Api.createReservation({
        serviceDate,
        startTime,
        endTime,
        items: quote.items,
        note: note.trim() || undefined,
        requestId,
      });
      if (res.data.status === 'NO_CANDIDATE' || !res.data.workerId) {
        notify(
          `预约单 ${res.data.reservationId} 已保留（暂时没有合适的人），未虚报已指派。可更换时间、稍后重试或取消预约。`,
          'error'
        );
        await loadMyReservations();
      } else {
        notify(
          `预约成功！已安排服务人员（工单 ${res.data.orderId ?? ''}，预约号 ${res.data.reservationId}）。`,
          'success'
        );
        setSelectedMins({});
        setQuote(null);
        await loadMyReservations();
        navigate('m1-elder-hall');
      }
    } catch (err) {
      if (err instanceof ApiClientError && err.code === 12006) {
        setQuote(null);
        setRequestId(newRequestId());
        const msg = '服务项目价格或请求参数已变化（12006），请重新点击「核对费用与可匹配人数」确认最新报价后再提交。';
        setErrMsg(msg);
        notify(msg, 'error');
      } else {
        setErrMsg(describeErr(err));
        notify(`提交预约失败：${describeErr(err)}`, 'error');
      }
    } finally {
      setSubmitBusy(false);
    }
  };

  return (
    <div>
      <div className="page-header">
        <div>
          <h1>找服务 · 预约上门</h1>
          <p className="page-subtitle">支持多项服务组合选择，费用与时长随选择实时更新</p>
        </div>
        <button type="button" className="btn" onClick={() => navigate('m4-contract-view')}>
          需要每周固定人员？查看固定合同
        </button>
      </div>

      <div style={{ display: 'grid', gridTemplateColumns: 'minmax(0, 1.45fr) minmax(300px, 1fr)', gap: '1.25rem', alignItems: 'start' }} className="elder-bento-top">
        <section className="card" style={{ marginBottom: 0 }}>
          <div style={{ display: 'flex', flexWrap: 'wrap', gap: '0.45rem', marginBottom: '1rem' }} role="group" aria-label="服务分类筛选">
            {categories.map((cat) => (
              <button
                key={cat}
                type="button"
                className={`btn btn-sm ${category === cat ? 'btn-primary' : ''}`}
                aria-pressed={category === cat}
                onClick={() => setCategory(cat)}
              >
                {cat}
              </button>
            ))}
          </div>

          <div className="grid-2">
            {activeServices.map((svc) => {
              const mins = selectedMins[svc.serviceId] ?? 0;
              const picked = mins > 0;
              return (
                <article
                  key={svc.serviceId}
                  className="card"
                  style={{
                    marginBottom: 0,
                    borderColor: picked ? 'var(--elder-primary)' : undefined,
                    background: picked ? '#f2f9ff' : '#ffffff',
                  }}
                >
                  <div className="card-head" style={{ marginBottom: '0.4rem' }}>
                    <span className="badge badge-brand">{svc.category}</span>
                    <strong className="tabular-nums" style={{ color: 'var(--elder-primary)' }}>
                      ¥{svc.hourlyRate} / 小时
                    </strong>
                  </div>
                  <h2 style={{ margin: '0 0 0.35rem', fontSize: '1.08rem' }}>{svc.name}</h2>
                  <p className="field-hint" style={{ margin: '0 0 0.8rem' }}>{svc.description}</p>
                  <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: '0.5rem', flexWrap: 'wrap' }}>
                    {picked ? (
                      <label style={{ display: 'inline-flex', alignItems: 'center', gap: 6, fontSize: '0.88rem', fontWeight: 700 }}>
                        时长(分)
                        <input
                          type="number"
                          min={1}
                          max={1439}
                          step={1}
                          value={mins}
                          onChange={(e) => {
                            setQuote(null);
                            setSelectedMins((p) => ({ ...p, [svc.serviceId]: Math.max(1, Number(e.target.value)) }));
                          }}
                          style={{ width: 78, minBlockSize: 38, padding: '0.25rem 0.45rem' }}
                        />
                      </label>
                    ) : (
                      <span className="field-hint" style={{ display: 'inline-flex', alignItems: 'center', gap: 4 }}>
                        <Clock size={15} aria-hidden="true" />
                        建议 {svc.defaultDurationMin} 分钟
                      </span>
                    )}
                    <button
                      type="button"
                      className={`btn btn-sm ${picked ? '' : 'btn-primary'}`}
                      onClick={() => toggleService(svc)}
                    >
                      {picked ? '取消选择' : '加入预约'}
                    </button>
                  </div>
                </article>
              );
            })}
          </div>
        </section>

        <aside className="card" style={{ marginBottom: 0, position: 'sticky', top: 86 }}>
          <h2 style={{ margin: '0 0 0.8rem', fontSize: '1.15rem' }}>预约清单与费用核对</h2>
          <form className="form-grid" onSubmit={(e) => void handleSubmit(e)}>
            {chosenItems.length === 0 ? (
              <p className="field-hint" style={{ margin: 0 }}>请先从左侧点选一项或多项服务。</p>
            ) : (
              <ul style={{ margin: 0, paddingLeft: '1.15rem' }}>
                {chosenItems.map((i) => (
                  <li key={i.serviceId}>
                    <strong>{i.svc?.name ?? i.serviceId}</strong> · {i.minutes} 分钟（¥{i.svc?.hourlyRate}/时）
                  </li>
                ))}
              </ul>
            )}

            <div className="field">
              <label htmlFor="find-date">上门日期</label>
              <input
                id="find-date"
                type="date"
                required
                value={serviceDate}
                onChange={(e) => {
                  setQuote(null);
                  setServiceDate(e.target.value);
                }}
              />
            </div>

            <div className="form-row-2">
              <div className="field">
                <label htmlFor="find-start">开始时间</label>
                <input
                  id="find-start"
                  type="time"
                  required
                  value={startTime}
                  onChange={(e) => {
                    setQuote(null);
                    setStartTime(e.target.value);
                  }}
                />
              </div>
              <div className="field">
                <label htmlFor="find-end">结束时间</label>
                <input
                  id="find-end"
                  type="time"
                  required
                  value={endTime}
                  onChange={(e) => {
                    setQuote(null);
                    setEndTime(e.target.value);
                  }}
                />
              </div>
            </div>

            <div className="field">
              <label htmlFor="find-note">补充说明（选填）</label>
              <input
                id="find-note"
                type="text"
                placeholder="如：使用无香清洁剂"
                value={note}
                onChange={(e) => setNote(e.target.value)}
              />
            </div>

            <div className="callout" style={{ marginBottom: 0 }}>
              <div>项目合计：<strong>{totalMinutes} 分钟</strong>（窗口宽度 {windowMinutes} 分钟）</div>
              <div>
                预估费用：<strong className="tabular-nums">{formatCurrency(quote ? quote.amount : estAmount)}</strong>
              </div>
              {quote && (
                <div>
                  后端试算可匹配人数：
                  <strong>{quote.eligibleCount} 人</strong>
                  {quote.eligibleCount === 0 && '（提交后将保留为待匹配状态）'}
                </div>
              )}
            </div>

            {errMsg && (
              <div className="callout danger" role="alert" style={{ marginBottom: 0 }}>
                {errMsg}
              </div>
            )}

            <button
              type="button"
              className="btn btn-full"
              disabled={quoteBusy || chosenItems.length === 0}
              onClick={() => void handlePreview()}
            >
              {quoteBusy ? '试算中...' : '核对费用与可匹配人数'}
            </button>
            <button
              type="submit"
              className="btn btn-primary btn-full"
              disabled={submitBusy || chosenItems.length === 0 || (isLive && !quote)}
            >
              {submitBusy ? '提交预约中...' : '确认提交预约'}
            </button>
          </form>
        </aside>
      </div>

      {isLive && (
        <section className="card" style={{ marginTop: '1.25rem' }}>
          <div className="card-head">
            <h2>我的临时预约记录（{myReservations.length}）</h2>
            <button type="button" className="btn btn-sm" onClick={() => void loadMyReservations()} disabled={listLoading}>
              <RefreshCw size={14} aria-hidden="true" />
              刷新
            </button>
          </div>
          {listLoading ? (
            <p className="field-hint">正在加载预约记录...</p>
          ) : myReservations.length === 0 ? (
            <p className="field-hint">暂无临时预约记录，可从上方选择服务发起预约。</p>
          ) : (
            <div className="table-wrapper">
              <table className="data-table">
                <thead>
                  <tr>
                    <th scope="col">预约号</th>
                    <th scope="col">时间窗口</th>
                    <th scope="col">状态</th>
                    <th scope="col">关联工单</th>
                    <th scope="col">操作</th>
                  </tr>
                </thead>
                <tbody>
                  {myReservations.map((r) => (
                    <tr key={r.reservationId}>
                      <th scope="row" className="mono">{r.reservationId}</th>
                      <td className="mono">{r.serviceDate} {r.startTime}–{r.endTime}</td>
                      <td>
                        <span className={`badge ${r.status === 'NO_CANDIDATE' ? 'badge-warn' : r.status === 'CANCELLED' ? 'badge-neutral' : 'badge-ok'}`}>
                          {r.status === 'NO_CANDIDATE' ? '暂无合适人员' : r.status === 'MATCHED' ? '已指派' : r.status === 'CANCELLED' ? '已取消' : r.status === 'FINISHED' ? '已完结' : r.status}
                        </span>
                      </td>
                      <td>
                        {r.orderId ? (
                          <button
                            type="button"
                            className="btn btn-sm"
                            onClick={() => navigate('m3-fulfillment-view', { orderId: r.orderId! })}
                          >
                            查看工单 {r.orderId}
                          </button>
                        ) : (
                          '—'
                        )}
                      </td>
                      <td style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
                        {r.status === 'NO_CANDIDATE' && (
                          <button
                            type="button"
                            className="btn btn-sm btn-primary"
                            disabled={actionBusy}
                            onClick={() => void handleRetryReservation(r.reservationId)}
                          >
                            重试派单
                          </button>
                        )}
                        {(r.status === 'MATCHED' || r.status === 'NO_CANDIDATE' || r.status === 'PENDING_MATCH') && (
                          <button
                            type="button"
                            className="btn btn-sm btn-danger"
                            disabled={actionBusy}
                            onClick={() => {
                              setCancelTarget(r);
                              setCancelReason('');
                            }}
                          >
                            取消预约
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
      )}

      <ModalDialog
        open={Boolean(cancelTarget)}
        title={`取消预约：${cancelTarget?.reservationId ?? ''}`}
        onClose={() => setCancelTarget(null)}
      >
        {cancelTarget && (
          <form className="form-grid" onSubmit={(e) => void handleConfirmCancel(e)}>
            <div className="callout warn" style={{ marginBottom: 0 }}>
              取消未开工预约将同步撤销关联工单并释放双方时间占用；若劳务已现场签到，系统将拒绝取消并提示转履约异常。
            </div>
            <div className="field">
              <label htmlFor="elder-cancel-reason">取消原因（必填）</label>
              <textarea
                id="elder-cancel-reason"
                rows={2}
                required
                placeholder="如：临时外出调整时间"
                value={cancelReason}
                onChange={(e) => setCancelReason(e.target.value)}
              />
            </div>
            <div style={{ display: 'flex', gap: '0.6rem', justifyContent: 'flex-end' }}>
              <button type="button" className="btn" onClick={() => setCancelTarget(null)}>
                返回
              </button>
              <button type="submit" className="btn btn-danger" disabled={actionBusy}>
                {actionBusy ? '提交中...' : '确认取消预约'}
              </button>
            </div>
          </form>
        )}
      </ModalDialog>
    </div>
  );
}

/* ==========================================================================
   2. 老人端 · 我的费用 / 劳务端 · 我的收入（真实 M1 双轨统一只读账单 GET /api/m1/settlements）
   ========================================================================== */
export function BillingIncomeView({ ctx }: { ctx: ShellRuntimeContext }) {
  const { currentUser, backend, navigate } = ctx;
  const isLive = backend.mode === 'LIVE_API';
  const isWorker = currentUser.role === 'WORKER';

  const [records, setRecords] = useState<SettlementRecord[]>([]);
  const [trackFilter, setTrackFilter] = useState<'ALL' | 'ONCE_ORDER' | 'CONTRACT_PERIOD'>('ALL');
  const [statusFilter, setStatusFilter] = useState<'ALL' | 'RECORDED' | 'ADJUSTED' | 'PENDING'>('ALL');
  const [loading, setLoading] = useState(isLive);
  const [error, setError] = useState('');

  const load = useCallback(async () => {
    if (!isLive) {
      setLoading(false);
      return;
    }
    setLoading(true);
    setError('');
    try {
      const res = await m1Api.fetchUnifiedSettlements({ pageSize: 100 });
      setRecords(res.data.items);
    } catch (err) {
      setError(describeErr(err));
      setRecords([]);
    } finally {
      setLoading(false);
    }
  }, [isLive]);

  useEffect(() => {
    void load();
  }, [load]);

  const confirmedOnce = records
    .filter((r) => r.settlementType === 'ONCE_ORDER' && (r.status === 'RECORDED' || r.status === 'ADJUSTED'))
    .reduce((s, r) => s + Number(r.amount || 0), 0);
  const confirmedContract = records
    .filter((r) => r.settlementType === 'CONTRACT_PERIOD' && (r.status === 'RECORDED' || r.status === 'ADJUSTED'))
    .reduce((s, r) => s + Number(r.amount || 0), 0);
  const confirmedTotal = confirmedOnce + confirmedContract;
  const pendingSum = records
    .filter((r) => r.status === 'PENDING')
    .reduce((s, r) => s + Number(r.amount || 0), 0);

  const visible = records.filter(
    (r) =>
      (trackFilter === 'ALL' || r.settlementType === trackFilter) &&
      (statusFilter === 'ALL' || r.status === statusFilter)
  );

  const statusBadge = (status: SettlementRecord['status']) => {
    if (status === 'RECORDED') return <span className="badge badge-ok">已入账</span>;
    if (status === 'ADJUSTED') return <span className="badge badge-brand">复核入账</span>;
    return <span className="badge badge-warn">待核对（不计实收）</span>;
  };

  return (
    <div>
      <div className="page-header">
        <div>
          <h1>{isWorker ? '我的收入' : '我的费用'}</h1>
          <p className="page-subtitle">
            统一聚合按次预约（M2）与固定合同月薪（M4）双轨只读账单，PENDING 不计入已确认实收
          </p>
        </div>
        <button type="button" className="btn btn-sm" onClick={() => void load()}>
          <RefreshCw size={15} aria-hidden="true" />
          刷新
        </button>
      </div>

      {!isLive && (
        <div className="callout warn" role="note">
          当前处于离线演示模式，连接真实后端后将经 <code className="mono">GET /api/m1/settlements</code> 加载双轨实时账单。
        </div>
      )}

      {error && (
        <div className="callout danger" role="alert">
          双轨账单加载失败（若任一账单轨道不可用将拒绝对账，不虚报为零）：{error}
        </div>
      )}

      <section className="kpi-grid">
        <div className="kpi-card">
          <div className="kpi-label">两轨合计 · 已确认{isWorker ? '收入' : '费用'}</div>
          <div className="kpi-value">{error ? '暂不可用' : formatCurrency(confirmedTotal)}</div>
          <div className="kpi-foot">仅统计已入账 / 复核入账记录</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-label">按次预约 · 已确认</div>
          <div className="kpi-value">{error ? '暂不可用' : formatCurrency(confirmedOnce)}</div>
          <div className="kpi-foot">来源：M2 按次结算（ONCE_ORDER）</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-label">固定合同 · 已确认</div>
          <div className="kpi-value">{error ? '暂不可用' : formatCurrency(confirmedContract)}</div>
          <div className="kpi-foot">来源：M4 周期月薪（CONTRACT_PERIOD）</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-label">待核对金额（不计实收）</div>
          <div className="kpi-value">{error ? '暂不可用' : formatCurrency(pendingSum)}</div>
          <div className="kpi-foot">月末核算或异常复核中保留原额</div>
        </div>
      </section>

      <section className="card">
        <div className="card-head" style={{ flexWrap: 'wrap', gap: 8 }}>
          <h2>双轨账单明细（{visible.length} 条）</h2>
          <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
            <select
              aria-label="按来源轨道筛选"
              value={trackFilter}
              onChange={(e) => setTrackFilter(e.target.value as typeof trackFilter)}
              style={{ minBlockSize: 36, padding: '0.2rem 0.5rem' }}
            >
              <option value="ALL">全部轨道</option>
              <option value="ONCE_ORDER">仅按次预约</option>
              <option value="CONTRACT_PERIOD">仅固定合同</option>
            </select>
            <select
              aria-label="按账单状态筛选"
              value={statusFilter}
              onChange={(e) => setStatusFilter(e.target.value as typeof statusFilter)}
              style={{ minBlockSize: 36, padding: '0.2rem 0.5rem' }}
            >
              <option value="ALL">全部状态</option>
              <option value="RECORDED">已入账</option>
              <option value="ADJUSTED">复核入账</option>
              <option value="PENDING">待核对</option>
            </select>
            <button type="button" className="btn btn-sm" onClick={() => navigate('m4-contract-view', { tab: 'payroll' })}>
              前往合同薪资页
            </button>
          </div>
        </div>
        {loading ? (
          <p className="field-hint">正在加载双轨账单...</p>
        ) : visible.length === 0 ? (
          <p className="field-hint">当前筛选条件下暂无账单记录。</p>
        ) : (
          <div className="table-wrapper">
            <table className="data-table">
              <thead>
                <tr>
                  <th scope="col">账单号</th>
                  <th scope="col">轨道</th>
                  <th scope="col">关联单号</th>
                  <th scope="col">周期说明</th>
                  <th scope="col">金额</th>
                  <th scope="col">状态</th>
                  <th scope="col">跳转</th>
                </tr>
              </thead>
              <tbody>
                {visible.map((r) => (
                  <tr key={`${r.settlementType}-${r.settlementId}`}>
                    <th scope="row" className="mono">{r.settlementId}</th>
                    <td>
                      <span className={`badge ${r.settlementType === 'CONTRACT_PERIOD' ? 'badge-contract' : 'badge-temp'}`}>
                        {r.settlementType === 'CONTRACT_PERIOD' ? '固定合同' : '按次预约'}
                      </span>
                    </td>
                    <td className="mono">{r.refId}</td>
                    <td>{r.periodLabel}</td>
                    <td className="tabular-nums" style={{ fontWeight: 700 }}>{formatCurrency(r.amount)}</td>
                    <td>{statusBadge(r.status)}</td>
                    <td>
                      {r.settlementType === 'ONCE_ORDER' ? (
                        <button
                          type="button"
                          className="btn btn-sm"
                          onClick={() => navigate('m3-fulfillment-view', { orderId: r.refId })}
                        >
                          查看工单
                        </button>
                      ) : (
                        <button
                          type="button"
                          className="btn btn-sm"
                          onClick={() => navigate('m4-contract-view', { tab: 'payroll' })}
                        >
                          合同薪资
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
    </div>
  );
}

/* ==========================================================================
   3. 劳务端 · 工作日历（真实 M2 可用时段发布/撤销 + 锁定占用）
   ========================================================================== */
export function WorkerCalendarView({ ctx }: { ctx: ShellRuntimeContext }) {
  const { backend, notify } = ctx;
  const isLive = backend.mode === 'LIVE_API';
  const todayIso = shanghaiNowParts().isoDate;

  const [availabilities, setAvailabilities] = useState<M2AvailabilityDto[]>([]);
  const [slots, setSlots] = useState<M2SlotDto[]>([]);
  const [loading, setLoading] = useState(isLive);
  const [err, setErr] = useState('');

  const [pubDate, setPubDate] = useState(todayIso);
  const [pubStart, setPubStart] = useState('08:00');
  const [pubEnd, setPubEnd] = useState('18:00');
  const [busy, setBusy] = useState(false);
  const [withdrawTarget, setWithdrawTarget] = useState<M2AvailabilityDto | null>(null);

  const load = useCallback(async () => {
    if (!isLive) {
      setLoading(false);
      return;
    }
    setLoading(true);
    setErr('');
    try {
      const [avRes, slotRes] = await Promise.all([
        m2Api.listAvailability({ pageSize: 100 }),
        m2Api.listSlots({ pageSize: 100 }),
      ]);
      setAvailabilities(avRes.data.items);
      setSlots(slotRes.data.items);
    } catch (e) {
      setErr(describeErr(e));
    } finally {
      setLoading(false);
    }
  }, [isLive]);

  useEffect(() => {
    void load();
  }, [load]);

  const handlePublish = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!isLive) {
      notify('离线模式下不支持写入数据库，请连接后端实测发布可用时段。', 'error');
      return;
    }
    setBusy(true);
    try {
      const res = await m2Api.publishAvailability({
        serviceDate: pubDate,
        startTime: pubStart,
        endTime: pubEnd,
      });
      notify(`已发布可用时段：${res.data.serviceDate} ${res.data.startTime}–${res.data.endTime}`, 'success');
      await load();
    } catch (e) {
      notify(`发布失败：${describeErr(e)}`, 'error');
    } finally {
      setBusy(false);
    }
  };

  const handleWithdraw = async (id: string) => {
    setBusy(true);
    try {
      await m2Api.withdrawAvailability(id);
      notify(`已撤销可用时段 ${id}。`, 'success');
      setWithdrawTarget(null);
      await load();
    } catch (e) {
      notify(`撤销失败（若已被有效任务覆盖将拒绝撤销）：${describeErr(e)}`, 'error');
      if (e instanceof ApiClientError && e.httpStatus === 409) {
        await load();
      }
    } finally {
      setBusy(false);
    }
  };

  return (
    <div>
      <div className="page-header">
        <div>
          <h1>工作日历与可用时段</h1>
          <p className="page-subtitle">发布或撤销可接单时间段，并查看临时派单与固定合同占用</p>
        </div>
        <button type="button" className="btn btn-sm" onClick={() => void load()}>
          <RefreshCw size={15} aria-hidden="true" />
          刷新
        </button>
      </div>

      {err && <div className="callout danger" role="alert">{err}</div>}

      <div className="grid-2">
        <section className="card">
          <div className="card-head">
            <h2>发布可接单时段（M2 实时）</h2>
          </div>
          <form className="form-grid" onSubmit={(e) => void handlePublish(e)}>
            <div className="field">
              <label htmlFor="av-date">日期</label>
              <input id="av-date" type="date" required value={pubDate} onChange={(e) => setPubDate(e.target.value)} />
            </div>
            <div className="form-row-2">
              <div className="field">
                <label htmlFor="av-start">开始时间</label>
                <input id="av-start" type="time" required value={pubStart} onChange={(e) => setPubStart(e.target.value)} />
              </div>
              <div className="field">
                <label htmlFor="av-end">结束时间</label>
                <input id="av-end" type="time" required value={pubEnd} onChange={(e) => setPubEnd(e.target.value)} />
              </div>
            </div>
            <button type="submit" className="worker-btn-primary btn-full" disabled={busy}>
              <CalendarPlus size={18} aria-hidden="true" />
              {busy ? '提交中...' : '发布可用时段'}
            </button>
          </form>
        </section>

        <section className="card">
          <div className="card-head">
            <h2>已发布的可用时段（{availabilities.length}）</h2>
          </div>
          {loading ? (
            <p className="field-hint">加载中...</p>
          ) : availabilities.length === 0 ? (
            <p className="field-hint">暂无已发布可用时段。</p>
          ) : (
            <div className="table-wrapper">
              <table className="data-table">
                <thead>
                  <tr>
                    <th scope="col">日期</th>
                    <th scope="col">时段</th>
                    <th scope="col">操作</th>
                  </tr>
                </thead>
                <tbody>
                  {availabilities.map((a) => (
                    <tr key={a.availabilityId}>
                      <td className="mono">{a.serviceDate}</td>
                      <td className="mono">{a.startTime}–{a.endTime}</td>
                      <td>
                        <button
                          type="button"
                          className="btn btn-sm btn-danger"
                          disabled={busy}
                          onClick={() => setWithdrawTarget(a)}
                        >
                          <Trash2 size={14} aria-hidden="true" />
                          撤销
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

      <section className="card">
        <div className="card-head">
          <h2>已锁定任务占用窗口（{slots.length}）</h2>
        </div>
        <p className="field-hint" style={{ marginTop: 0 }}>
          说明：发布可用时段即表示同意系统在该时间窗口内自动匹配临时预约；已存在有效占用的时段禁止撤销。
        </p>
        {slots.length === 0 ? (
          <p className="field-hint">当前暂无已锁定时间占用。</p>
        ) : (
          <div className="table-wrapper">
            <table className="data-table">
              <thead>
                <tr>
                  <th scope="col">日期</th>
                  <th scope="col">时间窗口</th>
                  <th scope="col">来源类型</th>
                  <th scope="col">状态</th>
                </tr>
              </thead>
              <tbody>
                {slots.map((s, i) => (
                  <tr key={`${s.serviceDate}-${s.startTime}-${i}`}>
                    <td className="mono">{s.serviceDate}</td>
                    <td className="mono">{s.startTime}–{s.endTime}</td>
                    <td>
                      <span className={`badge ${s.sourceType === 'CONTRACT' ? 'badge-contract' : 'badge-temp'}`}>
                        {s.sourceType === 'CONTRACT' ? '固定合同' : '临时派单'}
                      </span>
                    </td>
                    <td>{s.status}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>

      <ModalDialog
        open={Boolean(withdrawTarget)}
        title="确认撤销可用时段"
        onClose={() => setWithdrawTarget(null)}
      >
        {withdrawTarget && (
          <div className="form-grid">
            <p style={{ margin: 0 }}>
              确认撤销 <strong className="mono">{withdrawTarget.serviceDate} {withdrawTarget.startTime}–{withdrawTarget.endTime}</strong>（{withdrawTarget.availabilityId}）？若该时段已被有效工单占用，后端将拒绝撤销（12003）。
            </p>
            <div style={{ display: 'flex', gap: '0.6rem', justifyContent: 'flex-end' }}>
              <button type="button" className="btn" onClick={() => setWithdrawTarget(null)}>
                取消
              </button>
              <button
                type="button"
                className="btn btn-danger"
                disabled={busy}
                onClick={() => void handleWithdraw(withdrawTarget.availabilityId)}
              >
                {busy ? '撤销中...' : '确认撤销'}
              </button>
            </div>
          </div>
        )}
      </ModalDialog>
    </div>
  );
}

/* ==========================================================================
   4. 个人中心（老人 / 劳务 / 管理通用，资料维护 + 劳务技能维护 + 辅助显示设置）
   ========================================================================== */
export function ProfileSettingsView({ ctx }: { ctx: ShellRuntimeContext }) {
  const { currentUser, db, backend, actions, notify, a11yMode, setA11yMode } = ctx;
  const isLive = backend.mode === 'LIVE_API';

  const [age, setAge] = useState(currentUser.age ?? 70);
  const [address, setAddress] = useState(currentUser.address ?? '');
  const [emergencyNote, setEmergencyNote] = useState(currentUser.emergencyNote ?? '');
  const [availableSummary, setAvailableSummary] = useState(currentUser.availableSummary ?? '');
  const [saving, setSaving] = useState(false);

  const [skillIds, setSkillIds] = useState<string[]>(currentUser.skills ?? []);
  const [skillsLoading, setSkillsLoading] = useState(isLive && currentUser.role === 'WORKER');
  const [skillsSaving, setSkillsSaving] = useState(false);
  const [confirmClearSkills, setConfirmClearSkills] = useState(false);

  useEffect(() => {
    setAge(currentUser.age ?? 70);
    setAddress(currentUser.address ?? '');
    setEmergencyNote(currentUser.emergencyNote ?? '');
    setAvailableSummary(currentUser.availableSummary ?? '');
  }, [currentUser.age, currentUser.address, currentUser.emergencyNote, currentUser.availableSummary]);

  useEffect(() => {
    if (!isLive || currentUser.role !== 'WORKER') return;
    let cancelled = false;
    setSkillsLoading(true);
    m1Api
      .fetchWorkerSkills(currentUser.userId)
      .then((res) => {
        if (!cancelled) setSkillIds(res.data.serviceIds);
      })
      .catch(() => {
        if (!cancelled) setSkillIds(currentUser.skills ?? []);
      })
      .finally(() => {
        if (!cancelled) setSkillsLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [currentUser.role, currentUser.skills, currentUser.userId, isLive]);

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!isLive) {
      notify('离线模式下仅演示资料表单，连接后端后可持久化保存。', 'info');
      return;
    }
    setSaving(true);
    try {
      const body =
        currentUser.role === 'ELDER'
          ? { age, address: address.trim(), emergencyNote: emergencyNote.trim() }
          : { availableSummary: availableSummary.trim() };
      await apiRequest('/api/m1/users/me/profile', { method: 'PUT', body });
      await actions.refreshFromBackend();
      notify('个人资料已保存并同步至数据库。', 'success');
    } catch (err) {
      notify(`保存失败：${describeErr(err)}`, 'error');
    } finally {
      setSaving(false);
    }
  };

  const toggleSkill = (serviceId: string) => {
    setSkillIds((prev) =>
      prev.includes(serviceId) ? prev.filter((id) => id !== serviceId) : [...prev, serviceId]
    );
  };

  const commitSkills = async () => {
    if (!isLive) {
      notify('离线模式下不支持写入数据库，请连接后端后维护个人技能。', 'info');
      return;
    }
    setSkillsSaving(true);
    try {
      const res = await m1Api.replaceWorkerSkills(currentUser.userId, skillIds);
      setSkillIds(res.data.serviceIds);
      setConfirmClearSkills(false);
      await actions.refreshFromBackend();
      notify(`个人服务技能已更新（共 ${res.data.serviceIds.length} 项）。`, 'success');
    } catch (err) {
      notify(`保存技能失败：${describeErr(err)}`, 'error');
    } finally {
      setSkillsSaving(false);
    }
  };

  const handleSaveSkills = () => {
    if (skillIds.length === 0) {
      setConfirmClearSkills(true);
      return;
    }
    void commitSkills();
  };

  return (
    <div>
      <div className="page-header">
        <div>
          <h1>个人中心</h1>
          <p className="page-subtitle">维护基本资料、劳务服务技能、显示与适老化设置</p>
        </div>
        <button
          type="button"
          className="btn btn-sm btn-danger"
          onClick={async () => {
            await actions.logoutSession();
            notify('已退出登录，请在登录面板重新登录。', 'info');
          }}
        >
          退出登录
        </button>
      </div>

      <div className="grid-2">
        <section className="card">
          <div className="card-head">
            <h2>账号与基本资料</h2>
          </div>
          <div className="callout">
            <div><strong>姓名：</strong>{currentUser.name}</div>
            <div><strong>账号 ID：</strong><span className="mono">{currentUser.userId}</span></div>
            <div><strong>角色：</strong>{currentUser.role}</div>
          </div>

          {currentUser.role !== 'ADMIN' && (
            <form className="form-grid" onSubmit={(e) => void handleSave(e)}>
              {currentUser.role === 'ELDER' ? (
                <>
                  <div className="field">
                    <label htmlFor="prof-age">年龄</label>
                    <input id="prof-age" type="number" min={1} max={130} value={age} onChange={(e) => setAge(Number(e.target.value))} />
                  </div>
                  <div className="field">
                    <label htmlFor="prof-addr">上门住址（最多 255 字，仅有效履约关系内按需授权，不在首页公开）</label>
                    <input id="prof-addr" type="text" maxLength={255} value={address} onChange={(e) => setAddress(e.target.value)} />
                  </div>
                  <div className="field">
                    <label htmlFor="prof-note">生活习惯与特别叮嘱</label>
                    <textarea id="prof-note" rows={2} value={emergencyNote} onChange={(e) => setEmergencyNote(e.target.value)} />
                  </div>
                </>
              ) : (
                <div className="field">
                  <label htmlFor="prof-summary">接单时间与特长简介</label>
                  <textarea id="prof-summary" rows={3} value={availableSummary} onChange={(e) => setAvailableSummary(e.target.value)} />
                </div>
              )}
              <button type="submit" className="btn btn-primary" disabled={saving}>
                {saving ? '保存中...' : '保存资料'}
              </button>
            </form>
          )}
        </section>

        <section className="card">
          <div className="card-head">
            <h2>显示与适老化辅助设置</h2>
          </div>
          <p className="field-hint">
            支持标准字号、大字模式与高对比度模式，切换后立即对所有门户页面生效，按钮与金额自动换行避免截断。
          </p>
          <div style={{ display: 'flex', flexWrap: 'wrap', gap: '0.6rem' }}>
            <button
              type="button"
              className={`btn ${a11yMode === 'standard' ? 'btn-primary' : ''}`}
              aria-pressed={a11yMode === 'standard'}
              onClick={() => setA11yMode?.('standard')}
            >
              标准字号
            </button>
            <button
              type="button"
              className={`btn ${a11yMode === 'care-large' ? 'btn-primary' : ''}`}
              aria-pressed={a11yMode === 'care-large'}
              onClick={() => setA11yMode?.('care-large')}
            >
              大字模式
            </button>
            <button
              type="button"
              className={`btn ${a11yMode === 'high-contrast' ? 'btn-primary' : ''}`}
              aria-pressed={a11yMode === 'high-contrast'}
              onClick={() => setA11yMode?.('high-contrast')}
            >
              高对比度模式
            </button>
          </div>
        </section>
      </div>

      {currentUser.role === 'WORKER' && (
        <section className="card" style={{ marginTop: '1rem' }}>
          <div className="card-head">
            <h2>我的服务技能（M1 实时）</h2>
          </div>
          <p className="field-hint">
            勾选您可承接的上架服务项目；提交后整批原子替换（任一无效或下架项目整批不写）。至少保留 1 项技能方可发布可用时段。
          </p>
          {skillsLoading ? (
            <p className="field-hint">正在读取当前技能...</p>
          ) : (
            <>
              <div style={{ display: 'flex', flexWrap: 'wrap', gap: '0.75rem', marginBottom: '1rem' }}>
                {db.serviceItems
                  .filter((s) => s.isActive)
                  .map((s) => {
                    const checked = skillIds.includes(s.serviceId);
                    return (
                      <label
                        key={s.serviceId}
                        style={{
                          display: 'inline-flex',
                          alignItems: 'center',
                          gap: 8,
                          padding: '0.5rem 0.85rem',
                          borderRadius: 10,
                          border: checked ? '1.5px solid var(--worker-primary, #1f7083)' : '1px solid #d7e3ea',
                          background: checked ? '#eff8fb' : '#fff',
                          cursor: 'pointer',
                        }}
                      >
                        <input
                          type="checkbox"
                          checked={checked}
                          onChange={() => toggleSkill(s.serviceId)}
                        />
                        <span>
                          <strong>{s.name}</strong>（{s.serviceId}）
                        </span>
                      </label>
                    );
                  })}
              </div>
              <button
                type="button"
                className="btn btn-primary"
                disabled={skillsSaving}
                onClick={handleSaveSkills}
              >
                {skillsSaving ? '保存中...' : '保存个人技能'}
              </button>
            </>
          )}
        </section>
      )}

      <ModalDialog
        open={confirmClearSkills}
        title="确认清空全部技能？"
        onClose={() => setConfirmClearSkills(false)}
      >
        <div className="form-grid">
          <p style={{ margin: 0 }}>
            清空全部服务技能后，您将无法被系统匹配临时预约，也无法发布新的可用时段。确定清空吗？
          </p>
          <div style={{ display: 'flex', gap: '0.6rem', justifyContent: 'flex-end' }}>
            <button type="button" className="btn" onClick={() => setConfirmClearSkills(false)}>
              取消
            </button>
            <button type="button" className="btn btn-danger" disabled={skillsSaving} onClick={() => void commitSkills()}>
              确认清空
            </button>
          </div>
        </div>
      </ModalDialog>
    </div>
  );
}

/* ==========================================================================
   5. 管理端 · 基础管理（服务目录 CRUD + 账号状态 + RBAC 矩阵）
   ========================================================================== */
export function AdminBaseManageView({ ctx }: { ctx: ShellRuntimeContext }) {
  const { currentUser, db, backend, actions, notify } = ctx;
  const isLive = backend.mode === 'LIVE_API';
  const [name, setName] = useState('');
  const [category, setCategory] = useState<ServiceItem['category']>('保洁整理');
  const [duration, setDuration] = useState(60);
  const [hourlyRate, setHourlyRate] = useState(45);
  const [description, setDescription] = useState('');
  const [busy, setBusy] = useState(false);

  const [editSvc, setEditSvc] = useState<ServiceItem | null>(null);
  const [editName, setEditName] = useState('');
  const [editCat, setEditCat] = useState<ServiceItem['category']>('保洁整理');
  const [editDur, setEditDur] = useState(60);
  const [editRate, setEditRate] = useState(45);
  const [editDesc, setEditDesc] = useState('');
  const [confirmToggle, setConfirmToggle] = useState<
    { kind: 'SERVICE'; id: string; label: string; nextDesc: string } | { kind: 'USER'; id: string; label: string; nextDesc: string } | null
  >(null);

  const handleAddService = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!name.trim() || busy) return;
    setBusy(true);
    try {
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
    } finally {
      setBusy(false);
    }
  };

  const openEditService = (svc: ServiceItem) => {
    setEditSvc(svc);
    setEditName(svc.name);
    setEditCat(svc.category);
    setEditDur(svc.defaultDurationMin);
    setEditRate(svc.hourlyRate);
    setEditDesc(svc.description);
  };

  const handleSaveEditService = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!editSvc || !editName.trim() || busy) return;
    if (!isLive) {
      notify('离线模式下不支持持久化编辑服务目录。', 'info');
      return;
    }
    setBusy(true);
    try {
      await m1Api.updateService(editSvc.serviceId, {
        category: editCat,
        name: editName.trim(),
        defaultDurationMin: editDur,
        hourlyRate: editRate,
        description: editDesc.trim() || '按平台标准规范提供上门生活协助服务。',
      });
      await actions.refreshFromBackend();
      setEditSvc(null);
      notify(`服务项目 ${editSvc.serviceId} 已更新。`, 'success');
    } catch (err) {
      notify(`更新失败：${describeErr(err)}`, 'error');
    } finally {
      setBusy(false);
    }
  };

  const executeToggle = async () => {
    if (!confirmToggle || busy) return;
    setBusy(true);
    try {
      const res =
        confirmToggle.kind === 'SERVICE'
          ? await actions.adminToggleService(confirmToggle.id)
          : await actions.adminToggleUserStatus(confirmToggle.id);
      notify(res.message, res.ok ? 'success' : 'error');
      setConfirmToggle(null);
    } finally {
      setBusy(false);
    }
  };

  return (
    <div>
      <div className="page-header">
        <div>
          <h1>基础管理</h1>
          <p className="page-subtitle">维护服务项目目录、三方账号状态与 RBAC 权限基线，操作前保留既往约定</p>
        </div>
      </div>

      <div className="grid-2">
        <section className="card">
          <div className="card-head">
            <h2>服务项目目录</h2>
          </div>
          <div className="table-wrapper">
            <table className="data-table">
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
                    <td className="mono">{s.defaultDurationMin}m / ¥{s.hourlyRate}</td>
                    <td style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
                      <button
                        type="button"
                        className="btn btn-sm"
                        disabled={busy}
                        onClick={() => openEditService(s)}
                      >
                        编辑
                      </button>
                      <button
                        type="button"
                        className={`btn btn-sm ${s.isActive ? '' : 'btn-primary'}`}
                        disabled={busy}
                        onClick={() =>
                          setConfirmToggle({
                            kind: 'SERVICE',
                            id: s.serviceId,
                            label: `${s.name}（${s.serviceId}）`,
                            nextDesc: s.isActive ? '下架（历史订单保留只读，拒绝新分配）' : '重新上架',
                          })
                        }
                      >
                        {s.isActive ? '已上架（下架）' : '已下架（上架）'}
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>

        <section className="card">
          <div className="card-head">
            <h2>新增服务项目</h2>
          </div>
          <form className="form-grid" onSubmit={(e) => void handleAddService(e)}>
            <div className="form-row-2">
              <div className="field">
                <label htmlFor="svc-name">服务名称</label>
                <input id="svc-name" type="text" required value={name} onChange={(e) => setName(e.target.value)} />
              </div>
              <div className="field">
                <label htmlFor="svc-cat">分类</label>
                <select id="svc-cat" value={category} onChange={(e) => setCategory(e.target.value as ServiceItem['category'])}>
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
                <input id="svc-dur" type="number" min={1} max={1439} required value={duration} onChange={(e) => setDuration(Number(e.target.value))} />
              </div>
              <div className="field">
                <label htmlFor="svc-rate">参考时薪（元/小时）</label>
                <input id="svc-rate" type="number" min={0} step="0.01" required value={hourlyRate} onChange={(e) => setHourlyRate(Number(e.target.value))} />
              </div>
            </div>
            <div className="field">
              <label htmlFor="svc-desc">服务说明</label>
              <textarea id="svc-desc" rows={2} value={description} onChange={(e) => setDescription(e.target.value)} />
            </div>
            <button type="submit" className="btn btn-primary" disabled={busy}>
              {busy ? '提交中...' : '上架至线上服务大厅'}
            </button>
          </form>
        </section>
      </div>

      <section className="card">
        <div className="card-head">
          <h2>三方账号状态管控</h2>
        </div>
        <div className="table-wrapper">
          <table className="data-table">
            <thead>
              <tr>
                <th scope="col">用户 ID</th>
                <th scope="col">姓名 / 角色</th>
                <th scope="col">当前状态与操作</th>
              </tr>
            </thead>
            <tbody>
              {db.users.map((u) => {
                const isSelfActive = u.userId === currentUser.userId && u.status === 'ACTIVE';
                return (
                  <tr key={u.userId}>
                    <th scope="row" className="mono">{u.userId}</th>
                    <td>
                      <strong>{u.name}</strong> <span className="badge badge-neutral">{u.role}</span>
                    </td>
                    <td>
                      <button
                        type="button"
                        className={`btn btn-sm ${u.status === 'ACTIVE' ? '' : 'btn-primary'}`}
                        disabled={busy || isSelfActive}
                        title={isSelfActive ? '禁止管理员暂停本人当前账号（11008）' : undefined}
                        onClick={() =>
                          setConfirmToggle({
                            kind: 'USER',
                            id: u.userId,
                            label: `${u.name}（${u.userId}）`,
                            nextDesc: u.status === 'ACTIVE' ? '暂停（变为只读态，不取消历史工单）' : '恢复 ACTIVE',
                          })
                        }
                      >
                        {isSelfActive ? '本人账号（禁自停）' : u.status === 'ACTIVE' ? 'ACTIVE（暂停）' : 'PAUSED（恢复）'}
                      </button>
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      </section>

      <section className="card">
        <div className="card-head">
          <h2>三方角色权限矩阵</h2>
        </div>
        <div className="table-wrapper">
          <table className="data-table">
            <thead>
              <tr>
                <th scope="col">角色</th>
                <th scope="col">授予权限码</th>
              </tr>
            </thead>
            <tbody>
              {(['ELDER', 'WORKER', 'ADMIN'] as const).map((role) => (
                <tr key={role}>
                  <th scope="row" className="mono">{role}</th>
                  <td className="mono">{ROLE_PERMISSIONS[role].join(', ')}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>

      <ModalDialog open={Boolean(editSvc)} title={`编辑服务项目：${editSvc?.serviceId ?? ''}`} onClose={() => setEditSvc(null)}>
        {editSvc && (
          <form className="form-grid" onSubmit={(e) => void handleSaveEditService(e)}>
            <div className="form-row-2">
              <div className="field">
                <label htmlFor="edit-svc-name">服务名称</label>
                <input id="edit-svc-name" type="text" required value={editName} onChange={(e) => setEditName(e.target.value)} />
              </div>
              <div className="field">
                <label htmlFor="edit-svc-cat">分类</label>
                <select id="edit-svc-cat" value={editCat} onChange={(e) => setEditCat(e.target.value as ServiceItem['category'])}>
                  <option value="保洁整理">保洁整理</option>
                  <option value="衣物洗护">衣物洗护</option>
                  <option value="居家做饭">居家做饭</option>
                  <option value="日常协助">日常协助</option>
                </select>
              </div>
            </div>
            <div className="form-row-2">
              <div className="field">
                <label htmlFor="edit-svc-dur">建议时长（分钟）</label>
                <input id="edit-svc-dur" type="number" min={1} max={1439} required value={editDur} onChange={(e) => setEditDur(Number(e.target.value))} />
              </div>
              <div className="field">
                <label htmlFor="edit-svc-rate">参考时薪（元/小时）</label>
                <input id="edit-svc-rate" type="number" min={0} step="0.01" required value={editRate} onChange={(e) => setEditRate(Number(e.target.value))} />
              </div>
            </div>
            <div className="field">
              <label htmlFor="edit-svc-desc">服务说明</label>
              <textarea id="edit-svc-desc" rows={2} value={editDesc} onChange={(e) => setEditDesc(e.target.value)} />
            </div>
            <button type="submit" className="btn btn-primary btn-full" disabled={busy}>
              {busy ? '保存中...' : '保存修改'}
            </button>
          </form>
        )}
      </ModalDialog>

      <ModalDialog open={Boolean(confirmToggle)} title="二次确认操作" onClose={() => setConfirmToggle(null)}>
        {confirmToggle && (
          <div className="form-grid">
            <p style={{ margin: 0 }}>
              确认将 <strong>{confirmToggle.label}</strong> 切换为：{confirmToggle.nextDesc}？
            </p>
            <div style={{ display: 'flex', gap: '0.6rem', justifyContent: 'flex-end' }}>
              <button type="button" className="btn" onClick={() => setConfirmToggle(null)}>
                取消
              </button>
              <button type="button" className="btn btn-primary" disabled={busy} onClick={() => void executeToggle()}>
                {busy ? '执行中...' : '确认执行'}
              </button>
            </div>
          </div>
        )}
      </ModalDialog>
    </div>
  );
}

/* ==========================================================================
   6. 管理端 · 预约与调度（真实 M2 预约、指派追溯、时间窗口）
   ========================================================================== */
export function AdminDispatchView({ ctx }: { ctx: ShellRuntimeContext }) {
  const { db, backend, navigate } = ctx;
  const isLive = backend.mode === 'LIVE_API';
  const [reservations, setReservations] = useState<M2ReservationDto[]>([]);
  const [slots, setSlots] = useState<M2SlotDto[]>([]);
  const [assignments, setAssignments] = useState<M2AssignmentDto[]>([]);
  const [selectedResId, setSelectedResId] = useState<string | null>(null);
  const [slotOwnerFilter, setSlotOwnerFilter] = useState('');
  const [slotDateFilter, setSlotDateFilter] = useState('');
  const [err, setErr] = useState('');

  const nameMap = useMemo(() => new Map(db.users.map((u) => [u.userId, u.name])), [db.users]);

  const load = useCallback(async () => {
    if (!isLive) return;
    setErr('');
    try {
      const [rRes, sRes] = await Promise.all([
        m2Api.listReservations({ pageSize: 100 }),
        m2Api.listSlots({
          ownerId: slotOwnerFilter || undefined,
          date: slotDateFilter || undefined,
          pageSize: 100,
        }),
      ]);
      setReservations(rRes.data.items);
      setSlots(sRes.data.items);
    } catch (e) {
      setErr(describeErr(e));
    }
  }, [isLive, slotDateFilter, slotOwnerFilter]);

  useEffect(() => {
    void load();
  }, [load]);

  const inspectAssignments = async (reservationId: string) => {
    setSelectedResId(reservationId);
    try {
      const res = await m2Api.listAssignments(reservationId);
      setAssignments(res.data);
    } catch {
      setAssignments([]);
    }
  };

  return (
    <div>
      <div className="page-header">
        <div>
          <h1>预约与调度（M2 实时）</h1>
          <p className="page-subtitle">查看临时预约、无候选状态、指派评分依据与共享时间资源占用</p>
        </div>
        <button type="button" className="btn btn-sm" onClick={() => void load()}>
          <RefreshCw size={15} aria-hidden="true" />
          刷新
        </button>
      </div>

      {err && <div className="callout danger">{err}</div>}

      <section className="card">
        <div className="card-head">
          <h2>预约单列表（{reservations.length}）</h2>
        </div>
        <div className="table-wrapper">
          <table className="data-table">
            <thead>
              <tr>
                <th scope="col">预约号</th>
                <th scope="col">老人</th>
                <th scope="col">时间窗口</th>
                <th scope="col">状态</th>
                <th scope="col">当前指派 / 工单</th>
                <th scope="col">追溯</th>
              </tr>
            </thead>
            <tbody>
              {reservations.map((r) => (
                <tr key={r.reservationId}>
                  <th scope="row" className="mono">{r.reservationId}</th>
                  <td>{resolveDisplayName(r.elderId, nameMap)}</td>
                  <td className="mono">{r.serviceDate} {r.startTime}–{r.endTime}</td>
                  <td>
                    <span className={`badge ${r.status === 'NO_CANDIDATE' ? 'badge-warn' : 'badge-ok'}`}>
                      {r.status === 'NO_CANDIDATE' ? '无候选人员' : r.status}
                    </span>
                  </td>
                  <td>
                    {r.workerId ? (
                      <span style={{ display: 'inline-flex', alignItems: 'center', gap: 6, flexWrap: 'wrap' }}>
                        <span>{resolveDisplayName(r.workerId, nameMap)}</span>
                        {r.orderId && (
                          <button
                            type="button"
                            className="btn btn-sm"
                            onClick={() => navigate('m3-fulfillment-view', { orderId: r.orderId! })}
                          >
                            {r.orderId}
                          </button>
                        )}
                      </span>
                    ) : (
                      '未指派'
                    )}
                  </td>
                  <td>
                    <button type="button" className="btn btn-sm" onClick={() => void inspectAssignments(r.reservationId)}>
                      指派过程
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>

      <section className="card">
        <div className="card-head" style={{ flexWrap: 'wrap', gap: 8 }}>
          <h2>共享时间资源占用（{slots.length}）</h2>
          <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
            <select
              aria-label="按占用主体筛选"
              value={slotOwnerFilter}
              onChange={(e) => setSlotOwnerFilter(e.target.value)}
              style={{ minBlockSize: 36, padding: '0.2rem 0.5rem' }}
            >
              <option value="">全部主体</option>
              {db.users
                .filter((u) => u.role !== 'ADMIN')
                .map((u) => (
                  <option key={u.userId} value={u.userId}>
                    {u.name}（{u.userId}）
                  </option>
                ))}
            </select>
            <input
              aria-label="按日期筛选占用"
              type="date"
              value={slotDateFilter}
              onChange={(e) => setSlotDateFilter(e.target.value)}
              style={{ minBlockSize: 36, padding: '0.2rem 0.5rem' }}
            />
          </div>
        </div>
        <div className="table-wrapper">
          <table className="data-table">
            <thead>
              <tr>
                <th scope="col">主体</th>
                <th scope="col">日期与窗口</th>
                <th scope="col">来源</th>
                <th scope="col">状态</th>
              </tr>
            </thead>
            <tbody>
              {slots.map((s, idx) => (
                <tr key={`${s.ownerId}-${s.serviceDate}-${idx}`}>
                  <td>{resolveDisplayName(s.ownerId, nameMap)}</td>
                  <td className="mono">{s.serviceDate} {s.startTime}–{s.endTime}</td>
                  <td>{s.sourceType === 'CONTRACT' ? '固定合同' : '临时预约'}</td>
                  <td>{s.status}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>

      <ModalDialog
        open={Boolean(selectedResId)}
        title={`预约 ${selectedResId ?? ''} 指派与退单追溯`}
        onClose={() => setSelectedResId(null)}
      >
        {assignments.length === 0 ? (
          <p className="field-hint">暂无已留存指派记录（例如处于无候选状态）。</p>
        ) : (
          <div className="table-wrapper">
            <table className="data-table">
              <thead>
                <tr>
                  <th scope="col">指派号</th>
                  <th scope="col">劳务</th>
                  <th scope="col">分值</th>
                  <th scope="col">状态</th>
                  <th scope="col">说明</th>
                </tr>
              </thead>
              <tbody>
                {assignments.map((a) => (
                  <tr key={a.assignmentId}>
                    <td className="mono">{a.assignmentId}</td>
                    <td>{resolveDisplayName(a.workerId, nameMap)}</td>
                    <td className="tabular-nums">{a.score ?? '—'}</td>
                    <td>{a.status}</td>
                    <td>{a.endReason ?? '—'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </ModalDialog>
    </div>
  );
}

/* ==========================================================================
   7. 管理端 · 异常处理（真实 M3 异常裁决，不代替签到或确认）
   ========================================================================== */
export function AdminExceptionsView({ ctx }: { ctx: ShellRuntimeContext }) {
  const { backend, notify, navigate } = ctx;
  const isLive = backend.mode === 'LIVE_API';
  const [cases, setCases] = useState<CaseView[]>([]);
  const [err, setErr] = useState('');
  const [target, setTarget] = useState<CaseView | null>(null);
  const [targetRecord, setTargetRecord] = useState<RecordView | null>(null);
  const [recordLoading, setRecordLoading] = useState(false);
  const [decision, setDecision] = useState<ReviewDecision>('TO_CONFIRM');
  const [note, setNote] = useState('');
  const [busy, setBusy] = useState(false);

  const canReturnToConfirm = Boolean(
    targetRecord?.checkinAt &&
      targetRecord?.checkoutAt &&
      targetRecord?.actualMinutes !== undefined &&
      targetRecord?.summary &&
      targetRecord.summary.trim().length > 0
  );

  const openResolveModal = async (c: CaseView) => {
    setTarget(c);
    setTargetRecord(null);
    setNote('');
    setRecordLoading(true);
    try {
      const rec = await m3Api.getRecord(c.orderId);
      setTargetRecord(rec.data);
      const valid = Boolean(
        rec.data.checkinAt &&
          rec.data.checkoutAt &&
          rec.data.actualMinutes !== undefined &&
          rec.data.summary?.trim()
      );
      setDecision(valid ? 'TO_CONFIRM' : 'TERMINATE');
    } catch {
      setDecision('TERMINATE');
    } finally {
      setRecordLoading(false);
    }
  };

  const load = useCallback(async () => {
    if (!isLive) return;
    setErr('');
    try {
      const res = await m3Api.listExceptions({ pageSize: 100 });
      setCases(res.data.items);
    } catch (e) {
      setErr(describeErr(e));
    }
  }, [isLive]);

  useEffect(() => {
    void load();
  }, [load]);

  const handleResolve = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!target || !note.trim()) return;
    setBusy(true);
    try {
      await m3Api.resolveException(target.caseId, decision, note.trim());
      notify(`异常 ${target.caseId} 已裁决为「${DECISION_LABELS[decision]}」。`, 'success');
      setTarget(null);
      setNote('');
      await load();
    } catch (e) {
      notify(`裁决失败：${describeErr(e)}`, 'error');
      if (e instanceof ApiClientError && e.httpStatus === 409) {
        await load();
      }
    } finally {
      setBusy(false);
    }
  };

  return (
    <div>
      <div className="page-header">
        <div>
          <h1>异常处理与裁决</h1>
          <p className="page-subtitle">管理员对照约定与履约事实裁决退回待确认或终止，绝不补造签到或代替双方确认</p>
        </div>
        <button type="button" className="btn btn-sm" onClick={() => navigate('m3-fulfillment-view')}>
          前往完整工单监管
        </button>
      </div>

      {err && <div className="callout danger">{err}</div>}

      <section className="card">
        <div className="table-wrapper">
          <table className="data-table">
            <thead>
              <tr>
                <th scope="col">案件号</th>
                <th scope="col">工单号</th>
                <th scope="col">类型</th>
                <th scope="col">反馈说明</th>
                <th scope="col">提交时间</th>
                <th scope="col">裁决状态</th>
                <th scope="col">操作</th>
              </tr>
            </thead>
            <tbody>
              {cases.length === 0 ? (
                <tr>
                  <td colSpan={7} style={{ textAlign: 'center', color: 'var(--ink-muted)' }}>
                    当前暂无履约异常案件。
                  </td>
                </tr>
              ) : (
                cases.map((c) => (
                  <tr key={c.caseId}>
                    <th scope="row" className="mono">{c.caseId}</th>
                    <td className="mono">
                      <button
                        type="button"
                        className="btn btn-sm"
                        onClick={() => navigate('m3-fulfillment-view', { orderId: c.orderId })}
                      >
                        {c.orderId}
                      </button>
                    </td>
                    <td>{CASE_KIND_LABELS[c.kind] ?? c.kind}</td>
                    <td>{c.reason}</td>
                    <td className="tabular-nums">{formatTime(c.createdAt)}</td>
                    <td>
                      {c.decision ? (
                        <span className="badge badge-ok">{DECISION_LABELS[c.decision]}</span>
                      ) : (
                        <span className="badge badge-warn">待裁决</span>
                      )}
                    </td>
                    <td>
                      {!c.decision ? (
                        <button
                          type="button"
                          className="btn btn-sm btn-primary"
                          onClick={() => void openResolveModal(c)}
                        >
                          裁决
                        </button>
                      ) : (
                        <span className="field-hint">{c.reviewNote ?? '已处理'}</span>
                      )}
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </section>

      <ModalDialog open={Boolean(target)} title={`异常裁决：${target?.caseId ?? ''}`} onClose={() => setTarget(null)}>
        {target && (
          <form className="form-grid" onSubmit={(e) => void handleResolve(e)}>
            <div className="callout" style={{ marginBottom: 0 }}>
              <div><strong>关联工单：</strong><span className="mono">{target.orderId}</span></div>
              <div><strong>反馈说明：</strong>{target.reason}</div>
              {recordLoading ? (
                <div className="field-hint">正在核验原始签到/签退凭证...</div>
              ) : (
                <>
                  <div><strong>签到时间：</strong>{targetRecord?.checkinAt ? formatTime(targetRecord.checkinAt) : '无'}</div>
                  <div><strong>签退时间：</strong>{targetRecord?.checkoutAt ? formatTime(targetRecord.checkoutAt) : '无'}</div>
                  <div><strong>服务说明：</strong>{targetRecord?.summary || '无'}</div>
                </>
              )}
            </div>
            {!recordLoading && !canReturnToConfirm && (
              <div className="callout warn" style={{ marginBottom: 0 }}>
                缺少完整原始签到/签退凭证，依法不可「退回待确认」，仅允许终止工单。
              </div>
            )}
            <div className="field">
              <label htmlFor="exc-decision">裁决结论</label>
              <select
                id="exc-decision"
                value={decision}
                onChange={(e) => setDecision(e.target.value as ReviewDecision)}
              >
                <option value="TO_CONFIRM" disabled={!canReturnToConfirm}>
                  退回待确认（须具备有效凭证）
                </option>
                <option value="TERMINATE">终止工单</option>
              </select>
            </div>
            <div className="field">
              <label htmlFor="m3-resolve-note">裁决理由（必填，写入审计）</label>
              <textarea id="m3-resolve-note" rows={3} required value={note} onChange={(e) => setNote(e.target.value)} />
            </div>
            <button type="submit" className="btn btn-primary btn-full" disabled={busy}>
              {busy ? '提交中...' : '确认裁决'}
            </button>
          </form>
        )}
      </ModalDialog>
    </div>
  );
}

/* ==========================================================================
   8. 管理端 · 费用结算（真实 M2 按次待核复核 + M4 合同月薪总览）
   ========================================================================== */
export function AdminSettlementsView({ ctx }: { ctx: ShellRuntimeContext }) {
  const { backend, notify, navigate } = ctx;
  const isLive = backend.mode === 'LIVE_API';

  const [m2Bills, setM2Bills] = useState<M2SettlementDto[]>([]);
  const [m4Bills, setM4Bills] = useState<PayrollView[]>([]);
  const [err, setErr] = useState('');
  const [reviewM2, setReviewM2] = useState<M2SettlementDto | null>(null);
  const [reviewM2Record, setReviewM2Record] = useState<RecordView | null>(null);
  const [m2Amount, setM2Amount] = useState('');
  const [m2Reason, setM2Reason] = useState('');
  const [busy, setBusy] = useState(false);

  const openM2Review = async (b: M2SettlementDto) => {
    setReviewM2(b);
    setReviewM2Record(null);
    setM2Amount(String(b.amount));
    setM2Reason('');
    try {
      const rec = await m3Api.getRecord(b.orderId);
      setReviewM2Record(rec.data);
    } catch {
      setReviewM2Record(null);
    }
  };

  const load = useCallback(async () => {
    if (!isLive) return;
    setErr('');
    try {
      const [r2, r4] = await Promise.all([
        m2Api.listPendingSettlements({ pageSize: 100 }),
        m4Api.listSettlements({ pageSize: 100 }),
      ]);
      setM2Bills(r2.data.items);
      setM4Bills(r4.data.items);
    } catch (e) {
      setErr(describeErr(e));
    }
  }, [isLive]);

  useEffect(() => {
    void load();
  }, [load]);

  const submitM2Review = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!reviewM2 || !m2Reason.trim()) return;
    setBusy(true);
    try {
      await m2Api.reviewSettlement(reviewM2.settlementId, Number(m2Amount), m2Reason.trim());
      notify(`按次账单 ${reviewM2.settlementId} 复核完成。`, 'success');
      setReviewM2(null);
      await load();
    } catch (e) {
      notify(`复核失败：${describeErr(e)}`, 'error');
      if (e instanceof ApiClientError && e.httpStatus === 409) {
        await load();
      }
    } finally {
      setBusy(false);
    }
  };

  return (
    <div>
      <div className="page-header">
        <div>
          <h1>费用结算与复核</h1>
          <p className="page-subtitle">分列按次待核账单（M2）与固定合同月薪（M4），只允许一次有据复核</p>
        </div>
        <button type="button" className="btn btn-sm" onClick={() => navigate('m4-contract-view', { tab: 'payroll' })}>
          前往合同月末核算与复核
        </button>
      </div>

      {err && <div className="callout danger">{err}</div>}

      <section className="card">
        <div className="card-head">
          <h2>按次费用待复核（M2 · {m2Bills.length} 条）</h2>
        </div>
        {m2Bills.length === 0 ? (
          <p className="field-hint">当前暂无待复核的按次费用账单。</p>
        ) : (
          <div className="table-wrapper">
            <table className="data-table">
              <thead>
                <tr>
                  <th scope="col">账单号</th>
                  <th scope="col">工单号</th>
                  <th scope="col">原额</th>
                  <th scope="col">状态</th>
                  <th scope="col">操作</th>
                </tr>
              </thead>
              <tbody>
                {m2Bills.map((b) => (
                  <tr key={b.settlementId}>
                    <th scope="row" className="mono">{b.settlementId}</th>
                    <td className="mono">{b.orderId}</td>
                    <td className="tabular-nums">{formatCurrency(b.amount)}</td>
                    <td><span className="badge badge-warn">{b.status}</span></td>
                    <td>
                      <button
                        type="button"
                        className="btn btn-sm btn-primary"
                        onClick={() => void openM2Review(b)}
                      >
                        去复核
                      </button>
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
          <h2>固定合同月薪账单（M4 · {m4Bills.length} 条）</h2>
        </div>
        <div className="table-wrapper">
          <table className="data-table">
            <thead>
              <tr>
                <th scope="col">账单号</th>
                <th scope="col">合同号</th>
                <th scope="col">周期</th>
                <th scope="col">基数 / 当前额</th>
                <th scope="col">状态</th>
                <th scope="col">操作</th>
              </tr>
            </thead>
            <tbody>
              {m4Bills.map((p) => (
                <tr key={p.bill.settlementId}>
                  <th scope="row" className="mono">{p.bill.settlementId}</th>
                  <td className="mono">{p.bill.refId}</td>
                  <td>{p.bill.periodLabel}</td>
                  <td className="tabular-nums">
                    {formatCurrency(p.baseAmount)} / <strong>{formatCurrency(p.bill.amount)}</strong>
                  </td>
                  <td>
                    <span className={payrollStatusBadgeClass(p.bill.status)}>
                      {PAYROLL_STATUS_LABELS[p.bill.status]}
                    </span>
                  </td>
                  <td>
                    <button type="button" className="btn btn-sm" onClick={() => navigate('m4-contract-view', { tab: 'payroll' })}>
                      前往合同薪资页复核
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>

      <ModalDialog open={Boolean(reviewM2)} title={`复核按次账单 ${reviewM2?.settlementId ?? ''}`} onClose={() => setReviewM2(null)}>
        {reviewM2 && (
          <form className="form-grid" onSubmit={(e) => void submitM2Review(e)}>
            <div className="callout" style={{ marginBottom: 0 }}>
              <div><strong>关联工单：</strong><span className="mono">{reviewM2.orderId}</span></div>
              <div><strong>原金额：</strong>{formatCurrency(reviewM2.amount)}</div>
              <div><strong>调整差额：</strong>{formatCurrency(Number(m2Amount || 0) - reviewM2.amount)}</div>
              {reviewM2Record && (
                <div>
                  <strong>关联履约凭证：</strong>
                  实耗 {reviewM2Record.actualMinutes ?? '—'} 分 · 说明：{reviewM2Record.summary || '无'}
                </div>
              )}
            </div>
            <div className="field">
              <label htmlFor="m2-rev-amt">最终入账金额（元）</label>
              <input id="m2-rev-amt" type="number" step="0.01" min={0} required value={m2Amount} onChange={(e) => setM2Amount(e.target.value)} />
            </div>
            <div className="field">
              <label htmlFor="m2-rev-reason">复核理由（必填）</label>
              <textarea id="m2-rev-reason" rows={2} required value={m2Reason} onChange={(e) => setM2Reason(e.target.value)} />
            </div>
            <button type="submit" className="btn btn-primary btn-full" disabled={busy}>
              {busy ? '提交中...' : '提交复核'}
            </button>
          </form>
        )}
      </ModalDialog>
    </div>
  );
}
