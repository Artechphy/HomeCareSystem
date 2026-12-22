import { useCallback, useEffect, useState } from 'react';
import { AlertTriangle, CheckCircle2, RefreshCw, ThumbsDown, ThumbsUp, XCircle } from 'lucide-react';
import type { ShellRuntimeContext } from '@shell/types/domain';
import { ModalDialog } from '@shell/components/ModalDialog';
import { ScheduleSummary } from './ScheduleSummary';
import type { ServiceOption } from './TermsEditor';
import {
  CHANGE_KIND_LABELS,
  CHANGE_STATUS_LABELS,
  changeStatusBadgeClass,
  describeError,
  errorCode,
  errorHttpStatus,
  formatDateTime,
  m4Api,
  termsSummary,
  userName,
} from './m4Api';
import type { ChangeView, ContractView, ScheduleView, TermsView } from './m4Api';

interface ConsentCardProps {
  ctx: ShellRuntimeContext;
  change: ChangeView;
  contract: ContractView;
  services: ServiceOption[];
  readOnly?: boolean;
  onChanged: () => Promise<void> | void;
  onFatalError?: (error: unknown) => void;
}

function previewTitle(kind: ChangeView['kind']): string {
  switch (kind) {
    case 'SIGN':
      return '签约后将生成的上门日期';
    case 'PAUSE':
    case 'TERMINATE':
      return '批准后将取消的上门日期';
    case 'LEAVE':
      return '请假将取消的上门日期';
    default:
      return '生效后将生成的上门日期';
  }
}

/**
 * 双方确认卡：展示一次待决（或历史）表决的全期排期、金额/条款、发起人与已投票人。
 * 确认前弹出二次提示；同意/拒绝后由后端在单事务内展开、占锁、生单或回滚。
 * 409 / 14003 时保留原提案并重新拉取预览，把冲突日期逐日列出。
 */
