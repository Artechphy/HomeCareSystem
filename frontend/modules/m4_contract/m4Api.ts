import { apiRequest, ApiClientError, type PageResult } from '@shell/api/client';
import type { ShellRuntimeContext } from '@shell/types/domain';

/** 用壳内存的演示用户表补全姓名；查不到时退回 userId，不伪造姓名。 */
export function userName(ctx: ShellRuntimeContext, userId: string | null | undefined): string {
  if (!userId) return '—';
  const found = ctx.db.users.find((user) => user.userId === userId);
  return found ? `${found.name}（${userId}）` : userId;
}

/** 统一错误文案：保留业务错误码与追踪号，遵循“请求失败不得用本地演示成功替代”。 */
export function describeError(error: unknown): string {
  if (error instanceof ApiClientError) {
    const trace = error.traceId ? `，追踪号 ${error.traceId}` : '';
    return `${error.message}（错误码 ${error.code}${trace}）`;
  }
  if (error instanceof Error) return error.message;
  return '请求失败，请稍后重试';
}

export function errorHttpStatus(error: unknown): number | undefined {
  return error instanceof ApiClientError ? error.httpStatus : undefined;
}

export function errorCode(error: unknown): number | undefined {
  return error instanceof ApiClientError ? error.code : undefined;
}

export type ContractStatus = 'PENDING_CONFIRM' | 'ACTIVE' | 'PAUSED' | 'TERMINATED' | 'EXPIRED';
export type Frequency = 'WEEKLY' | 'MONTHLY';
export type ChangeKind = 'SIGN' | 'AMEND' | 'PAUSE' | 'RESUME' | 'LEAVE' | 'TERMINATE';
export type ChangeProposalKind = Exclude<ChangeKind, 'SIGN'>;
export type ChangeStatus = 'PENDING' | 'ACCEPTED' | 'REJECTED';
export type OccurrenceStatus = 'SCHEDULED' | 'FINISHED' | 'CANCELLED';
export type PayrollStatus = 'PENDING' | 'RECORDED' | 'ADJUSTED';

export interface ItemView {
  serviceId: string;
  minutes: number;
}

export interface TermsView {
  frequency: Frequency;
  weekdays?: number[];
  monthDay?: number;
  startTime: string;
  endTime: string;
  items: ItemView[];
  monthlySalary: number;
}

export interface WindowView {
  serviceDate: string;
  startTime: string;
  endTime: string;
}

export interface CollisionView {
  serviceDate: string;
  reason: string;
}

export interface ScheduleView {
  windows: WindowView[];
  skippedMonths: string[];
  conflicts: CollisionView[];
}

export interface ContractView {
  contractId: string;
  status: ContractStatus;
  startDate: string;
  endDate: string;
  planId: string;
  versionNo: number;
  terms: TermsView;
  pendingChangeId?: string;
  elderId: string;
  workerId: string;
}

export interface VoteView {
  actorId: string;
  approved: boolean;
  createdAt: string;
}

export interface ChangeView {
  changeId: string;
  contractId: string;
  kind: ChangeKind;
  planId: string;
  proposerId: string;
  status: ChangeStatus;
  effectiveDate: string;
  reason: string;
  terms?: TermsView | null;
  votes: VoteView[];
}

export interface OccurrenceView {
  visitId: string;
  planId: string;
  serviceDate: string;
  status: OccurrenceStatus;
  orderId?: string;
}

export interface DeltaView {
  kind: string;
  serviceDate?: string;
  orderId?: string;
  reason: string;
}

export interface AdjustmentView {
  reviewerId: string;
  oldAmount: number;
  newAmount: number;
  reason: string;
  createdAt: string;
}

export interface BillView {
  settlementId: string;
  settlementType: 'CONTRACT_PERIOD';
  refId: string;
  elderId: string;
  workerId: string;
  periodLabel: string;
  amount: number;
  status: PayrollStatus;
  createdAt: string;
}

export interface PayrollView {
  bill: BillView;
  periodStart: string;
  periodEnd: string;
  baseAmount: number;
  differences: DeltaView[];
  adjustments: AdjustmentView[];
}

export interface ItemInput {
  serviceId: string;
  minutes: number;
}

export interface TermsInput {
  frequency: Frequency;
  weekdays: number[] | null;
  monthDay: number | null;
  startTime: string;
  endTime: string;
  items: ItemInput[];
  monthlySalary: number;
}

export interface ProposalInput {
  counterpartyId: string;
  requestId: string;
  startDate: string;
  endDate: string;
  terms: TermsInput;
  renewedFrom: string | null;
}

