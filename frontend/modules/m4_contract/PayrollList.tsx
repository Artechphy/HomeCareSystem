import { useCallback, useEffect, useMemo, useState } from 'react';
import { AlertTriangle, Calculator, ChevronLeft, ChevronRight, RefreshCw } from 'lucide-react';
import type { ShellRuntimeContext } from '@shell/types/domain';
import { PayrollReview } from './PayrollReview';
import {
  DELTA_KIND_LABELS,
  PAYROLL_STATUS_LABELS,
  formatDateTime,
  formatMoney,
  m4Api,
  payrollStatusBadgeClass,
  todayInShanghai,
  userName,
} from './m4Api';
import type { ContractView, PayrollView, PayrollStatus } from './m4Api';

interface PayrollListProps {
  ctx: ShellRuntimeContext;
  contracts: ContractView[];
  onFatalError: (error: unknown) => string;
}

function previousMonthKey(): string {
  const [year, month] = todayInShanghai().split('-').map(Number);
  const prevYear = month === 1 ? year - 1 : year;
  const prevMonth = month === 1 ? 12 : month - 1;
  return `${prevYear}-${String(prevMonth).padStart(2, '0')}`;
}

function currentMonthKey(): string {
  return todayInShanghai().slice(0, 7);
}

function PayrollItemCard({
  ctx,
  payroll,
  canReview,
  onReview,
}: {
  ctx: ShellRuntimeContext;
  payroll: PayrollView;
  canReview: boolean;
  onReview?: (payroll: PayrollView) => void;
}) {
  const { bill } = payroll;
  const isPending = bill.status === 'PENDING';
  return (
    <article className="card" style={{ marginBottom: '0.7rem' }} aria-label={`${bill.periodLabel} 周期薪资`}>
      <div className="card-head" style={{ flexWrap: 'wrap', gap: '0.5rem', marginBottom: '0.4rem' }}>
        <h3 style={{ margin: 0, fontSize: '1.02rem' }}>
          {bill.periodLabel} <span className="field-hint">（{payroll.periodStart} 至 {payroll.periodEnd}，不含止日）</span>
        </h3>
        <div style={{ display: 'flex', gap: '0.4rem', alignItems: 'center', flexWrap: 'wrap' }}>
          <span className={payrollStatusBadgeClass(bill.status)}>{PAYROLL_STATUS_LABELS[bill.status] ?? bill.status}</span>
          {isPending && <span className="badge badge-warn">待核 · 不计收入</span>}
        </div>
      </div>

      <div className="kpi-grid" style={{ marginBottom: '0.5rem' }}>
        <div className="kpi-card">
          <div className="kpi-label">约定月薪（基准）</div>
          <div className="kpi-value" style={{ fontSize: '1.05rem' }}>
            {formatMoney(payroll.baseAmount)}
          </div>
          <div className="kpi-foot">金额不自动扣减，差异仅提示</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-label">{isPending ? '待核金额（不计收入）' : '入账金额'}</div>
          <div className="kpi-value" style={{ fontSize: '1.05rem' }}>
            {formatMoney(bill.amount)}
          </div>
          <div className="kpi-foot">
            {payroll.adjustments.length > 0 ? `已复核留痕 ${payroll.adjustments.length} 次` : '尚未复核'}
          </div>
        </div>
        <div className="kpi-card">
          <div className="kpi-label">差异提示</div>
          <div className="kpi-value" style={{ fontSize: '1.05rem' }}>
            {payroll.differences.length} 项
          </div>
          <div className="kpi-foot">账单 {bill.settlementId}</div>
        </div>
      </div>

      <p className="field-hint" style={{ marginTop: 0 }}>
        合同 <span className="mono">{bill.refId}</span> · 老人 {userName(ctx, bill.elderId)} / 劳务 {userName(ctx, bill.workerId)} ·
        生成于 {formatDateTime(bill.createdAt)} · 类型 {bill.settlementType}
      </p>

      {isPending && (
        <div className="callout warn" role="status" style={{ marginBottom: '0.5rem' }}>
          <AlertTriangle size={16} aria-hidden="true" />
          <span>
            本月账单为待核状态，<strong>待核金额不计入收入</strong>；需由管理员复核确认入账金额后才计入。
          </span>
        </div>
      )}

      {payroll.differences.length > 0 && (
        <div style={{ margin: '0.3rem 0' }}>
          <strong style={{ fontSize: '0.9rem' }}>差异与凭证提示：</strong>
          <ul style={{ margin: '0.3rem 0 0', paddingLeft: '1.1rem' }}>
            {payroll.differences.map((delta, index) => (
              <li key={`${delta.kind}-${delta.serviceDate ?? index}-${index}`}>
                <strong>{DELTA_KIND_LABELS[delta.kind] ?? delta.kind}</strong>
                {delta.serviceDate ? ` · ${delta.serviceDate}` : ''}
                {delta.orderId ? ` · 工单 ${delta.orderId}` : ''}：{delta.reason}
              </li>
            ))}
          </ul>
        </div>
      )}

      {payroll.adjustments.length > 0 && (
        <div style={{ margin: '0.3rem 0' }}>
          <strong style={{ fontSize: '0.9rem' }}>复核调整记录：</strong>
          <ul style={{ margin: '0.3rem 0 0', paddingLeft: '1.1rem' }}>
            {payroll.adjustments.map((adj, index) => (
              <li key={`${adj.createdAt}-${index}`}>
                {userName(ctx, adj.reviewerId)}：{formatMoney(adj.oldAmount)} → {formatMoney(adj.newAmount)}，理由：{adj.reason}
                （{formatDateTime(adj.createdAt)}）
              </li>
            ))}
          </ul>
        </div>
      )}

      {canReview && isPending && onReview && (
        <div style={{ marginTop: '0.5rem' }}>
          <button type="button" className="btn btn-primary btn-sm" onClick={() => onReview(payroll)}>
            复核并确认入账金额
          </button>
        </div>
      )}
    </article>
  );
}

