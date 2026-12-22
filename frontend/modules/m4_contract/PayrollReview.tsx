import { useEffect, useState } from 'react';
import { AlertTriangle, CheckCircle2, ClipboardCheck } from 'lucide-react';
import type { ShellRuntimeContext } from '@shell/types/domain';
import { ModalDialog } from '@shell/components/ModalDialog';
import {
  DELTA_KIND_LABELS,
  PAYROLL_STATUS_LABELS,
  describeError,
  errorHttpStatus,
  formatDateTime,
  formatMoney,
  m4Api,
  payrollStatusBadgeClass,
  userName,
} from './m4Api';
import type { PayrollView } from './m4Api';

interface PayrollReviewProps {
  ctx: ShellRuntimeContext;
  payroll: PayrollView;
  onClose: () => void;
  onReviewed: (updated: PayrollView) => Promise<void> | void;
  onStale?: () => Promise<void> | void;
  onFatalError?: (error: unknown) => void;
}

function validateAmount(text: string): string {
  const trimmed = text.trim();
  if (!trimmed) return '请填写复核后的入账金额';
  if (!/^\d+(\.\d{1,2})?$/.test(trimmed)) return '金额须为非负数且最多两位小数';
  if (Number(trimmed) > 99999999.99) return '金额超出上限';
  return '';
}

/**
 * 管理员最终复核：核对凭证与差异后给出入账金额与理由（必填）。
 * 仅 PENDING 账单可复核且只允许一次；期间存在未决凭证时后端以 14005 拒绝，此处保留输入并提示重读。
 */
