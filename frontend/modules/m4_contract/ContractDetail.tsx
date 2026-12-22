import { useCallback, useEffect, useMemo, useState } from 'react';
import {
  AlertTriangle,
  ArrowLeft,
  CalendarDays,
  FilePenLine,
  History,
  RefreshCw,
  UserCheck,
} from 'lucide-react';
import type { ShellRuntimeContext } from '@shell/types/domain';
import { ConsentCard } from './ConsentCard';
import { ChangeEditor } from './ChangeEditor';
import type { ServiceOption } from './TermsEditor';
import {
  CHANGE_KIND_LABELS,
  CHANGE_STATUS_LABELS,
  CONTRACT_STATUS_LABELS,
  OCCURRENCE_STATUS_LABELS,
  changeStatusBadgeClass,
  contractStatusBadgeClass,
  describeError,
  errorHttpStatus,
  formatDateTime,
  frequencySummary,
  m4Api,
  occurrenceStatusBadgeClass,
  termsSummary,
  todayInShanghai,
  userName,
} from './m4Api';
import type { ChangeView, ContractView, OccurrenceView } from './m4Api';

interface ContractDetailProps {
  ctx: ShellRuntimeContext;
  contract: ContractView;
  services: ServiceOption[];
  onRefreshContract: () => Promise<void> | void;
  onBack?: () => void;
}

function emptyScheduleReason(contract: ContractView, pendingCount: number): string {
  switch (contract.status) {
    case 'PAUSED':
      return '合同已暂停：暂停生效日及之后的上门安排已取消，恢复后按恢复版本重新排期。';
    case 'TERMINATED':
      return '合同已解除：解除生效日及之后尚未开始的工单已取消，不再安排后续上门。';
    case 'EXPIRED':
      return '合同已到期：合同止日之后的安排已结束，不再生成新的上门。';
    case 'PENDING_CONFIRM':
      return '合同尚未生效：需双方确认后才生成周期性上门安排。';
    default:
      if (pendingCount > 0) return '合同生效中，但当前有未决变动，相关日期可能正在等待双方表决。';
      return '合同生效中，但该期间暂无有效上门安排（可能已请假，或尚未到生效日）。';
  }
}

/**
 * 合同与周期日历：标题下先展示状态与日期，再列条款摘要；下方按日期定位发生项并可直接跳到 M3 工单。
 * 待决变动以确认卡呈现；变更记录保留全部历史（含已拒绝）。管理员只读。
 */
