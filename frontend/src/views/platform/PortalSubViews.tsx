import { useCallback, useEffect, useMemo, useState } from 'react';
import {
  CalendarPlus,
  Clock,
  RefreshCw,
  Trash2,
} from 'lucide-react';
import { ApiClientError, apiRequest } from '@/api/client';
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
import type { ServiceItem, ShellRuntimeContext } from '@/types/domain';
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
          `预约单 ${res.data.reservationId} 已保留（暂时没有合适的人），未虚报已指派。可更换时间或稍后重试。`,
          'error'
        );
      } else {
        notify(
          `预约成功！已安排服务人员（工单 ${res.data.orderId ?? ''}，预约号 ${res.data.reservationId}）。`,
          'success'
        );
        setSelectedMins({});
        setQuote(null);
        navigate('m1-elder-hall');
      }
    } catch (err) {
      setErrMsg(describeErr(err));
      notify(`提交预约失败：${describeErr(err)}`, 'error');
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
                          min={30}
                          max={240}
                          step={15}
                          value={mins}
                          onChange={(e) => {
                            setQuote(null);
                            setSelectedMins((p) => ({ ...p, [svc.serviceId]: Math.max(15, Number(e.target.value)) }));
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
    </div>
  );
}

/* ==========================================================================
   2. 老人端 · 我的费用 / 劳务端 · 我的收入（真实 M4 + 诚实标明 M2 接口缺口）
   ========================================================================== */
export function BillingIncomeView({ ctx }: { ctx: ShellRuntimeContext }) {
  const { currentUser, backend, navigate } = ctx;
  const isLive = backend.mode === 'LIVE_API';
  const isWorker = currentUser.role === 'WORKER';

  const [payrolls, setPayrolls] = useState<PayrollView[]>([]);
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
      const res = await m4Api.listSettlements({ pageSize: 50 });
      setPayrolls(res.data.items);
    } catch (err) {
      setError(describeErr(err));
    } finally {
      setLoading(false);
    }
  }, [isLive]);

  useEffect(() => {
    void load();
  }, [load]);

  const confirmedSum = payrolls
    .filter((p) => p.bill.status === 'RECORDED' || p.bill.status === 'ADJUSTED')
    .reduce((s, p) => s + Number(p.bill.amount || 0), 0);
  const pendingSum = payrolls
    .filter((p) => p.bill.status === 'PENDING')
    .reduce((s, p) => s + Number(p.bill.amount || 0), 0);

  return (
    <div>
      <div className="page-header">
        <div>
          <h1>{isWorker ? '我的收入' : '我的费用'}</h1>
          <p className="page-subtitle">
            清楚区分固定合同周期账单与按次预约费用，绝不把缺失账目显示为零
          </p>
        </div>
        <button type="button" className="btn btn-sm" onClick={() => void load()}>
          <RefreshCw size={15} aria-hidden="true" />
          刷新
        </button>
      </div>

      <div className="callout warn" role="note">
        <strong>接口覆盖说明（对应场景 20）：</strong>
        当前页面已接入真实固定合同月薪账单（<code className="mono">GET /api/m4/settlements</code>）。
        按次预约费用/报酬的个人查询接口（M2 <code className="mono">GET /api/m2/settlements</code> 当前仅限管理员且仅返待核项）与 M1 双轨聚合接口尚未开放，
        因此下方仅统计固定合同部分，<strong>未将按次部分虚报为零或用 Mock 补齐</strong>。
      </div>

      {error && (
        <div className="callout danger" role="alert">
          合同账单加载失败：{error}
        </div>
      )}

      <section className="kpi-grid">
        <div className="kpi-card">
          <div className="kpi-label">固定合同 · 已确认{isWorker ? '收入' : '费用'}</div>
          <div className="kpi-value">{error ? '加载失败' : formatCurrency(confirmedSum)}</div>
          <div className="kpi-foot">状态为已入账或复核入账</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-label">固定合同 · 待核对金额</div>
          <div className="kpi-value">{error ? '加载失败' : formatCurrency(pendingSum)}</div>
          <div className="kpi-foot">月末核算或争议处理中保持原额待核</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-label">按次预约 · 账单明细</div>
          <div className="kpi-value" style={{ fontSize: '1.15rem', color: 'var(--status-warn)' }}>
            接口待补
          </div>
          <div className="kpi-foot">待后端开放个人按次结算查询后自动汇总</div>
        </div>
      </section>

      <section className="card">
        <div className="card-head">
          <h2>固定合同月薪明细（M4 实时）</h2>
          <button type="button" className="btn btn-sm" onClick={() => navigate('m4-contract-view')}>
            前往合同与薪资页
          </button>
        </div>
        {loading ? (
          <p className="field-hint">正在加载固定合同账单...</p>
        ) : payrolls.length === 0 ? (
          <p className="field-hint">暂无固定合同周期账单。</p>
        ) : (
          <div className="table-wrapper">
            <table className="data-table">
              <thead>
                <tr>
                  <th scope="col">账单号</th>
                  <th scope="col">关联合同</th>
                  <th scope="col">周期</th>
                  <th scope="col">金额</th>
                  <th scope="col">状态</th>
                </tr>
              </thead>
              <tbody>
                {payrolls.map((p) => (
                  <tr key={p.bill.settlementId}>
                    <th scope="row" className="mono">{p.bill.settlementId}</th>
                    <td className="mono">{p.bill.refId}</td>
                    <td>{p.bill.periodLabel}（{p.periodStart} ~ {p.periodEnd}）</td>
                    <td className="tabular-nums" style={{ fontWeight: 700 }}>{formatCurrency(p.bill.amount)}</td>
                    <td>
                      <span className={payrollStatusBadgeClass(p.bill.status)}>
                        {PAYROLL_STATUS_LABELS[p.bill.status]}
                      </span>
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
      await load();
    } catch (e) {
      notify(`撤销失败（若已被有效任务覆盖将拒绝撤销）：${describeErr(e)}`, 'error');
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
                          onClick={() => void handleWithdraw(a.availabilityId)}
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
    </div>
  );
}

/* ==========================================================================
   4. 个人中心（老人 / 劳务 / 管理通用，资料维护 + 辅助显示设置）
   ========================================================================== */
export function ProfileSettingsView({ ctx }: { ctx: ShellRuntimeContext }) {
  const { currentUser, backend, notify, a11yMode, setA11yMode } = ctx;
  const isLive = backend.mode === 'LIVE_API';

  const [age, setAge] = useState(currentUser.age ?? 70);
  const [address, setAddress] = useState(currentUser.address ?? '');
  const [emergencyNote, setEmergencyNote] = useState(currentUser.emergencyNote ?? '');
  const [availableSummary, setAvailableSummary] = useState(currentUser.availableSummary ?? '');
  const [saving, setSaving] = useState(false);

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
          ? { age, address, emergencyNote }
          : { availableSummary };
      await apiRequest('/api/m1/users/me/profile', { method: 'PUT', body });
      notify('个人资料已保存并同步至数据库。', 'success');
    } catch (err) {
      notify(`保存失败：${describeErr(err)}`, 'error');
    } finally {
      setSaving(false);
    }
  };

  return (
    <div>
      <div className="page-header">
        <div>
          <h1>个人中心</h1>
          <p className="page-subtitle">维护基本资料、显示与适老化设置</p>
        </div>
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
                    <label htmlFor="prof-addr">上门住址（仅有效履约关系内按需授权，不在首页公开）</label>
                    <input id="prof-addr" type="text" value={address} onChange={(e) => setAddress(e.target.value)} />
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
    </div>
  );
}

/* ==========================================================================
   5. 管理端 · 基础管理（服务目录 CRUD + 账号状态 + RBAC 矩阵）
   ========================================================================== */
export function AdminBaseManageView({ ctx }: { ctx: ShellRuntimeContext }) {
  const { db, actions, notify } = ctx;
  const [name, setName] = useState('');
  const [category, setCategory] = useState<ServiceItem['category']>('保洁整理');
  const [duration, setDuration] = useState(60);
  const [hourlyRate, setHourlyRate] = useState(45);
  const [description, setDescription] = useState('');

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
                    <td>
                      <button
                        type="button"
                        className={`btn btn-sm ${s.isActive ? '' : 'btn-primary'}`}
                        onClick={async () => {
                          const res = await actions.adminToggleService(s.serviceId);
                          notify(res.message, res.ok ? 'success' : 'error');
                        }}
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
                <input id="svc-dur" type="number" min={30} max={240} step={30} required value={duration} onChange={(e) => setDuration(Number(e.target.value))} />
              </div>
              <div className="field">
                <label htmlFor="svc-rate">参考时薪（元/小时）</label>
                <input id="svc-rate" type="number" min={20} max={200} required value={hourlyRate} onChange={(e) => setHourlyRate(Number(e.target.value))} />
              </div>
            </div>
            <div className="field">
              <label htmlFor="svc-desc">服务说明</label>
              <textarea id="svc-desc" rows={2} value={description} onChange={(e) => setDescription(e.target.value)} />
            </div>
            <button type="submit" className="btn btn-primary">上架至线上服务大厅</button>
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
              {db.users.map((u) => (
                <tr key={u.userId}>
                  <th scope="row" className="mono">{u.userId}</th>
                  <td>
                    <strong>{u.name}</strong> <span className="badge badge-neutral">{u.role}</span>
                  </td>
                  <td>
                    <button
                      type="button"
                      className={`btn btn-sm ${u.status === 'ACTIVE' ? '' : 'btn-primary'}`}
                      onClick={async () => {
                        const res = await actions.adminToggleUserStatus(u.userId);
                        notify(res.message, res.ok ? 'success' : 'error');
                      }}
                    >
                      {u.status === 'ACTIVE' ? 'ACTIVE（暂停）' : 'PAUSED（恢复）'}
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
    </div>
  );
}

/* ==========================================================================
   6. 管理端 · 预约与调度（真实 M2 预约、指派追溯、时间窗口）
   ========================================================================== */
export function AdminDispatchView({ ctx }: { ctx: ShellRuntimeContext }) {
  const { db, backend } = ctx;
  const isLive = backend.mode === 'LIVE_API';
  const [reservations, setReservations] = useState<M2ReservationDto[]>([]);
  const [slots, setSlots] = useState<M2SlotDto[]>([]);
  const [assignments, setAssignments] = useState<M2AssignmentDto[]>([]);
  const [selectedResId, setSelectedResId] = useState<string | null>(null);
  const [err, setErr] = useState('');

  const nameMap = useMemo(() => new Map(db.users.map((u) => [u.userId, u.name])), [db.users]);

  const load = useCallback(async () => {
    if (!isLive) return;
    setErr('');
    try {
      const [rRes, sRes] = await Promise.all([
        m2Api.listReservations({ pageSize: 100 }),
        m2Api.listSlots({ pageSize: 100 }),
      ]);
      setReservations(rRes.data.items);
      setSlots(sRes.data.items);
    } catch (e) {
      setErr(describeErr(e));
    }
  }, [isLive]);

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
                    {r.workerId ? `${resolveDisplayName(r.workerId, nameMap)} (${r.orderId ?? '—'})` : '未指派'}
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
        <div className="card-head">
          <h2>共享时间资源占用（{slots.length}）</h2>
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
  const [decision, setDecision] = useState<ReviewDecision>('TO_CONFIRM');
  const [note, setNote] = useState('');
  const [busy, setBusy] = useState(false);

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
                    <td className="mono">{c.orderId}</td>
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
                          onClick={() => {
                            setTarget(c);
                            setDecision('TO_CONFIRM');
                            setNote('');
                          }}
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
            </div>
            <div className="field">
              <label htmlFor="exc-decision">裁决结论</label>
              <select
                id="exc-decision"
                value={decision}
                onChange={(e) => setDecision(e.target.value as ReviewDecision)}
              >
                <option value="TO_CONFIRM">退回待确认（须具备有效凭证）</option>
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
  const [m2Amount, setM2Amount] = useState('');
  const [m2Reason, setM2Reason] = useState('');
  const [busy, setBusy] = useState(false);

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
        <button type="button" className="btn btn-sm" onClick={() => navigate('m4-contract-view')}>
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
                        onClick={() => {
                          setReviewM2(b);
                          setM2Amount(String(b.amount));
                          setM2Reason('');
                        }}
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
                    <button type="button" className="btn btn-sm" onClick={() => navigate('m4-contract-view')}>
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
              <div><strong>原金额：</strong>{formatCurrency(reviewM2.amount)}</div>
              <div><strong>调整差额：</strong>{formatCurrency(Number(m2Amount || 0) - reviewM2.amount)}</div>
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