export function ConsentCard({
  ctx,
  change,
  contract,
  services,
  readOnly = false,
  onChanged,
  onFatalError,
}: ConsentCardProps) {
  const currentUserId = ctx.currentUser.userId;
  const [schedule, setSchedule] = useState<ScheduleView | null>(null);
  const [previewLoading, setPreviewLoading] = useState(false);
  const [previewError, setPreviewError] = useState('');
  const [previewKey, setPreviewKey] = useState(0);
  const [busy, setBusy] = useState<'approve' | 'reject' | null>(null);
  const [confirming, setConfirming] = useState<boolean | null>(null);
  const [actionError, setActionError] = useState('');
  const [actionNotice, setActionNotice] = useState('');

  const isPending = change.status === 'PENDING';
  const votes = change.votes ?? [];
  const myVote = votes.find((vote) => vote.actorId === currentUserId);
  const otherVotes = votes.filter((vote) => vote.actorId !== currentUserId);
  const bothVoted = votes.length >= 2;

  const loadPreview = useCallback(async () => {
    if (!isPending) {
      setSchedule(null);
      setPreviewError('');
      return;
    }
    setPreviewLoading(true);
    setPreviewError('');
    try {
      const res = await m4Api.previewChange(change.changeId);
      setSchedule(res.data);
    } catch (error) {
      setSchedule(null);
      setPreviewError(describeError(error));
    } finally {
      setPreviewLoading(false);
    }
  }, [change.changeId, isPending]);

  useEffect(() => {
    let cancelled = false;
    if (isPending) {
      setPreviewLoading(true);
      setPreviewError('');
      m4Api
        .previewChange(change.changeId)
        .then((res) => {
          if (!cancelled) setSchedule(res.data);
        })
        .catch((error) => {
          if (!cancelled) {
            setSchedule(null);
            setPreviewError(describeError(error));
          }
        })
        .finally(() => {
          if (!cancelled) setPreviewLoading(false);
        });
    } else {
      setSchedule(null);
      setPreviewError('');
    }
    setActionError('');
    setActionNotice('');
    return () => {
      cancelled = true;
    };
    // previewKey 触发手动重试
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [change.changeId, change.status, previewKey]);

  const handleDecide = async (approved: boolean) => {
    setConfirming(null);
    setBusy(approved ? 'approve' : 'reject');
    setActionError('');
    setActionNotice('');
    try {
      await m4Api.decide(change.changeId, approved);
      setActionNotice(approved ? '已确认同意，结果已生效或进入下一流程。' : '已提交拒绝。');
      ctx.notify(approved ? '已确认同意本次变动' : '已拒绝本次变动', approved ? 'success' : 'info');
      await onChanged();
      setPreviewKey((key) => key + 1);
    } catch (error) {
      const code = errorCode(error);
      const status = errorHttpStatus(error);
      if (status === 401 || status === 403) {
        onFatalError?.(error);
      }
      if (code === 14003) {
        setActionError(`${describeError(error)}。本次提议已保留，请核对下方冲突日期后调整或拒绝。`);
        setPreviewKey((key) => key + 1);
        await onChanged();
      } else if (code === 14002) {
        setActionError(`${describeError(error)}。状态已变化，已重新读取最新合同与变更记录。`);
        await onChanged();
        setPreviewKey((key) => key + 1);
      } else {
        setActionError(describeError(error));
      }
    } finally {
      setBusy(null);
    }
  };

  const terms: TermsView | null | undefined = change.terms;

  return (
    <article className="card" style={{ marginBottom: '0.8rem' }} aria-label={`${CHANGE_KIND_LABELS[change.kind]}表决（合同 ${contract.contractId}）`}>
      <div className="card-head" style={{ marginBottom: '0.4rem', flexWrap: 'wrap', gap: '0.5rem' }}>
        <h3 style={{ margin: 0, fontSize: '1.02rem' }}>
          {CHANGE_KIND_LABELS[change.kind] ?? change.kind} · 生效日 <span className="mono">{change.effectiveDate}</span>
        </h3>
        <span className={changeStatusBadgeClass(change.status)}>{CHANGE_STATUS_LABELS[change.status]}</span>
      </div>

      <p className="field-hint" style={{ marginTop: 0 }}>
        发起人 {userName(ctx, change.proposerId)} · 变更单号 <span className="mono">{change.changeId}</span>
        {change.kind === 'SIGN' ? ' · 首次签约，需双方确认' : ''}
      </p>
      {change.reason && (
        <p style={{ margin: '0.35rem 0' }}>
          <strong>说明：</strong>
          {change.reason}
        </p>
      )}
      {terms && (
        <div className="callout" style={{ marginBottom: '0.6rem' }}>
          <span>
            <strong>约定条款：</strong>
            {termsSummary(terms, new Map(services.map((service) => [service.serviceId, service.name])))}
          </span>
        </div>
      )}

      <div style={{ margin: '0.4rem 0 0.7rem' }}>
        <strong style={{ fontSize: '0.9rem' }}>
          已表决 {votes.length}/2
        </strong>
        <ul style={{ listStyle: 'none', padding: 0, margin: '0.35rem 0 0', display: 'grid', gap: '0.35rem' }}>
          {votes.map((vote) => (
            <li key={vote.actorId} style={{ display: 'flex', gap: '0.5rem', alignItems: 'center', flexWrap: 'wrap' }}>
              {vote.approved ? (
                <CheckCircle2 size={16} aria-hidden="true" color="var(--color-ok, #15803d)" />
              ) : (
                <XCircle size={16} aria-hidden="true" color="var(--color-danger, #b91c1c)" />
              )}
              <span>
                {userName(ctx, vote.actorId)} {vote.approved ? '已同意' : '已拒绝'}
              </span>
              <span className="field-hint" style={{ margin: 0 }}>
                {formatDateTime(vote.createdAt)}
              </span>
              {vote.actorId !== currentUserId && vote.approved && (
                <span className="badge badge-ok">对方已同意</span>
              )}
            </li>
          ))}
          {votes.length === 0 && <li className="field-hint">尚无表决记录。</li>}
        </ul>
      </div>

      {isPending && (
        <div style={{ marginBottom: '0.7rem' }}>
          {previewLoading && !schedule && (
            <p className="field-hint" role="status">
              正在核对生效后的全部上门日期与资源占用…
            </p>
          )}
          {previewLoading && schedule && (
            <p className="field-hint" role="status">
              正在重新核对排期…
            </p>
          )}
          {previewError && (
            <div className="callout danger" role="alert" style={{ marginBottom: '0.5rem' }}>
              <AlertTriangle size={16} aria-hidden="true" />
              <div>
                <p style={{ margin: '0 0 0.4rem' }}>无法读取排期预览：{previewError}</p>
                <button
                  type="button"
                  className="btn btn-sm"
                  disabled={previewLoading}
                  onClick={() => {
                    void loadPreview();
                    setPreviewKey((key) => key + 1);
                  }}
                >
                  <RefreshCw size={14} aria-hidden="true" /> 重新加载预览
                </button>
              </div>
            </div>
          )}
          {schedule && !previewError && <ScheduleSummary schedule={schedule} title={previewTitle(change.kind)} />}
        </div>
      )}

      {actionError && (
        <div className="callout danger" role="alert" style={{ marginBottom: '0.6rem' }}>
          <AlertTriangle size={16} aria-hidden="true" />
          <span>{actionError}</span>
        </div>
      )}
      {actionNotice && (
        <div className="callout" role="status" style={{ marginBottom: '0.6rem' }}>
          <CheckCircle2 size={16} aria-hidden="true" />
          <span>{actionNotice}</span>
        </div>
      )}

      {isPending && !readOnly && !myVote && (
        <div style={{ display: 'flex', gap: '0.5rem', flexWrap: 'wrap' }}>
          <button
            type="button"
            className="btn btn-primary"
            disabled={busy !== null}
            onClick={() => setConfirming(true)}
          >
            <ThumbsUp size={16} aria-hidden="true" />
            {busy === 'approve' ? '提交中…' : '核对无误，确认同意'}
          </button>
          <button
            type="button"
            className="btn btn-danger"
            disabled={busy !== null}
            onClick={() => setConfirming(false)}
          >
            <ThumbsDown size={16} aria-hidden="true" />
            {busy === 'reject' ? '提交中…' : '拒绝'}
          </button>
        </div>
      )}
      {isPending && !readOnly && myVote && (
        <div className="callout" role="status">
          <span>
            你已{myVote.approved ? '同意' : '拒绝'}本次提议，
            {bothVoted ? '双方均已表决，若结果为同意则由后端在同一事务内落地。' : '等待对方表决。'}
          </span>
          {bothVoted && (
            <button
              type="button"
              className="btn btn-sm"
              disabled={busy !== null}
              onClick={() => {
                void onChanged();
                setPreviewKey((key) => key + 1);
              }}
            >
              <RefreshCw size={14} aria-hidden="true" /> 刷新结果
            </button>
          )}
        </div>
      )}
      {isPending && readOnly && (
        <p className="field-hint">管理员只读：仅可查看条款、排期与双方表决进度，不能代替双方表决。</p>
      )}
      {!isPending && (
        <p className="field-hint" style={{ marginBottom: 0 }}>
          {change.status === 'ACCEPTED'
            ? '本次变动已获双方同意并已生效或已登记。'
            : '本次变动已被拒绝，合同保持原安排。'}
          {otherVotes.length > 0 && change.status === 'REJECTED' ? ' 原提议未产生任何排期或工单变动。' : ''}
        </p>
      )}

      <ModalDialog
        open={confirming !== null}
        title={confirming ? '确认同意本次变动？' : '确认拒绝本次变动？'}
        onClose={() => {
          if (busy === null) setConfirming(null);
        }}
      >
        <div role="alertdialog" aria-live="assertive">
          <p>
            {confirming
              ? `你将同意「${CHANGE_KIND_LABELS[change.kind]}」（生效日 ${change.effectiveDate}）。确认后后端会在同一事务内展开或取消对应日期的上门安排并占用/释放时间资源；任一天冲突则整批不生效并列出冲突日期。`
              : `你将拒绝「${CHANGE_KIND_LABELS[change.kind]}」（生效日 ${change.effectiveDate}）。拒绝后本次提议作废，合同维持原有安排。`}
          </p>
          {confirming && schedule && schedule.conflicts.length > 0 && (
            <div className="callout danger" role="alert">
              <AlertTriangle size={16} aria-hidden="true" />
              <span>
                当前预览已发现冲突日期：<span className="mono">{schedule.conflicts.map((c) => c.serviceDate).join('、')}</span>
                。同意将被整体回滚。
              </span>
            </div>
          )}
          <div style={{ display: 'flex', gap: '0.5rem', justifyContent: 'flex-end', marginTop: '0.9rem' }}>
            <button type="button" className="btn" disabled={busy !== null} onClick={() => setConfirming(null)}>
              取消
            </button>
            <button
              type="button"
              className={confirming ? 'btn btn-primary' : 'btn btn-danger'}
              disabled={busy !== null}
              onClick={() => {
                void handleDecide(Boolean(confirming));
              }}
            >
              {busy !== null ? '提交中…' : confirming ? '确认同意并提交' : '确认拒绝并提交'}
            </button>
          </div>
        </div>
      </ModalDialog>
    </article>
  );
}
