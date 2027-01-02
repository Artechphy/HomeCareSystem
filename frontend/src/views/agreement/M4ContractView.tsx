import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertTriangle,
  CalendarSearch,
  ChevronLeft,
  ChevronRight,
  FilePlus2,
  FileText,
  RefreshCw,
  Send,
} from 'lucide-react';
import { m1Api, setAuthToken } from '@/api/client';
import type { ShellRuntimeContext } from '@/types/domain';
import { ContractDetail } from './ContractDetail';
import { PayrollList } from './PayrollList';
import { ScheduleSummary } from './ScheduleSummary';
import { TermsEditor, emptyTermsDraft, toTermsInput, validateTermsDraft } from './TermsEditor';
import type { ServiceOption, TermsDraft } from './TermsEditor';
import {
  CONTRACT_STATUS_LABELS,
  contractStatusBadgeClass,
  describeError,
  errorHttpStatus,
  frequencySummary,
  formatMoney,
  m4Api,
  newRequestId,
  termsSummary,
  todayInShanghai,
  userName,
} from './m4Api';
import type { ContractStatus, ContractView, ScheduleView } from './m4Api';

type TabKey = 'contracts' | 'propose' | 'payroll';

function defaultRouteForRole(role: ShellRuntimeContext['currentUser']['role']): string {
  if (role === 'ELDER') return 'm1-elder-hall';
  if (role === 'WORKER') return 'm1-worker-desk';
  return 'm1-admin-console';
}

const CONTRACT_PAGE_SIZE = 10;

/**
 * M4 长期合同与周期薪资主视图（老人 / 劳务 / 管理员共用一条路由，按角色切换工作面）。
 * 数据全部来自真实后端 /api/m4；请求失败如实展示错误码与 traceId，不伪造成功。
 * 切换用户时清空全部现场数据并忽略旧请求响应（seq / uid 校验）。
 */
