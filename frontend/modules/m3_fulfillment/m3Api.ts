import { apiRequest, type PageResult } from '@shell/api/client';

export type VisitSource = 'RESERVATION' | 'CONTRACT';
export type OrderStatus =
  | 'PENDING_VISIT'
  | 'IN_SERVICE'
  | 'PENDING_CONFIRM'
  | 'EXCEPTION'
  | 'COMPLETED'
  | 'CANCELLED'
  | 'TERMINATED';
export type CaseKind = 'LATE' | 'ABSENT' | 'MISSED' | 'OVERTIME' | 'INCOMPLETE' | 'DISPUTE';
export type ReviewDecision = 'TO_CONFIRM' | 'TERMINATE';

export interface VisitItem {
  serviceId: string;
  minutes: number;
  serviceName: string;
}

export interface VisitView {
  orderId: string;
  sourceType: VisitSource;
  sourceId: string;
  visitId: string;
  planId?: string;
  status: OrderStatus;
  items: VisitItem[];
  elderId: string;
  workerId: string;
  serviceDate: string;
  startTime: string;
  endTime: string;
}

export interface RecordView {
  recordId?: string;
  orderId: string;
  checkinAt?: string;
  checkoutAt?: string;
  actualMinutes?: number;
  summary?: string;
  confirmedAt?: string;
  rating?: number;
  comment?: string;
}

export interface AuditView {
  fromStatus?: OrderStatus;
  toStatus: OrderStatus;
  actorId: string;
  reason: string;
  createdAt: string;
}

export interface PassView {
  code: string;
  expiresAt: string;
}

export interface CaseView {
  caseId: string;
  orderId: string;
  kind: CaseKind;
  reason: string;
  reportedBy: string;
  createdAt: string;
  decision?: ReviewDecision;
  reviewerId?: string;
  reviewNote?: string;
  reviewedAt?: string;
}

export const ORDER_STATUS_LABELS: Record<OrderStatus, string> = {
  PENDING_VISIT: '待上门',
  IN_SERVICE: '服务中',
  PENDING_CONFIRM: '待老人确认',
  EXCEPTION: '异常处理中',
  COMPLETED: '已完成',
  CANCELLED: '已撤销',
  TERMINATED: '已终止',
};

export const SOURCE_LABELS: Record<VisitSource, string> = {
  RESERVATION: '临时预约派单',
  CONTRACT: '长期合同固定上门',
};

export const CASE_KIND_LABELS: Record<CaseKind, string> = {
  LATE: '迟到',
  ABSENT: '未到达',
  MISSED: '漏签',
  OVERTIME: '超时',
  INCOMPLETE: '服务不完整',
  DISPUTE: '老人异议',
};

export const DECISION_LABELS: Record<ReviewDecision, string> = {
  TO_CONFIRM: '退回待确认',
  TERMINATE: '终止工单',
};

/** 展示用：把后端 +08:00 时间转成本地易读格式。 */
export function formatTime(value?: string): string {
  if (!value) return '—';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(
    date.getMinutes()
  )}`;
}

export function formatClock(value?: string): string {
  if (!value) return '—';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

/** 约定服务窗口的结束时刻（按 +08:00 解析）。 */
export function windowEndInstant(order: VisitView): number {
  return Date.parse(`${order.serviceDate}T${order.endTime}:00+08:00`);
}

export function windowStartInstant(order: VisitView): number {
  return Date.parse(`${order.serviceDate}T${order.startTime}:00+08:00`);
}

export const m3Api = {
  listOrders: (params: {
    status?: OrderStatus | '';
    serviceDate?: string;
    sourceType?: VisitSource | '';
    page?: number;
    pageSize?: number;
  } = {}) => {
    const query = new URLSearchParams({
      page: String(params.page ?? 1),
      pageSize: String(params.pageSize ?? 50),
    });
    if (params.status) query.set('status', params.status);
    if (params.serviceDate) query.set('serviceDate', params.serviceDate);
    if (params.sourceType) query.set('sourceType', params.sourceType);
    return apiRequest<PageResult<VisitView>>(`/api/m3/orders?${query.toString()}`);
  },
  getOrder: (orderId: string) =>
    apiRequest<VisitView>(`/api/m3/orders/${encodeURIComponent(orderId)}`),
  getRecord: (orderId: string) =>
    apiRequest<RecordView>(`/api/m3/orders/${encodeURIComponent(orderId)}/record`),
  getEvents: (orderId: string) =>
    apiRequest<AuditView[]>(`/api/m3/orders/${encodeURIComponent(orderId)}/events`),
  issueCode: (orderId: string) =>
    apiRequest<PassView>(`/api/m3/orders/${encodeURIComponent(orderId)}/code`, { method: 'POST' }),
  checkIn: (orderId: string, code: string) =>
    apiRequest<VisitView>(`/api/m3/orders/${encodeURIComponent(orderId)}/check-in`, {
      method: 'POST',
      body: { code },
    }),
  checkOut: (orderId: string, summary: string) =>
    apiRequest<VisitView>(`/api/m3/orders/${encodeURIComponent(orderId)}/check-out`, {
      method: 'POST',
      body: { summary },
    }),
  confirm: (orderId: string) =>
    apiRequest<VisitView>(`/api/m3/orders/${encodeURIComponent(orderId)}/confirm`, { method: 'POST' }),
  rate: (orderId: string, rating: number, comment: string) =>
    apiRequest<RecordView>(`/api/m3/orders/${encodeURIComponent(orderId)}/rating`, {
      method: 'POST',
      body: { rating, comment },
    }),
  reportException: (orderId: string, kind: CaseKind, reason: string) =>
    apiRequest<CaseView>(`/api/m3/orders/${encodeURIComponent(orderId)}/exceptions`, {
      method: 'POST',
      body: { kind, reason },
    }),
  listExceptions: (params: { orderId?: string; page?: number; pageSize?: number } = {}) => {
    const query = new URLSearchParams({
      page: String(params.page ?? 1),
      pageSize: String(params.pageSize ?? 100),
    });
    if (params.orderId) query.set('orderId', params.orderId);
    return apiRequest<PageResult<CaseView>>(`/api/m3/exceptions?${query.toString()}`);
  },
  resolveException: (caseId: string, decision: ReviewDecision, note: string) =>
    apiRequest<CaseView>(`/api/m3/exceptions/${encodeURIComponent(caseId)}/resolve`, {
      method: 'POST',
      body: { decision, note },
    }),
};