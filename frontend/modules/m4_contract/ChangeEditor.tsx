import { useEffect, useState } from 'react';
import { AlertTriangle, Scale, Send } from 'lucide-react';
import type { ShellRuntimeContext } from '@shell/types/domain';
import { ModalDialog } from '@shell/components/ModalDialog';
import { TermsEditor, draftFromTerms, emptyTermsDraft, toTermsInput, validateTermsDraft } from './TermsEditor';
import type { ServiceOption, TermsDraft } from './TermsEditor';
import {
  CHANGE_KIND_LABELS,
  describeError,
  errorCode,
  errorHttpStatus,
  m4Api,
  termsSummary,
  todayInShanghai,
} from './m4Api';
import type { ChangeProposalKind, ChangeView, ContractView } from './m4Api';

interface ChangeEditorProps {
  open: boolean;
  ctx: ShellRuntimeContext;
  contract: ContractView;
  services: ServiceOption[];
  scheduledDates: string[];
  onClose: () => void;
  onProposed: (change: ChangeView) => Promise<void> | void;
  onFatalError?: (error: unknown) => void;
}

const KIND_HINTS: Record<ChangeProposalKind, string> = {
  AMEND:
    '改约：从生效日起换用新条款。旧版本在生效日前一天截止，生效日及之后未开始的工单会取消并按新条款重排；若任一天时间资源冲突则整批不生效。',
  PAUSE: '暂停：从生效日起取消尚未开始的上门安排并暂停合同，恢复需另行发起恢复。暂停期间固定月薪不自动扣减，由月末核算提示差异。',
  RESUME: '恢复：复制暂停前的条款版本生成新的待定版本，从生效日起恢复上门；已批准的请假日期与仍然有效的排期会自动跳过。',
  LEAVE: '请假：只取消生效日当天的已排期上门（工单取消并释放时间资源），其余安排不变。只能选择尚未开始的已排期日期。',
  TERMINATE: '解除：从生效日起取消所有尚未开始的上门安排并终止合同；已完成的履约记录不受影响。',
};

function allowedKinds(contract: ContractView): ChangeProposalKind[] {
  if (contract.status === 'ACTIVE') return ['AMEND', 'PAUSE', 'LEAVE', 'TERMINATE'];
  if (contract.status === 'PAUSED') return ['RESUME', 'TERMINATE'];
  return [];
}

/**
 * 变更提议编辑器：指定变更类型、生效日与原因；改约时复用 TermsEditor 并并排展示“变更前条款”。
 * 待决期间后端会以 14002 拒绝重复提交；409 时保留草稿并提示重读。
 */