export interface AmendInput {
  kind: ChangeProposalKind;
  effectiveDate: string;
  reason: string;
  terms: TermsInput | null;
}

export interface ReviewInput {
  amount: number;
  reason: string;
}

export const CONTRACT_STATUS_LABELS: Record<ContractStatus, string> = {
  PENDING_CONFIRM: '待双方确认',
  ACTIVE: '生效中',
  PAUSED: '已暂停',
  TERMINATED: '已解除',
  EXPIRED: '已到期',
};

export const CHANGE_KIND_LABELS: Record<ChangeKind, string> = {
  SIGN: '签约',
  AMEND: '改约',
  PAUSE: '暂停',
  RESUME: '恢复',
  LEAVE: '请假',
  TERMINATE: '解除',
};

export const CHANGE_STATUS_LABELS: Record<ChangeStatus, string> = {
  PENDING: '待双方表决',
  ACCEPTED: '已通过',
  REJECTED: '已拒绝',
};

export const OCCURRENCE_STATUS_LABELS: Record<OccurrenceStatus, string> = {
  SCHEDULED: '已排期',
  FINISHED: '已完成',
  CANCELLED: '已取消',
};

export const PAYROLL_STATUS_LABELS: Record<PayrollStatus, string> = {
  PENDING: '待核',
  RECORDED: '已入账',
  ADJUSTED: '已调整入账',
};

export const DELTA_KIND_LABELS: Record<string, string> = {
  PARTIAL_MONTH: '首月/末月不足整月',
  TERMS_CHANGED: '月内条款或月薪变更',
  PAUSE: '当月暂停',
  RESUME: '当月恢复',
  LEAVE: '当月请假',
  TERMINATION: '提前解除',
  EVIDENCE_MISSING: '缺少履约凭证',
  ABSENT: '缺勤未履约',
  UNSETTLED: '履约未结算确认',
  EXCEPTION: '履约异常',
  TERMINATED: '工单已终止',
  ORDER_CANCELLED: '工单已取消',
  NO_OCCURRENCE: '当月无有效发生项',
};

export const WEEKDAY_LABELS = ['', '周一', '周二', '周三', '周四', '周五', '周六', '周日'];

export function contractStatusBadgeClass(status: ContractStatus): string {
  switch (status) {
    case 'ACTIVE':
      return 'badge badge-ok';
    case 'PENDING_CONFIRM':
      return 'badge badge-warn';
    case 'PAUSED':
      return 'badge badge-temp';
    case 'TERMINATED':
      return 'badge badge-danger';
    default:
      return 'badge badge-neutral';
  }
}

export function occurrenceStatusBadgeClass(status: OccurrenceStatus): string {
  switch (status) {
    case 'FINISHED':
      return 'badge badge-ok';
    case 'CANCELLED':
      return 'badge badge-neutral';
    default:
      return 'badge badge-brand';
  }
}

export function payrollStatusBadgeClass(status: PayrollStatus): string {
  switch (status) {
    case 'RECORDED':
      return 'badge badge-ok';
    case 'ADJUSTED':
      return 'badge badge-brand';
    default:
      return 'badge badge-warn';
  }
}

export function changeStatusBadgeClass(status: ChangeStatus): string {
  switch (status) {
    case 'ACCEPTED':
      return 'badge badge-ok';
    case 'REJECTED':
      return 'badge badge-danger';
    default:
      return 'badge badge-warn';
  }
}

/** 金额展示：保留至多两位小数，不加千分位以外的多余符号（人民币 ¥）。 */
export function formatMoney(value: number | string | null | undefined): string {
  if (value === null || value === undefined || value === '') return '—';
  const num = typeof value === 'number' ? value : Number(value);
  if (Number.isNaN(num)) return String(value);
  return `¥${num.toFixed(2).replace(/\.00$/, '').replace(/(\.\d)0$/, '$1')}`;
}