/**
 * 周期薪资列表：全部角色可见（后端按身份过滤：管理员全量，其他人仅本人相关的合同账单）。
 * 管理员可执行月末核算（close-month）并对 PENDING 账单做一次性最终复核（review）。
 */
export function PayrollList({ ctx, contracts, onFatalError }: PayrollListProps) {
  const isAdmin = ctx.currentUser.role === 'ADMIN';
  const [items, setItems] = useState<PayrollView[]>([]);
  const [total, setTotal] = useState(0);
  const [page, setPage] = useState(1);
  const [statusFilter, setStatusFilter] = useState<PayrollStatus | ''>('');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [tick, setTick] = useState(0);
  const [reviewTarget, setReviewTarget] = useState<PayrollView | null>(null);

  // 管理员月末核算表单
  const [closeContractId, setCloseContractId] = useState('');
  const [closeMonth, setCloseMonth] = useState(previousMonthKey());
  const [closing, setClosing] = useState(false);
  const [closeError, setCloseError] = useState('');
  const [closeResult, setCloseResult] = useState<PayrollView | null>(null);

  const pageSize = 20;

  useEffect(() => {
    setPage(1);
  }, [statusFilter]);

  useEffect(() => {
    if (!isAdmin || closeContractId) return;
    const firstUsable = contracts.find((contract) => contract.status !== 'PENDING_CONFIRM');
    if (firstUsable) setCloseContractId(firstUsable.contractId);
  }, [contracts, closeContractId, isAdmin]);

  const reload = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const res = await m4Api.listSettlements({ status: statusFilter, page, pageSize });
      setItems(res.data.items);
      setTotal(res.data.total);
    } catch (err) {
      setItems([]);
      setTotal(0);
      setError(onFatalError(err));
    } finally {
      setLoading(false);
    }
  }, [onFatalError, page, pageSize, statusFilter]);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError('');
    m4Api
      .listSettlements({ status: statusFilter, page, pageSize })
      .then((res) => {
        if (cancelled) return;
        setItems(res.data.items);
        setTotal(res.data.total);
      })
      .catch((err) => {
        if (cancelled) return;
        setItems([]);
        setTotal(0);
        setError(onFatalError(err));
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
    // reload 与 tick 均用于手动刷新
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [page, statusFilter, tick, ctx.currentUser.userId]);

  const totalPages = Math.max(1, Math.ceil(total / pageSize));

  const closeMonthOptions = useMemo(
    () => contracts.filter((contract) => contract.status !== 'PENDING_CONFIRM'),
    [contracts]
  );

  const handleCloseMonth = async (event: React.FormEvent) => {
    event.preventDefault();
    setCloseError('');
    if (!closeContractId) {
      setCloseError('请选择要核算的合同');
      return;
    }
    if (!/^\d{4}-\d{2}$/.test(closeMonth)) {
      setCloseError('请选择核算月份');
      return;
    }
    setClosing(true);
    try {
      const res = await m4Api.closeMonth(closeContractId, `${closeMonth}-01`);
      setCloseResult(res.data);
      ctx.notify(
        res.data.bill.status === 'PENDING'
          ? '本月核算完成：存在差异提示，账单保持待核'
          : `本月核算完成：账单${PAYROLL_STATUS_LABELS[res.data.bill.status] ?? res.data.bill.status}`,
        res.data.bill.status === 'PENDING' ? 'info' : 'success'
      );
      setTick((value) => value + 1);
    } catch (err) {
      setCloseError(onFatalError(err));
      setTick((value) => value + 1);
    } finally {
      setClosing(false);
    }
  };

  const handleReviewed = async (updated: PayrollView) => {
    setCloseResult((prev) => (prev && prev.bill.settlementId === updated.bill.settlementId ? updated : prev));
    setTick((value) => value + 1);
  };

  const canReview = isAdmin;

  return (
    <div>
      {isAdmin && (
        <section className="card" style={{ marginBottom: '1rem' }} aria-label="月末核算">
          <div className="card-head" style={{ marginBottom: '0.4rem' }}>
            <h3 style={{ margin: 0, fontSize: '1.02rem' }}>
              <Calculator size={16} aria-hidden="true" /> 月末核算（close-month，管理员）
            </h3>
          </div>
          <p className="field-hint" style={{ marginTop: 0 }}>
            按自然月核算：对照每个发生项与 M3 履约凭证计算差异；无差异直接入账，有差异保持待核并由管理员最终复核。
            重复核算（含补跑）不会产生第二张账单。周期尚未结束时后端会以 14005 拒绝；不在合同期内返回 14004。
          </p>
          <form onSubmit={(event) => void handleCloseMonth(event)} className="form-row-2" noValidate>
            <div className="field">
              <label htmlFor="m4-close-contract">合同</label>
              {closeMonthOptions.length > 0 ? (
                <select
                  id="m4-close-contract"
                  value={closeContractId}
                  disabled={closing}
                  onChange={(event) => setCloseContractId(event.target.value)}
                >
                  <option value="">请选择合同</option>
                  {closeMonthOptions.map((contract) => (
                    <option key={contract.contractId} value={contract.contractId}>
                      {contract.contractId} · {contract.startDate}~{contract.endDate} · {contract.elderId}/{contract.workerId}
                    </option>
                  ))}
                </select>
              ) : (
                <input
                  id="m4-close-contract"
                  placeholder="输入合同编号"
                  value={closeContractId}
                  disabled={closing}
                  onChange={(event) => setCloseContractId(event.target.value)}
                />
              )}
            </div>
            <div className="field">
              <label htmlFor="m4-close-month">核算月份（按月初 1 日提交）</label>
              <input
                id="m4-close-month"
                type="month"
                value={closeMonth}
                max={currentMonthKey()}
                disabled={closing}
                onChange={(event) => setCloseMonth(event.target.value)}
              />
              <p className="field-hint">
                将提交 periodStart = {closeMonth || 'YYYY-MM'}-01；当月未结束时会被拒绝，建议月初核算上月。
              </p>
            </div>
            <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'flex-end', flexWrap: 'wrap' }}>
              <button type="submit" className="btn btn-primary" disabled={closing || !closeContractId}>
                <Calculator size={15} aria-hidden="true" />
                {closing ? '核算中…' : '核算并生成账单'}
              </button>
              <button
                type="button"
                className="btn btn-sm"
                disabled={closing}
                onClick={() => {
                  setTick((value) => value + 1);
                  setCloseError('');
                }}
              >
                <RefreshCw size={14} aria-hidden="true" /> 刷新账单列表
              </button>
            </div>
          </form>
          {closeError && (
            <div className="callout danger" role="alert" style={{ marginTop: '0.6rem' }}>
              <AlertTriangle size={16} aria-hidden="true" />
              <span>核算失败：{closeError}</span>
            </div>
          )}
          {closeResult && (
            <div style={{ marginTop: '0.7rem' }}>
              <h4 style={{ margin: '0 0 0.4rem', fontSize: '0.95rem' }}>最近一次核算结果</h4>
              <PayrollItemCard ctx={ctx} payroll={closeResult} canReview={canReview} onReview={setReviewTarget} />
            </div>
          )}
        </section>
      )}

      <section aria-label="周期薪资账单列表">
        <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'flex-end', flexWrap: 'wrap', marginBottom: '0.7rem' }}>
          <div className="field" style={{ margin: 0, minWidth: 180 }}>
            <label htmlFor="m4-payroll-status">账单状态筛选</label>
            <select
              id="m4-payroll-status"
              value={statusFilter}
              onChange={(event) => setStatusFilter(event.target.value as PayrollStatus | '')}
            >
              <option value="">全部状态</option>
              <option value="PENDING">待核（不计收入）</option>
              <option value="RECORDED">已入账</option>
              <option value="ADJUSTED">已调整入账</option>
            </select>
          </div>
          <button
            type="button"
            className="btn btn-sm"
            disabled={loading}
            onClick={() => {
              void reload();
            }}
          >
            <RefreshCw size={14} aria-hidden="true" /> {loading ? '刷新中…' : '刷新'}
          </button>
          <span className="field-hint" style={{ margin: 0 }}>
            共 {total} 张账单 · 第 {page}/{totalPages} 页
          </span>
        </div>

        {error && (
          <div className="callout danger" role="alert" style={{ marginBottom: '0.7rem' }}>
            <AlertTriangle size={16} aria-hidden="true" />
            <div>
              <p style={{ margin: '0 0 0.4rem' }}>无法读取周期薪资账单：{error}</p>
              <button type="button" className="btn btn-sm" disabled={loading} onClick={() => setTick((value) => value + 1)}>
                <RefreshCw size={14} aria-hidden="true" /> 重试
              </button>
            </div>
          </div>
        )}

        {loading && items.length === 0 && (
          <div aria-busy="true" aria-live="polite">
            <p className="field-hint">正在加载周期薪资账单…</p>
            <div style={{ display: 'grid', gap: '0.5rem' }}>
              <div style={{ height: 92, borderRadius: 10, background: 'var(--color-border, #e2e8f0)' }} />
              <div style={{ height: 92, borderRadius: 10, background: 'var(--color-border, #e2e8f0)', opacity: 0.7 }} />
            </div>
          </div>
        )}

        {!loading && items.length === 0 && !error && (
          <div className="callout" role="status">
            <span>
              暂无周期薪资账单。管理员按月核算后会生成账单；待核账单会标记为“待核 · 不计收入”，复核后才计入。
            </span>
          </div>
        )}

        {items.map((payroll) => (
          <PayrollItemCard
            key={`${payroll.bill.settlementId}-${payroll.bill.status}-${payroll.bill.amount}`}
            ctx={ctx}
            payroll={payroll}
            canReview={canReview}
            onReview={setReviewTarget}
          />
        ))}

        {totalPages > 1 && (
          <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'center', justifyContent: 'center', marginTop: '0.6rem' }}>
            <button
              type="button"
              className="btn btn-sm"
              disabled={loading || page <= 1}
              onClick={() => setPage((value) => Math.max(1, value - 1))}
            >
              <ChevronLeft size={14} aria-hidden="true" /> 上一页
            </button>
            <span className="field-hint" style={{ margin: 0 }}>
              第 {page} / {totalPages} 页
            </span>
            <button
              type="button"
              className="btn btn-sm"
              disabled={loading || page >= totalPages}
              onClick={() => setPage((value) => Math.min(totalPages, value + 1))}
            >
              下一页 <ChevronRight size={14} aria-hidden="true" />
            </button>
          </div>
        )}
      </section>

      {reviewTarget && (
        <PayrollReview
          ctx={ctx}
          payroll={reviewTarget}
          onClose={() => setReviewTarget(null)}
          onReviewed={handleReviewed}
          onStale={() => {
            setTick((value) => value + 1);
          }}
          onFatalError={(err) => {
            onFatalError(err);
          }}
        />
      )}
    </div>
  );
}