export function M4ContractView({ ctx }: { ctx: ShellRuntimeContext }) {
  const { currentUser } = ctx;
  const userId = currentUser.userId;
  const isElder = currentUser.role === 'ELDER';
  const isWorker = currentUser.role === 'WORKER';
  const isAdmin = currentUser.role === 'ADMIN';
  const partyRole = isElder || isWorker;

  const uidRef = useRef(userId);
  uidRef.current = userId;

  const tabs = useMemo(() => {
    const base: { key: TabKey; label: string }[] = [
      { key: 'contracts', label: isAdmin ? '合同总览' : '我的合同' },
    ];
    if (partyRole) base.push({ key: 'propose', label: '发起签约' });
    base.push({ key: 'payroll', label: isAdmin ? '周期薪资与月末核算' : '周期薪资' });
    return base;
  }, [isAdmin, partyRole]);

  const [tab, setTab] = useState<TabKey>(() =>
    ctx.routeParams?.tab === 'payroll' ? 'payroll' : 'contracts'
  );

  useEffect(() => {
    if (ctx.routeParams?.tab === 'payroll') {
      setTab('payroll');
    } else if (ctx.routeParams?.tab === 'propose' && partyRole) {
      setTab('propose');
    } else if (ctx.routeParams?.tab === 'contracts') {
      setTab('contracts');
    }
  }, [ctx.routeParams?.tab, partyRole]);

  // 基础数据
  const [services, setServices] = useState<ServiceOption[]>([]);
  const [servicesError, setServicesError] = useState('');

  // 合同列表
  const [contracts, setContracts] = useState<ContractView[]>([]);
  const [contractsTotal, setContractsTotal] = useState(0);
  const [contractsPage, setContractsPage] = useState(1);
  const [contractsLoading, setContractsLoading] = useState(true);
  const [contractsError, setContractsError] = useState('');
  const [statusFilter, setStatusFilter] = useState<ContractStatus | ''>('');
  const [listTick, setListTick] = useState(0);

  // 合同详情
  const [selectedContractId, setSelectedContractId] = useState<string | null>(null);
  const [selectedContract, setSelectedContract] = useState<ContractView | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);
  const [detailError, setDetailError] = useState('');
  const [detailTick, setDetailTick] = useState(0);

  // 管理员月末核算可选合同（管理员全量）
  const [payrollContracts, setPayrollContracts] = useState<ContractView[]>([]);

  // 发起签约
  const [counterpartyId, setCounterpartyId] = useState('');
  const [startDate, setStartDate] = useState('');
  const [endDate, setEndDate] = useState('');
  const [renewedFrom, setRenewedFrom] = useState('');
  const [termsDraft, setTermsDraft] = useState<TermsDraft>(() => emptyTermsDraft());
  const [preview, setPreview] = useState<ScheduleView | null>(null);
  const [previewKeyAt, setPreviewKeyAt] = useState('');
  const [previewLoading, setPreviewLoading] = useState(false);
  const [previewError, setPreviewError] = useState('');
  const [proposing, setProposing] = useState(false);
  const [proposeError, setProposeError] = useState('');
  const [requestId, setRequestId] = useState(() => newRequestId());

  const today = todayInShanghai();

  const resetProposeForm = useCallback(() => {
    setCounterpartyId('');
    setStartDate('');
    setEndDate('');
    setRenewedFrom('');
    setTermsDraft(emptyTermsDraft());
    setPreview(null);
    setPreviewKeyAt('');
    setPreviewError('');
    setProposeError('');
  }, []);

  // 切人：仅在 userId 真正变化时清空现场数据并回到合同列表，避免首次挂载覆盖 routeParams.tab
  const prevUserIdRef = useRef(userId);
  useEffect(() => {
    if (prevUserIdRef.current === userId) {
      return;
    }
    prevUserIdRef.current = userId;
    setTab('contracts');
    setContracts([]);
    setContractsTotal(0);
    setContractsPage(1);
    setContractsError('');
    setSelectedContractId(null);
    setSelectedContract(null);
    setDetailError('');
    setServicesError('');
    setPayrollContracts([]);
    resetProposeForm();
    setListTick((value) => value + 1);
    // resetProposeForm 是稳定回调
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [userId]);

  const clearAll = useCallback(() => {
    setContracts([]);
    setContractsTotal(0);
    setContractsError('');
    setSelectedContractId(null);
    setSelectedContract(null);
    setDetailError('');
  }, []);

  const handleFatal = useCallback(
    (error: unknown): string => {
      const desc = describeError(error);
      const status = errorHttpStatus(error);
      if (status === 401 || status === 403) {
        clearAll();
        if (status === 401) setAuthToken(null);
        ctx.notify(desc, 'error');
        ctx.navigate(defaultRouteForRole(ctx.currentUser.role));
      }
      return desc;
    },
    [clearAll, ctx]
  );
  const fatalRef = useRef(handleFatal);
  fatalRef.current = handleFatal;

  // 服务目录（三角色均有 m1:service:read；失败时回退到壳内演示目录并如实提示）
  useEffect(() => {
    let cancelled = false;
    setServicesError('');
    m1Api
      .fetchServices({ isActive: true })
      .then((res) => {
        if (cancelled) return;
        setServices(
          res.data.items.map((item) => ({
            serviceId: item.serviceId,
            name: item.name,
          }))
        );
      })
      .catch((error) => {
        if (cancelled) return;
        const fallback = ctx.db.serviceItems
          .filter((item) => item.isActive)
          .map((item) => ({ serviceId: item.serviceId, name: item.name }));
        setServices(fallback);
        setServicesError(`${describeError(error)}（已回退到本地演示服务目录，共 ${fallback.length} 项）`);
      });
    return () => {
      cancelled = true;
    };
    // 仅随用户切换重新拉取
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [userId]);

  // 合同列表
  useEffect(() => {
    let cancelled = false;
    setContractsLoading(true);
    setContractsError('');
    m4Api
      .listContracts({ status: statusFilter, page: contractsPage, pageSize: CONTRACT_PAGE_SIZE })
      .then((res) => {
        if (cancelled) return;
        setContracts(res.data.items);
        setContractsTotal(res.data.total);
      })
      .catch((error) => {
        if (cancelled) return;
        setContracts([]);
        setContractsTotal(0);
        setContractsError(fatalRef.current(error));
      })
      .finally(() => {
        if (!cancelled) setContractsLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [contractsPage, statusFilter, listTick, userId]);

  useEffect(() => {
    setContractsPage(1);
  }, [statusFilter]);

  // 管理员：月末核算下拉所需的合同池
  useEffect(() => {
    if (!isAdmin) {
      setPayrollContracts([]);
      return;
    }
    let cancelled = false;
    m4Api
      .listContracts({ page: 1, pageSize: 100 })
      .then((res) => {
        if (!cancelled) setPayrollContracts(res.data.items);
      })
      .catch(() => {
        if (!cancelled) setPayrollContracts([]);
      });
    return () => {
      cancelled = true;
    };
  }, [isAdmin, listTick, userId]);

  // 合同详情
  useEffect(() => {
    if (!selectedContractId) {
      setSelectedContract(null);
      setDetailLoading(false);
      setDetailError('');
      return;
    }
    let cancelled = false;
    setDetailLoading(true);
    setDetailError('');
    m4Api
      .getContract(selectedContractId)
      .then((res) => {
        if (cancelled) return;
        setSelectedContract(res.data);
        setContracts((prev) =>
          prev.map((item) => (item.contractId === res.data.contractId ? res.data : item))
        );
      })
      .catch((error) => {
        if (cancelled) return;
        setSelectedContract(null);
        setDetailError(fatalRef.current(error));
      })
      .finally(() => {
        if (!cancelled) setDetailLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [selectedContractId, detailTick, userId]);

  const refreshSelected = useCallback(() => {
    setDetailTick((value) => value + 1);
    setListTick((value) => value + 1);
  }, []);

  // 发起签约：对方候选（来自壳内演示用户表，按角色与在职状态过滤）
  const oppositeRole = isElder ? 'WORKER' : 'ELDER';
  const counterparties = useMemo(
    () => ctx.db.users.filter((user) => user.role === oppositeRole && user.status === 'ACTIVE'),
    [ctx.db.users, oppositeRole]
  );

  useEffect(() => {
    if (counterpartyId && counterparties.some((user) => user.userId === counterpartyId)) return;
    if (counterparties.length > 0) {
      setCounterpartyId(counterparties[0].userId);
    } else if (counterpartyId) {
      setCounterpartyId('');
    }
  }, [counterparties, counterpartyId]);

  // 草稿变化后重建幂等请求标识：不改内容重试沿用同一标识，改内容则使用新标识
  useEffect(() => {
    setRequestId(newRequestId());
  }, [counterpartyId, startDate, endDate, renewedFrom, termsDraft]);

  // 续约候选：与所选对方之间的既有合同
  const renewOptions = useMemo(() => {
    const elderId = isElder ? userId : counterpartyId;
    const workerId = isWorker ? userId : counterpartyId;
    return contracts.filter(
      (contract) => contract.elderId === elderId && contract.workerId === workerId
    );
  }, [contracts, counterpartyId, isElder, isWorker, userId]);

  useEffect(() => {
    if (!renewedFrom) return;
    if (!renewOptions.some((contract) => contract.contractId === renewedFrom)) setRenewedFrom('');
  }, [renewedFrom, renewOptions]);

  const termsErrors = validateTermsDraft(termsDraft);
  const proposalErrors: string[] = [];
  if (partyRole) {
    if (!counterpartyId) proposalErrors.push('请选择合同对方（当前没有可选的对方账号）');
    if (!startDate) {
      proposalErrors.push('请选择合同起日');
    } else if (startDate < today) {
      proposalErrors.push(`合同起日不得早于今天（${today}，Asia/Shanghai）`);
    }
    if (!endDate) {
      proposalErrors.push('请选择合同止日');
    } else if (startDate && endDate < startDate) {
      proposalErrors.push('合同止日不得早于合同起日');
    }
    if (renewedFrom) {
      const original = renewOptions.find((contract) => contract.contractId === renewedFrom);
      if (original && startDate && startDate <= original.endDate) {
        proposalErrors.push(`续约的新合同起日须晚于原合同止日 ${original.endDate}`);
      }
    }
    proposalErrors.push(...termsErrors);
  }

  const previewKey = JSON.stringify({ counterpartyId, startDate, endDate, renewedFrom: renewedFrom || null, termsDraft });
  const previewFresh = preview !== null && previewKeyAt === previewKey;
  const canSubmitProposal =
    partyRole && !proposing && proposalErrors.length === 0 && previewFresh && (preview?.windows.length ?? 0) > 0;

  const runPreview = async () => {
    if (!partyRole || proposalErrors.length > 0) return;
    const uid = userId;
    setPreviewLoading(true);
    setPreviewError('');
    try {
      const res = await m4Api.preview({
        counterpartyId,
        requestId,
        startDate,
        endDate,
        terms: toTermsInput(termsDraft),
        renewedFrom: renewedFrom || null,
      });
      if (uidRef.current !== uid) return;
      setPreview(res.data);
      setPreviewKeyAt(previewKey);
    } catch (error) {
      if (uidRef.current !== uid) return;
      setPreview(null);
      setPreviewKeyAt('');
      setPreviewError(handleFatal(error));
    } finally {
      if (uidRef.current === uid) setPreviewLoading(false);
    }
  };

  const submitProposal = async () => {
    if (!canSubmitProposal) return;
    const uid = userId;
    setProposing(true);
    setProposeError('');
    try {
      const res = await m4Api.propose({
        counterpartyId,
        requestId,
        startDate,
        endDate,
        terms: toTermsInput(termsDraft),
        renewedFrom: renewedFrom || null,
      });
      if (uidRef.current !== uid) return;
      ctx.notify('合同已发起，等待对方核对并确认', 'success');
      resetProposeForm();
      setContractsPage(1);
      setListTick((value) => value + 1);
      setSelectedContractId(res.data.contractId);
      setSelectedContract(res.data);
      setTab('contracts');
    } catch (error) {
      if (uidRef.current !== uid) return;
      setProposeError(handleFatal(error));
      setListTick((value) => value + 1);
    } finally {
      if (uidRef.current === uid) setProposing(false);
    }
  };

  const title = isElder
    ? '老人端 · 长期合同'
    : isWorker
      ? '劳务端 · 长期合同'
      : '管理端 · 长期合同与周期薪资';
  const subtitle = isElder
    ? '与固定劳务协商周期上门条款、双方确认后生效；查看每期上门日历与请假/暂停/改约表决'
    : isWorker
      ? '与固定老人签订长期合同、核对排期并确认变动；查看按月固定薪资账单'
      : '查看全部合同的周期排期与表决留痕，按时核算月度固定薪资并做一次性最终复核';

  const totalPages = Math.max(1, Math.ceil(contractsTotal / CONTRACT_PAGE_SIZE));

  const selectContract = (contract: ContractView) => {
    setSelectedContractId(contract.contractId);
    setSelectedContract(contract);
  };

  return (
    <div>
      <div className="page-header">
        <div>
          <h1>{title}</h1>
          <p className="page-subtitle">{subtitle}</p>
        </div>
        <button
          type="button"
          className="btn"
          disabled={contractsLoading}
          onClick={() => {
            setListTick((value) => value + 1);
            if (selectedContractId) setDetailTick((value) => value + 1);
          }}
        >
          <RefreshCw size={16} aria-hidden="true" />
          {contractsLoading ? '刷新中…' : '刷新'}
        </button>
      </div>

      <div role="tablist" aria-label="长期合同功能分区" style={{ display: 'flex', gap: '0.5rem', flexWrap: 'wrap', marginBottom: '0.9rem' }}>
        {tabs.map((item) => (
          <button
            key={item.key}
            type="button"
            role="tab"
            aria-selected={tab === item.key}
            className={tab === item.key ? 'btn btn-primary btn-sm' : 'btn btn-sm'}
            onClick={() => setTab(item.key)}
          >
            {item.label}
          </button>
        ))}
      </div>

      {servicesError && (
        <div className="callout warn" role="status" style={{ marginBottom: '0.8rem' }}>
          <AlertTriangle size={16} aria-hidden="true" />
          <span>服务目录读取异常：{servicesError}</span>
        </div>
      )}

      {/* ------------------------------ 合同列表 / 详情 */}
      {tab === 'contracts' && (
        <div role="tabpanel" aria-label="合同与周期日历">
          {selectedContractId ? (
            <div>
              {detailLoading && selectedContract && (
                <p className="field-hint" role="status" style={{ marginTop: 0 }}>
                  正在刷新合同 {selectedContractId}…
                </p>
              )}
              {!selectedContract && detailLoading && (
                <div aria-busy="true" aria-live="polite">
                  <p className="field-hint">正在加载合同详情…</p>
                  <div style={{ height: 120, borderRadius: 10, background: 'var(--color-border, #e2e8f0)', marginBottom: '0.5rem' }} />
                  <div style={{ height: 180, borderRadius: 10, background: 'var(--color-border, #e2e8f0)', opacity: 0.6 }} />
                </div>
              )}
              {!selectedContract && !detailLoading && detailError && (
                <div className="callout danger" role="alert">
                  <AlertTriangle size={16} aria-hidden="true" />
                  <div>
                    <p style={{ margin: '0 0 0.4rem' }}>无法读取合同 {selectedContractId}：{detailError}</p>
                    <div style={{ display: 'flex', gap: '0.5rem', flexWrap: 'wrap' }}>
                      <button type="button" className="btn btn-sm" onClick={() => setDetailTick((value) => value + 1)}>
                        <RefreshCw size={14} aria-hidden="true" /> 重试
                      </button>
                      <button type="button" className="btn btn-sm" onClick={() => setSelectedContractId(null)}>
                        返回合同列表
                      </button>
                    </div>
                  </div>
                </div>
              )}
              {selectedContract && (
                <ContractDetail
                  key={`${userId}-${selectedContract.contractId}`}
                  ctx={ctx}
                  contract={selectedContract}
                  services={services}
                  onRefreshContract={refreshSelected}
                  onBack={() => setSelectedContractId(null)}
                />
              )}
            </div>
          ) : (
            <div>
              <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'flex-end', flexWrap: 'wrap', marginBottom: '0.8rem' }}>
                <div className="field" style={{ margin: 0, minWidth: 180 }}>
                  <label htmlFor="m4-contract-status">合同状态筛选</label>
                  <select
                    id="m4-contract-status"
                    value={statusFilter}
                    onChange={(event) => setStatusFilter(event.target.value as ContractStatus | '')}
                  >
                    <option value="">全部状态</option>
                    <option value="PENDING_CONFIRM">待双方确认</option>
                    <option value="ACTIVE">生效中</option>
                    <option value="PAUSED">已暂停</option>
                    <option value="TERMINATED">已解除</option>
                    <option value="EXPIRED">已到期</option>
                  </select>
                </div>
                <span className="field-hint" style={{ margin: 0 }}>
                  共 {contractsTotal} 份合同 · 第 {contractsPage}/{totalPages} 页
                </span>
              </div>

              {contractsError && (
                <div className="callout danger" role="alert" style={{ marginBottom: '0.8rem' }}>
                  <AlertTriangle size={16} aria-hidden="true" />
                  <div>
                    <p style={{ margin: '0 0 0.4rem' }}>无法读取合同列表：{contractsError}</p>
                    <button type="button" className="btn btn-sm" disabled={contractsLoading} onClick={() => setListTick((value) => value + 1)}>
                      <RefreshCw size={14} aria-hidden="true" /> 重试
                    </button>
                  </div>
                </div>
              )}

              {contractsLoading && contracts.length === 0 && (
                <div aria-busy="true" aria-live="polite">
                  <p className="field-hint">正在加载长期合同…</p>
                  <div className="grid-2">
                    <div style={{ height: 140, borderRadius: 12, background: 'var(--color-border, #e2e8f0)' }} />
                    <div style={{ height: 140, borderRadius: 12, background: 'var(--color-border, #e2e8f0)', opacity: 0.6 }} />
                  </div>
                </div>
              )}

              {!contractsLoading && contracts.length === 0 && !contractsError && (
                <div className="callout" role="status">
                  <FileText size={16} aria-hidden="true" />
                  <span>
                    {isAdmin
                      ? '暂无符合条件的合同。'
                      : '暂无与你相关的长期合同。可切换到「发起签约」填写对方、周期条款与固定月薪发起一份新合同。'}
                  </span>
                </div>
              )}

              {contracts.length > 0 && (
                <div className="grid-2">
                  {contracts.map((contract) => (
                    <article key={contract.contractId} className="card" aria-label={`合同 ${contract.contractId}`}>
                      <div className="card-head" style={{ marginBottom: '0.4rem', flexWrap: 'wrap', gap: '0.4rem' }}>
                        <h3 style={{ margin: 0, fontSize: '1.02rem' }}>
                          合同 <span className="mono">{contract.contractId}</span>
                        </h3>
                        <span className={contractStatusBadgeClass(contract.status)}>
                          {CONTRACT_STATUS_LABELS[contract.status] ?? contract.status}
                        </span>
                      </div>
                      <p className="field-hint" style={{ marginTop: 0 }}>
                        {contract.startDate} 至 {contract.endDate}（两端含）· 条款版本 v{contract.versionNo}
                      </p>
                      <p style={{ margin: '0.3rem 0' }}>
                        老人 {userName(ctx, contract.elderId)} · 劳务 {userName(ctx, contract.workerId)}
                      </p>
                      <p style={{ margin: '0.3rem 0' }}>
                        <strong>{frequencySummary(contract.terms)}</strong> {contract.terms.startTime}–{contract.terms.endTime} ·{' '}
                        {formatMoney(contract.terms.monthlySalary)}/月
                      </p>
                      <p className="field-hint" style={{ margin: '0.3rem 0' }}>
                        {termsSummary(contract.terms, new Map(services.map((service) => [service.serviceId, service.name])))}
                      </p>
                      {contract.pendingChangeId && (
                        <p style={{ margin: '0.3rem 0' }}>
                          <span className="badge badge-warn">有待决表决 · 需双方确认</span>
                        </p>
                      )}
                      <button type="button" className="btn btn-primary btn-sm" onClick={() => selectContract(contract)}>
                        查看合同与周期日历
                      </button>
                    </article>
                  ))}
                </div>
              )}

              {totalPages > 1 && (
                <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'center', justifyContent: 'center', marginTop: '0.8rem' }}>
                  <button
                    type="button"
                    className="btn btn-sm"
                    disabled={contractsLoading || contractsPage <= 1}
                    onClick={() => setContractsPage((value) => Math.max(1, value - 1))}
                  >
                    <ChevronLeft size={14} aria-hidden="true" /> 上一页
                  </button>
                  <span className="field-hint" style={{ margin: 0 }}>
                    第 {contractsPage} / {totalPages} 页
                  </span>
                  <button
                    type="button"
                    className="btn btn-sm"
                    disabled={contractsLoading || contractsPage >= totalPages}
                    onClick={() => setContractsPage((value) => Math.min(totalPages, value + 1))}
                  >
                    下一页 <ChevronRight size={14} aria-hidden="true" />
                  </button>
                </div>
              )}
            </div>
          )}
        </div>
      )}

      {/* ------------------------------ 发起签约 */}
      {tab === 'propose' && partyRole && (
        <div role="tabpanel" aria-label="发起签约">
          <section className="card" style={{ marginBottom: '1rem' }}>
            <div className="card-head" style={{ marginBottom: '0.4rem' }}>
              <h2 style={{ margin: 0, fontSize: '1.02rem' }}>
                <FilePlus2 size={16} aria-hidden="true" /> 协商并发起长期服务合同
              </h2>
            </div>
            <p className="field-hint" style={{ marginTop: 0 }}>
              双方固定：{isElder ? '你作为老人选择提供服务的劳务人员' : '你作为劳务选择接受服务的老人'}。起止日期两端含，起日不早于今天（
              {today}）；先预览排期再发起，零次上门不能签约。发起后由对方核对全部日期并确认，双方均同意才生效并生成工单。
            </p>

            <div className="form-row-2">
              <div className="field">
                <label htmlFor="m4-propose-counterparty">合同对方（{isElder ? '劳务人员' : '老人'}）</label>
                <select
                  id="m4-propose-counterparty"
                  value={counterpartyId}
                  disabled={proposing || previewLoading}
                  onChange={(event) => {
                    setCounterpartyId(event.target.value);
                    setRenewedFrom('');
                  }}
                >
                  {counterparties.length === 0 && <option value="">暂无可选对方</option>}
                  {counterparties.map((user) => (
                    <option key={user.userId} value={user.userId}>
                      {user.name}（{user.userId}）{user.availableSummary ? ` · ${user.availableSummary}` : ''}
                    </option>
                  ))}
                </select>
                <p className="field-hint">对方账号来自平台演示用户目录（仅列出在职的同角色相对方）。</p>
              </div>
              <div className="field">
                <label htmlFor="m4-propose-renew">续约自原合同（可选）</label>
                <select
                  id="m4-propose-renew"
                  value={renewedFrom}
                  disabled={proposing || previewLoading}
                  onChange={(event) => setRenewedFrom(event.target.value)}
                >
                  <option value="">新签合同（不续约）</option>
                  {renewOptions.map((contract) => (
                    <option key={contract.contractId} value={contract.contractId}>
                      {contract.contractId}（{contract.startDate} 至 {contract.endDate}，
                      {CONTRACT_STATUS_LABELS[contract.status] ?? contract.status}）
                    </option>
                  ))}
                </select>
                <p className="field-hint">
                  {renewedFrom
                    ? '续约须为同一对老人与劳务，新合同起日必须晚于原合同止日；原合同保持不变。'
                    : '续约会另建一份新合同并指向原合同；否则为新签。'}
                </p>
              </div>
            </div>

            <div className="form-row-2">
              <div className="field">
                <label htmlFor="m4-propose-start">合同起日（含当日）</label>
                <input
                  id="m4-propose-start"
                  type="date"
                  min={today}
                  value={startDate}
                  disabled={proposing || previewLoading}
                  onChange={(event) => setStartDate(event.target.value)}
                />
              </div>
              <div className="field">
                <label htmlFor="m4-propose-end">合同止日（含当日）</label>
                <input
                  id="m4-propose-end"
                  type="date"
                  min={startDate || today}
                  value={endDate}
                  disabled={proposing || previewLoading}
                  onChange={(event) => setEndDate(event.target.value)}
                />
                <p className="field-hint">当前上海业务日：{today}</p>
              </div>
            </div>

            <h3 style={{ fontSize: '1rem', margin: '0.8rem 0 0.4rem' }}>周期条款与固定月薪</h3>
            <TermsEditor value={termsDraft} onChange={setTermsDraft} services={services} idPrefix="m4-propose-terms" disabled={proposing || previewLoading} />

            {proposalErrors.length > 0 && (
              <div className="callout warn" role="status" style={{ marginTop: '0.7rem' }}>
                <AlertTriangle size={16} aria-hidden="true" />
                <div>
                  <strong>发起前请先完善：</strong>
                  <ul style={{ margin: '0.3rem 0 0 1.1rem', padding: 0 }}>
                    {proposalErrors.map((item) => (
                      <li key={item}>{item}</li>
                    ))}
                  </ul>
                </div>
              </div>
            )}

            <div style={{ display: 'flex', gap: '0.5rem', flexWrap: 'wrap', marginTop: '0.8rem' }}>
              <button
                type="button"
                className="btn"
                disabled={previewLoading || proposing || proposalErrors.length > 0}
                onClick={() => void runPreview()}
              >
                <CalendarSearch size={16} aria-hidden="true" />
                {previewLoading ? '预览中…' : '预览排期'}
              </button>
              <button
                type="button"
                className="btn btn-primary"
                disabled={!canSubmitProposal}
                onClick={() => void submitProposal()}
              >
                <Send size={15} aria-hidden="true" />
                {proposing ? '发起中…' : '发起签约（等待对方确认）'}
              </button>
            </div>
            {preview && !previewFresh && preview.windows.length > 0 && (
              <p className="field-hint" role="status" style={{ marginTop: '0.5rem' }}>
                条款或日期已修改，需要重新预览排期后才能发起签约。
              </p>
            )}
            {previewFresh && preview && preview.windows.length === 0 && (
              <div className="callout warn" role="status" style={{ marginTop: '0.6rem' }}>
                <AlertTriangle size={16} aria-hidden="true" />
                <span>所选期间内没有任何可执行日期（零次上门），不能发起签约；请调整周期规则、起止日期或每月日期。</span>
              </div>
            )}

            {previewError && (
              <div className="callout danger" role="alert" style={{ marginTop: '0.6rem' }}>
                <AlertTriangle size={16} aria-hidden="true" />
                <div>
                  <p style={{ margin: '0 0 0.4rem' }}>预览排期失败：{previewError}</p>
                  <button
                    type="button"
                    className="btn btn-sm"
                    disabled={previewLoading || proposalErrors.length > 0}
                    onClick={() => void runPreview()}
                  >
                    <RefreshCw size={14} aria-hidden="true" /> 重新预览
                  </button>
                </div>
              </div>
            )}

            {proposeError && (
              <div className="callout danger" role="alert" style={{ marginTop: '0.6rem' }}>
                <AlertTriangle size={16} aria-hidden="true" />
                <span>发起签约失败：{proposeError}。草稿已保留，可修正后重试。</span>
              </div>
            )}
          </section>

          {preview && (
            <div style={{ marginBottom: '1rem' }}>
              <ScheduleSummary
                schedule={preview}
                title={previewFresh ? '排期预览' : '排期预览（输入已修改，结果可能已过期）'}
              />
            </div>
          )}
        </div>
      )}

      {/* ------------------------------ 周期薪资 */}
      {tab === 'payroll' && (
        <div role="tabpanel" aria-label="周期薪资">
          <PayrollList
            key={`${userId}-payroll`}
            ctx={ctx}
            contracts={isAdmin ? payrollContracts : []}
            onFatalError={handleFatal}
          />
        </div>
      )}
    </div>
  );
}