export function ChangeEditor({
  open,
  ctx,
  contract,
  services,
  scheduledDates,
  onClose,
  onProposed,
  onFatalError,
}: ChangeEditorProps) {
  const today = todayInShanghai();
  const kinds = allowedKinds(contract);
  const serviceMap = new Map(services.map((service) => [service.serviceId, service.name]));

  const [kind, setKind] = useState<ChangeProposalKind>('AMEND');
  const [effectiveDate, setEffectiveDate] = useState('');
  const [reason, setReason] = useState('');
  const [termsDraft, setTermsDraft] = useState<TermsDraft>(() => emptyTermsDraft());
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');

  useEffect(() => {
    if (!open) return;
    const firstKind: ChangeProposalKind = allowedKinds(contract)[0] ?? 'AMEND';
    setKind(firstKind);
    setEffectiveDate(firstKind === 'LEAVE' ? scheduledDates[0] ?? '' : '');
    setReason('');
    setTermsDraft(contract.terms ? draftFromTerms(contract.terms) : emptyTermsDraft());
    setSubmitting(false);
    setError('');
    setNotice('');
    // 仅在打开时初始化草稿；scheduledDates 变化不重置用户输入
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open, contract.contractId]);

  const termsErrors = kind === 'AMEND' ? validateTermsDraft(termsDraft) : [];
  const formErrors: string[] = [];
  if (kinds.length === 0) {
    formErrors.push(`当前合同状态为「${contract.status}」，暂不支持发起变更。`);
  }
  if (!effectiveDate) {
    formErrors.push('请选择生效日期');
  } else if (effectiveDate < today) {
    formErrors.push(`生效日不得早于今天（${today}，Asia/Shanghai）`);
  } else if (effectiveDate > contract.endDate) {
    formErrors.push(`生效日不得晚于合同止日 ${contract.endDate}`);
  }
  if (kind === 'LEAVE' && scheduledDates.length === 0) {
    formErrors.push('当前没有尚未开始且已排期的上门日期，无法请假');
  } else if (kind === 'LEAVE' && effectiveDate && !scheduledDates.includes(effectiveDate)) {
    formErrors.push('请假日期必须是当前已排期且尚未开始的日期');
  }
  if (!reason.trim()) {
    formErrors.push('请填写变更原因');
  } else if (reason.trim().length > 1000) {
    formErrors.push('变更原因不得超过 1000 字');
  }
  const allErrors = [...formErrors, ...termsErrors];
  const canSubmit = !submitting && kinds.length > 0 && allErrors.length === 0;

  const maskReason = () => {
    if (kind === 'LEAVE' && effectiveDate) return `请假：${effectiveDate}`;
    if (kind === 'PAUSE') return '暂停：';
    if (kind === 'TERMINATE') return '解除：';
    if (kind === 'RESUME') return '恢复：';
    return '改约：';
  };

  const submit = async (event: React.FormEvent) => {
    event.preventDefault();
    if (!canSubmit) return;
    setSubmitting(true);
    setError('');
    setNotice('');
    try {
      const res = await m4Api.proposeChange(contract.contractId, {
        kind,
        effectiveDate,
        reason: reason.trim(),
        terms: kind === 'AMEND' ? toTermsInput(termsDraft) : null,
      });
      setNotice('已发起变更提议，等待对方确认。');
      ctx.notify(`已发起「${CHANGE_KIND_LABELS[kind]}」提议，等待对方表决`, 'success');
      await onProposed(res.data);
      onClose();
    } catch (err) {
      const status = errorHttpStatus(err);
      if (status === 401 || status === 403) onFatalError?.(err);
      const code = errorCode(err);
      if (code === 14002) {
        setError(`${describeError(err)}。可能已有待决变动或当前状态不允许该操作，草稿已保留，请刷新合同后重试。`);
      } else if (code === 14004) {
        setError(`${describeError(err)}。草稿已保留，请修正生效日、原因或条款后重试。`);
      } else {
        setError(describeError(err));
      }
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <ModalDialog open={open} title={`对合同 ${contract.contractId} 发起变更`} onClose={onClose}>
      <form onSubmit={(event) => void submit(event)} noValidate>
        {kinds.length === 0 ? (
          <div className="callout warn" role="status">
            <AlertTriangle size={16} aria-hidden="true" />
            <span>
              合同当前状态为「{contract.status}」，只有生效中的合同可改约/暂停/请假/解除，暂停中的合同可恢复或解除。
            </span>
          </div>
        ) : (
          <>
            <div className="form-row-2">
              <div className="field">
                <label htmlFor="m4-change-kind">变更类型</label>
                <select
                  id="m4-change-kind"
                  value={kind}
                  disabled={submitting}
                  onChange={(event) => {
                    const next = event.target.value as ChangeProposalKind;
                    setKind(next);
                    setError('');
                    if (next === 'LEAVE' && scheduledDates.length > 0 && !scheduledDates.includes(effectiveDate)) {
                      setEffectiveDate(scheduledDates[0]);
                    }
                  }}
                >
                  {kinds.map((item) => (
                    <option key={item} value={item}>
                      {CHANGE_KIND_LABELS[item]}
                    </option>
                  ))}
                </select>
                <p className="field-hint">{KIND_HINTS[kind]}</p>
              </div>
              <div className="field">
                <label htmlFor="m4-change-date">生效日期</label>
                {kind === 'LEAVE' && scheduledDates.length > 0 ? (
                  <select
                    id="m4-change-date"
                    value={effectiveDate}
                    disabled={submitting}
                    onChange={(event) => setEffectiveDate(event.target.value)}
                  >
                    <option value="">请选择已排期的上门日期</option>
                    {scheduledDates.map((date) => (
                      <option key={date} value={date}>
                        {date}
                      </option>
                    ))}
                  </select>
                ) : (
                  <input
                    id="m4-change-date"
                    type="date"
                    min={today}
                    max={contract.endDate}
                    value={effectiveDate}
                    disabled={submitting}
                    onChange={(event) => setEffectiveDate(event.target.value)}
                  />
                )}
                <p className="field-hint">
                  不早于今天（{today}），不晚于合同止日 {contract.endDate}
                  {kind === 'LEAVE' ? '；只能选择尚未开始的已排期日期' : ''}
                </p>
              </div>
            </div>

            <div className="field">
              <label htmlFor="m4-change-reason">变更原因（必填，≤1000 字）</label>
              <textarea
                id="m4-change-reason"
                rows={2}
                maxLength={1000}
                placeholder={`${maskReason()}请说明原因，例如 装修 / 搬离 / 调整上门时间`}
                value={reason}
                disabled={submitting}
                onChange={(event) => setReason(event.target.value)}
              />
            </div>

            {kind === 'AMEND' && (
              <div style={{ marginTop: '0.6rem' }}>
                <div className="callout" style={{ marginBottom: '0.6rem' }}>
                  <Scale size={16} aria-hidden="true" />
                  <span>
                    <strong>变更前条款：</strong>
                    {termsSummary(contract.terms, serviceMap)}（版本 v{contract.versionNo}）
                  </span>
                </div>
                <h3 style={{ fontSize: '0.98rem', margin: '0 0 0.4rem' }}>变更后条款（自 {effectiveDate || '生效日'} 起）</h3>
                <TermsEditor
                  value={termsDraft}
                  onChange={setTermsDraft}
                  services={services}
                  idPrefix="m4-change-terms"
                  disabled={submitting}
                />
              </div>
            )}

            {(kind !== 'AMEND') && (
              <div className="callout" style={{ marginTop: '0.5rem' }}>
                <span>本次为「{CHANGE_KIND_LABELS[kind]}」，无需填写新条款；提交后由对方在确认卡中核对将取消或恢复的日期。</span>
              </div>
            )}

            {allErrors.length > 0 && (
              <div className="callout warn" role="status" style={{ marginTop: '0.6rem' }}>
                <AlertTriangle size={16} aria-hidden="true" />
                <div>
                  <strong>提交前请修正：</strong>
                  <ul style={{ margin: '0.3rem 0 0 1.1rem', padding: 0 }}>
                    {allErrors.map((item) => (
                      <li key={item}>{item}</li>
                    ))}
                  </ul>
                </div>
              </div>
            )}

            {error && (
              <div className="callout danger" role="alert" style={{ marginTop: '0.6rem' }}>
                <AlertTriangle size={16} aria-hidden="true" />
                <span>{error}</span>
              </div>
            )}
            {notice && (
              <div className="callout" role="status" style={{ marginTop: '0.6rem' }}>
                <span>{notice}</span>
              </div>
            )}

            <div style={{ display: 'flex', gap: '0.5rem', justifyContent: 'flex-end', marginTop: '0.9rem', flexWrap: 'wrap' }}>
              <button type="button" className="btn" disabled={submitting} onClick={onClose}>
                取消
              </button>
              <button type="submit" className="btn btn-primary" disabled={!canSubmit}>
                <Send size={15} aria-hidden="true" />
                {submitting ? '提交中…' : '发起变更提议'}
              </button>
            </div>
          </>
        )}
      </form>
    </ModalDialog>
  );
}