/** 展示用：把后端 +08:00 时间转成本地易读格式。 */
export function formatDateTime(value?: string | null): string {
  if (!value) return '—';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(
    date.getMinutes()
  )}`;
}

/** 业务日（Asia/Shanghai）的 YYYY-MM-DD。 */
export function todayInShanghai(): string {
  try {
    return new Intl.DateTimeFormat('en-CA', {
      timeZone: 'Asia/Shanghai',
      year: 'numeric',
      month: '2-digit',
      day: '2-digit',
    }).format(new Date());
  } catch {
    const now = new Date();
    const pad = (n: number) => String(n).padStart(2, '0');
    return `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`;
  }
}

/** 生成客户端幂等请求标识（每次发起新签约草稿一个，重试时复用）。 */
export function newRequestId(): string {
  try {
    if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
      return `req-${crypto.randomUUID()}`.slice(0, 32);
    }
  } catch {
    // ignore
  }
  return `req-${Date.now().toString(36)}${Math.random().toString(36).slice(2, 10)}`.slice(0, 32);
}

export function frequencySummary(terms: TermsView | TermsInput): string {
  if (terms.frequency === 'WEEKLY') {
    const days = (terms.weekdays ?? []).slice().sort((a, b) => a - b);
    return `每周 ${days.map((d) => WEEKDAY_LABELS[d] ?? `周${d}`).join('、')}`;
  }
  return `每月 ${terms.monthDay ?? '—'} 日`;
}

export function termsSummary(terms: TermsView | TermsInput | null | undefined, services?: Map<string, string>): string {
  if (!terms) return '—';
  const items = terms.items
    .map((item) => `${services?.get(item.serviceId) ?? item.serviceId} ${item.minutes} 分钟`)
    .join(' + ');
  return `${frequencySummary(terms)} ${terms.startTime}–${terms.endTime} · ${items} · ${formatMoney(
    terms.monthlySalary
  )}/月`;
}

export function weekdayText(day: number): string {
  return WEEKDAY_LABELS[day] ?? `周${day}`;
}

export const m4Api = {
  preview: (input: ProposalInput) =>
    apiRequest<ScheduleView>('/api/m4/contracts/preview', { method: 'POST', body: input }),
  propose: (input: ProposalInput) =>
    apiRequest<ContractView>('/api/m4/contracts', { method: 'POST', body: input }),
  listContracts: (params: { status?: ContractStatus | ''; page?: number; pageSize?: number } = {}) => {
    const query = new URLSearchParams({
      page: String(params.page ?? 1),
      pageSize: String(params.pageSize ?? 20),
    });
    if (params.status) query.set('status', params.status);
    return apiRequest<PageResult<ContractView>>(`/api/m4/contracts?${query.toString()}`);
  },
  getContract: (contractId: string) =>
    apiRequest<ContractView>(`/api/m4/contracts/${encodeURIComponent(contractId)}`),
  listOccurrences: (contractId: string, params: { serviceDate?: string; page?: number; pageSize?: number } = {}) => {
    const query = new URLSearchParams({
      page: String(params.page ?? 1),
      pageSize: String(params.pageSize ?? 100),
    });
    if (params.serviceDate) query.set('serviceDate', params.serviceDate);
    return apiRequest<PageResult<OccurrenceView>>(
      `/api/m4/contracts/${encodeURIComponent(contractId)}/occurrences?${query.toString()}`
    );
  },
  listChanges: (contractId: string) =>
    apiRequest<ChangeView[]>(`/api/m4/contracts/${encodeURIComponent(contractId)}/changes`),
  proposeChange: (contractId: string, input: AmendInput) =>
    apiRequest<ChangeView>(`/api/m4/contracts/${encodeURIComponent(contractId)}/changes`, {
      method: 'POST',
      body: input,
    }),
  previewChange: (changeId: string) =>
    apiRequest<ScheduleView>(`/api/m4/changes/${encodeURIComponent(changeId)}/preview`),
  decide: (changeId: string, approved: boolean) =>
    apiRequest<ContractView>(`/api/m4/changes/${encodeURIComponent(changeId)}/decision`, {
      method: 'POST',
      body: { approved },
    }),
  listSettlements: (params: { status?: PayrollStatus | ''; contractId?: string; page?: number; pageSize?: number } = {}) => {
    const query = new URLSearchParams({
      page: String(params.page ?? 1),
      pageSize: String(params.pageSize ?? 20),
    });
    if (params.status) query.set('status', params.status);
    if (params.contractId) query.set('contractId', params.contractId);
    return apiRequest<PageResult<PayrollView>>(`/api/m4/settlements?${query.toString()}`);
  },
  closeMonth: (contractId: string, periodStart: string) =>
    apiRequest<PayrollView>(`/api/m4/contracts/${encodeURIComponent(contractId)}/close-month`, {
      method: 'POST',
      body: { periodStart },
    }),
  review: (settlementId: string, input: ReviewInput) =>
    apiRequest<PayrollView>(`/api/m4/settlements/${encodeURIComponent(settlementId)}/review`, {
      method: 'POST',
      body: input,
    }),
};