export function PayrollReview({ ctx, payroll, onClose, onReviewed, onStale, onFatalError }: PayrollReviewProps) {
  const { bill } = payroll;
  const [amountText, setAmountText] = useState(String(bill.amount));
  const [reason, setReason] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState('');
  const [amountError, setAmountError] = useState('');
  const [reasonError, setReasonError] = useState('');

  useEffect(() => {
    setAmountText(String(bill.amount));
    setReason('');
    setError('');
    setAmountError('');
    setReasonError('');
    // 仅在切换账单时重置
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [bill.settlementId]);

  const submit = async (event: React.FormEvent) => {
    event.preventDefault();
    const aErr = validateAmount(amountText);
    const rErr = !reason.trim() ? '请填写复核理由' : reason.trim().length > 1000 ? '理由不得超过 1000 字' : '';
    setAmountError(aErr);
    setReasonError(rErr);
    if (aErr || rErr) return;

    setSubmitting(true);
    setError('');
    try {
      const res = await m4Api.review(bill.settlementId, {
        amount: Number(amountText.trim()),
        reason: reason.trim(),
      });
      ctx.notify(
        res.data.bill.status === 'ADJUSTED'
          ? `已按 ${formatMoney(res.data.bill.amount)} 调整入账`
          : `已按 ${formatMoney(res.data.bill.amount)} 确认入账`,
        'success'
      );
      await onReviewed(res.data);
      onClose();
    } catch (err) {
      const status = errorHttpStatus(err);
      if (status === 401 || status === 403) onFatalError?.(err);
      setError(`${describeError(err)}。输入已保留，可重新读取账单后再提交。`);
      if (status === 409) await onStale?.();
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <ModalDialog open title={`复核周期薪资 · ${bill.periodLabel}`} onClose={() => !submitting && onClose()}>
      <form onSubmit={(event) => void submit(event)} noValidate>
        <div className="callout" style={{ marginBottom: '0.7rem' }}>
          <ClipboardCheck size={16} aria-hidden="true" />
          <div>
            <div>
              <strong>{bill.periodLabel}</strong>{' '}
              <span className={payrollStatusBadgeClass(bill.status)}>
                {PAYROLL_STATUS_LABELS[bill.status] ?? bill.status}
              </span>
            </div>
            <div className="field-hint">
              周期 {payroll.periodStart} 至 {payroll.periodEnd}（不含止日） · 合同 <span className="mono">{bill.refId}</span> ·
              老人 {userName(ctx, bill.elderId)} / 劳务 {userName(ctx, bill.workerId)} · 生成于 {formatDateTime(bill.createdAt)}
            </div>
          </div>
        </div>

        <div className="form-row-2">
          <div className="field">
            <label htmlFor="m4-review-base">约定月薪（基准，不自动扣减）</label>
            <input id="m4-review-base" value={formatMoney(payroll.baseAmount)} readOnly disabled />
          </div>
          <div className="field">
            <label htmlFor="m4-review-amount">复核后入账金额（元，必填）</label>
            <input
              id="m4-review-amount"
              type="number"
              min={0}
              step="0.01"
              inputMode="decimal"
              value={amountText}
              disabled={submitting}
              aria-invalid={amountError ? true : undefined}
              aria-describedby={amountError ? 'm4-review-amount-error' : undefined}
              onChange={(event) => setAmountText(event.target.value)}
            />
            {amountError && (
              <p className="field-hint" id="m4-review-amount-error" role="alert" style={{ color: 'var(--color-danger, #b91c1c)' }}>
                {amountError}
              </p>
            )}
          </div>
        </div>

        <div className="field">
          <label htmlFor="m4-review-reason">复核理由（必填，≤1000 字）</label>
          <textarea
            id="m4-review-reason"
            rows={3}
            maxLength={1000}
            placeholder="例如：9 月 29 日缺勤一次，同意按约定月薪足额入账 / 首月不足整月，按实际协商核算为 2600 元"
            value={reason}
            disabled={submitting}
            aria-invalid={reasonError ? true : undefined}
            aria-describedby={reasonError ? 'm4-review-reason-error' : undefined}
            onChange={(event) => setReason(event.target.value)}
          />
          {reasonError && (
            <p className="field-hint" id="m4-review-reason-error" role="alert" style={{ color: 'var(--color-danger, #b91c1c)' }}>
              {reasonError}
            </p>
          )}
        </div>

        <section style={{ margin: '0.6rem 0' }}>
          <strong style={{ fontSize: '0.92rem' }}>本月差异提示（{payroll.differences.length}）</strong>
          {payroll.differences.length === 0 ? (
            <p className="field-hint" style={{ margin: '0.3rem 0 0' }}>
              无差异提示：{formatMoney(payroll.baseAmount)} 可直接确认入账。
            </p>
          ) : (
            <ul style={{ margin: '0.35rem 0 0', paddingLeft: '1.1rem' }}>
              {payroll.differences.map((delta, index) => (
                <li key={`${delta.kind}-${delta.serviceDate ?? index}-${index}`}>
                  <strong>{DELTA_KIND_LABELS[delta.kind] ?? delta.kind}</strong>
                  {delta.serviceDate ? ` · ${delta.serviceDate}` : ''}
                  {delta.orderId ? ` · 工单 ${delta.orderId}` : ''}：{delta.reason}
                </li>
              ))}
            </ul>
          )}
        </section>

        {payroll.adjustments.length > 0 && (
          <section style={{ margin: '0.5rem 0' }}>
            <strong style={{ fontSize: '0.92rem' }}>已有复核记录（{payroll.adjustments.length}）</strong>
            <ul style={{ margin: '0.35rem 0 0', paddingLeft: '1.1rem' }}>
              {payroll.adjustments.map((adj, index) => (
                <li key={`${adj.createdAt}-${index}`}>
                  {userName(ctx, adj.reviewerId)} 将 {formatMoney(adj.oldAmount)} 核定为 {formatMoney(adj.newAmount)}：{adj.reason}
                  （{formatDateTime(adj.createdAt)}）
                </li>
              ))}
            </ul>
          </section>
        )}

        <p className="field-hint">
          金额与约定月薪相同将记为「已入账」；不同则记为「已调整入账」并留痕调整记录。每张账单只允许一次最终复核。
        </p>

        {error && (
          <div className="callout danger" role="alert" style={{ marginTop: '0.5rem' }}>
            <AlertTriangle size={16} aria-hidden="true" />
            <span>{error}</span>
          </div>
        )}

        <div style={{ display: 'flex', gap: '0.5rem', justifyContent: 'flex-end', marginTop: '0.9rem', flexWrap: 'wrap' }}>
          <button type="button" className="btn" disabled={submitting} onClick={onClose}>
            取消
          </button>
          <button type="submit" className="btn btn-primary" disabled={submitting}>
            <CheckCircle2 size={15} aria-hidden="true" />
            {submitting ? '提交中…' : '提交最终复核'}
          </button>
        </div>
      </form>
    </ModalDialog>
  );
}