export function ContractDetail({ ctx, contract, services, onRefreshContract, onBack }: ContractDetailProps) {
  const { currentUser } = ctx;
  const readOnly = currentUser.role === 'ADMIN';
  const serviceMap = useMemo(
    () => new Map(services.map((service) => [service.serviceId, service.name])),
    [services]
  );

  const [occurrences, setOccurrences] = useState<OccurrenceView[]>([]);
  const [occurrencesTotal, setOccurrencesTotal] = useState(0);
  const [occLoading, setOccLoading] = useState(true);
  const [occError, setOccError] = useState('');
  const [changes, setChanges] = useState<ChangeView[]>([]);
  const [changesLoading, setChangesLoading] = useState(true);
  const [changesError, setChangesError] = useState('');
  const [dateFilter, setDateFilter] = useState('');
  const [tick, setTick] = useState(0);
  const [editorOpen, setEditorOpen] = useState(false);

  useEffect(() => {
    setDateFilter('');
  }, [contract.contractId]);

  useEffect(() => {
    let cancelled = false;
    setOccLoading(true);
    setOccError('');
    m4Api
      .listOccurrences(contract.contractId, { pageSize: 100 })
      .then((res) => {
        if (cancelled) return;
        setOccurrences(res.data.items);
        setOccurrencesTotal(res.data.total);
      })
      .catch((error) => {
        if (cancelled) return;
        setOccurrences([]);
        setOccurrencesTotal(0);
        setOccError(describeError(error));
      })
      .finally(() => {
        if (!cancelled) setOccLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [contract.contractId, tick]);

  useEffect(() => {
    let cancelled = false;
    setChangesLoading(true);
    setChangesError('');
    m4Api
      .listChanges(contract.contractId)
      .then((res) => {
        if (!cancelled) setChanges(res.data);
      })
      .catch((error) => {
        if (!cancelled) {
          setChanges([]);
          setChangesError(describeError(error));
        }
      })
      .finally(() => {
        if (!cancelled) setChangesLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [contract.contractId, tick]);

  const today = todayInShanghai();
  const pendingChanges = useMemo(
    () =>
      changes
        .filter((change) => change.status === 'PENDING')
        .slice()
        .sort((a, b) => {
          if (a.changeId === contract.pendingChangeId) return -1;
          if (b.changeId === contract.pendingChangeId) return 1;
          return a.effectiveDate.localeCompare(b.effectiveDate);
        }),
    [changes, contract.pendingChangeId]
  );
  const historyChanges = useMemo(
    () =>
      changes
        .filter((change) => change.status !== 'PENDING')
        .slice()
        .sort((a, b) => b.effectiveDate.localeCompare(a.effectiveDate)),
    [changes]
  );

  const visibleOccurrences = useMemo(
    () => (dateFilter ? occurrences.filter((item) => item.serviceDate === dateFilter) : occurrences),
    [dateFilter, occurrences]
  );
  const scheduledDates = useMemo(
    () =>
      Array.from(
        new Set(
          occurrences
            .filter((item) => item.status === 'SCHEDULED' && item.serviceDate >= today)
            .map((item) => item.serviceDate)
        )
      ).sort(),
    [occurrences, today]
  );
  const counts = {
    scheduled: occurrences.filter((item) => item.status === 'SCHEDULED').length,
    finished: occurrences.filter((item) => item.status === 'FINISHED').length,
    cancelled: occurrences.filter((item) => item.status === 'CANCELLED').length,
  };

  const reloadAll = useCallback(async () => {
    setTick((value) => value + 1);
    await onRefreshContract();
  }, [onRefreshContract]);

  const handleFatal = useCallback(
    (error: unknown) => {
      const status = errorHttpStatus(error);
      if (status === 401 || status === 403) {
        ctx.notify(describeError(error), 'error');
      }
    },
    [ctx]
  );

  const canProposeChange = !readOnly && (contract.status === 'ACTIVE' || contract.status === 'PAUSED');

  const locateOrder = (orderId: string) => {
    ctx.notify(`已切换到「统一工单与履约确认」，请按工单号 ${orderId} 定位处理`, 'info');
    ctx.navigate('m3-fulfillment-view');
  };

  return (
    <div>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: '0.6rem', flexWrap: 'wrap' }}>
        <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'center', flexWrap: 'wrap' }}>
          {onBack && (
            <button type="button" className="btn btn-sm" onClick={onBack}>
              <ArrowLeft size={15} aria-hidden="true" /> 返回合同列表
            </button>
          )}
          <h2 style={{ margin: 0, fontSize: '1.12rem' }}>
            合同 <span className="mono">{contract.contractId}</span>
          </h2>
          <span className={contractStatusBadgeClass(contract.status)}>
            {CONTRACT_STATUS_LABELS[contract.status] ?? contract.status}
          </span>
        </div>
        <button type="button" className="btn btn-sm" disabled={occLoading && changesLoading} onClick={() => void reloadAll()}>
          <RefreshCw size={14} aria-hidden="true" /> 刷新合同
        </button>
      </div>

      <div className="kpi-grid" style={{ margin: '0.8rem 0' }}>
        <div className="kpi-card">
          <div className="kpi-label">合同期（两端含）</div>
          <div className="kpi-value mono" style={{ fontSize: '1.05rem' }}>
            {contract.startDate} 至 {contract.endDate}
          </div>
          <div className="kpi-foot">当前条款版本 v{contract.versionNo} · 计划 {contract.planId}</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-label">双方</div>
          <div className="kpi-value" style={{ fontSize: '0.95rem' }}>
            老人：{userName(ctx, contract.elderId)}
          </div>
          <div className="kpi-foot">劳务：{userName(ctx, contract.workerId)}</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-label">固定约定</div>
          <div className="kpi-value" style={{ fontSize: '1rem' }}>
            {frequencySummary(contract.terms)} {contract.terms.startTime}–{contract.terms.endTime}
          </div>
          <div className="kpi-foot">{termsSummary(contract.terms, serviceMap)}</div>
        </div>
      </div>

      {contract.status === 'PENDING_CONFIRM' && (
        <div className="callout warn" role="status" style={{ marginBottom: '0.8rem' }}>
          <UserCheck size={16} aria-hidden="true" />
          <span>合同尚未生效：双方均同意签约后才生成上门安排并占用时间资源；任一方拒绝则本次签约作废。</span>
        </div>
      )}

      {(occError || changesError) && (
        <div className="callout danger" role="alert" style={{ marginBottom: '0.8rem' }}>
          <AlertTriangle size={16} aria-hidden="true" />
          <div>
            {occError && <p style={{ margin: '0 0 0.3rem' }}>发生项读取失败：{occError}</p>}
            {changesError && <p style={{ margin: '0 0 0.3rem' }}>变更记录读取失败：{changesError}</p>}
            <button type="button" className="btn btn-sm" onClick={() => void reloadAll()}>
              <RefreshCw size={14} aria-hidden="true" /> 重试
            </button>
          </div>
        </div>
      )}

      {/* 待决变动：确认卡 */}
      {(changesLoading || pendingChanges.length > 0) && (
        <section style={{ marginBottom: '1rem' }} aria-label="待决变动">
          <h3 style={{ fontSize: '1.02rem', margin: '0 0 0.5rem' }}>待决表决（{pendingChanges.length}）</h3>
          {changesLoading && pendingChanges.length === 0 && (
            <p className="field-hint" role="status">
              正在读取待决变动…
            </p>
          )}
          {pendingChanges.map((change) => (
            <ConsentCard
              key={`${change.changeId}-${change.status}-${tick}`}
              ctx={ctx}
              change={change}
              contract={contract}
              services={services}
              readOnly={readOnly}
              onChanged={reloadAll}
              onFatalError={handleFatal}
            />
          ))}
        </section>
      )}

      {/* 周期日历 */}
      <section className="card" style={{ marginBottom: '1rem' }} aria-label="周期日历">
        <div className="card-head" style={{ flexWrap: 'wrap', gap: '0.5rem' }}>
          <h3 style={{ margin: 0, fontSize: '1.02rem' }}>
            <CalendarDays size={16} aria-hidden="true" /> 周期日历与发生项
          </h3>
          <div style={{ display: 'flex', gap: '0.4rem', alignItems: 'center', flexWrap: 'wrap' }}>
            <label htmlFor="m4-occ-date" className="field-hint" style={{ margin: 0 }}>
              按日期定位
            </label>
            <input
              id="m4-occ-date"
              type="date"
              value={dateFilter}
              onChange={(event) => setDateFilter(event.target.value)}
              style={{ maxWidth: 170 }}
            />
            {dateFilter && (
              <button type="button" className="btn btn-sm" onClick={() => setDateFilter('')}>
                清除日期
              </button>
            )}
          </div>
        </div>

        <p className="field-hint" style={{ marginTop: 0 }}>
          共 {occurrencesTotal} 条{occurrencesTotal > occurrences.length ? `（当前仅显示最近 ${occurrences.length} 条）` : ''}：已排期{' '}
          {counts.scheduled} · 已完成 {counts.finished} · 已取消 {counts.cancelled}
          {dateFilter ? ` · 所选日期 ${dateFilter} 共 ${visibleOccurrences.length} 条` : ''}
        </p>

        {occLoading && occurrences.length === 0 && (
          <div aria-busy="true" aria-live="polite">
            <p className="field-hint">正在加载周期日历…</p>
            <div style={{ display: 'grid', gap: '0.4rem' }}>
              <div style={{ height: 38, borderRadius: 8, background: 'var(--color-border, #e2e8f0)' }} />
              <div style={{ height: 38, borderRadius: 8, background: 'var(--color-border, #e2e8f0)', opacity: 0.7 }} />
              <div style={{ height: 38, borderRadius: 8, background: 'var(--color-border, #e2e8f0)', opacity: 0.45 }} />
            </div>
          </div>
        )}

        {!occLoading && visibleOccurrences.length === 0 && (
          <div className="callout" role="status">
            <span>{dateFilter ? `所选日期 ${dateFilter} 没有发生项记录。` : emptyScheduleReason(contract, pendingChanges.length)}</span>
          </div>
        )}

        {visibleOccurrences.length > 0 && (
          <div className="table-wrapper">
            <table className="data-table">
              <caption className="field-hint">点击工单号可跳转到 M3 统一工单页继续查看或处理</caption>
              <thead>
                <tr>
                  <th scope="col">日期</th>
                  <th scope="col">状态</th>
                  <th scope="col">工单</th>
                  <th scope="col">发生项</th>
                </tr>
              </thead>
              <tbody>
                {visibleOccurrences.map((item) => (
                  <tr key={item.visitId}>
                    <td className="mono">{item.serviceDate}</td>
                    <td>
                      <span className={occurrenceStatusBadgeClass(item.status)}>
                        {OCCURRENCE_STATUS_LABELS[item.status] ?? item.status}
                      </span>
                    </td>
                    <td>
                      {item.orderId ? (
                        <button type="button" className="btn btn-sm" onClick={() => locateOrder(item.orderId ?? '')}>
                          工单 <span className="mono">{item.orderId}</span>
                        </button>
                      ) : (
                        <span className="field-hint">未生成工单</span>
                      )}
                    </td>
                    <td className="mono field-hint">{item.visitId}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>

      {/* 变更记录 */}
      <section className="card" style={{ marginBottom: '1rem' }} aria-label="变更记录">
        <div className="card-head" style={{ flexWrap: 'wrap', gap: '0.5rem' }}>
          <h3 style={{ margin: 0, fontSize: '1.02rem' }}>
            <History size={16} aria-hidden="true" /> 变更记录（{changes.length}）
          </h3>
          {canProposeChange && (
            <button type="button" className="btn btn-primary btn-sm" onClick={() => setEditorOpen(true)}>
              <FilePenLine size={15} aria-hidden="true" /> 发起变更（改约 / 暂停 / 恢复 / 请假 / 解除）
            </button>
          )}
        </div>
        {changesLoading && changes.length === 0 && <p className="field-hint">正在读取变更记录…</p>}
        {!changesLoading && changes.length === 0 && !changesError && (
          <p className="field-hint">暂无变更记录。</p>
        )}
        {historyChanges.length > 0 && (
          <ul style={{ listStyle: 'none', padding: 0, margin: 0, display: 'grid', gap: '0.5rem' }}>
            {historyChanges.map((change) => (
              <li key={change.changeId} style={{ border: '1px solid var(--color-border, #e2e8f0)', borderRadius: 10, padding: '0.55rem 0.7rem' }}>
                <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'center', flexWrap: 'wrap' }}>
                  <strong>{CHANGE_KIND_LABELS[change.kind] ?? change.kind}</strong>
                  <span className={changeStatusBadgeClass(change.status)}>
                    {CHANGE_STATUS_LABELS[change.status] ?? change.status}
                  </span>
                  <span className="field-hint" style={{ margin: 0 }}>
                    生效日 <span className="mono">{change.effectiveDate}</span> · 发起人 {userName(ctx, change.proposerId)}
                  </span>
                </div>
                {change.reason && <p style={{ margin: '0.3rem 0 0' }}>{change.reason}</p>}
                {change.terms && (
                  <p className="field-hint" style={{ margin: '0.3rem 0 0' }}>
                    变更后条款：{termsSummary(change.terms, serviceMap)}
                  </p>
                )}
                <p className="field-hint" style={{ margin: '0.3rem 0 0' }}>
                  表决：
                  {(change.votes ?? []).length === 0
                    ? '无记录'
                    : change.votes
                        .map((vote) => `${userName(ctx, vote.actorId)} ${vote.approved ? '同意' : '拒绝'}（${formatDateTime(vote.createdAt)}）`)
                        .join('；')}
                </p>
              </li>
            ))}
          </ul>
        )}
      </section>

      <ChangeEditor
        open={editorOpen}
        ctx={ctx}
        contract={contract}
        services={services}
        scheduledDates={scheduledDates}
        onClose={() => setEditorOpen(false)}
        onProposed={() => reloadAll()}
        onFatalError={handleFatal}
      />
    </div>
  );
}
