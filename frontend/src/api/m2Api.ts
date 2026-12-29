import { apiRequest, type PageResult } from '@/api/client';

export interface M2AvailabilityDto {
  availabilityId: string;
  workerId: string;
  serviceDate: string;
  startTime: string;
  endTime: string;
}

export interface M2SlotDto {
  sourceType: 'RESERVATION' | 'CONTRACT' | string;
  ownerId: string;
  serviceDate: string;
  startTime: string;
  endTime: string;
  status: string;
}

export interface M2ItemInput {
  serviceId: string;
  minutes: number;
}

export interface M2QuotedItemDto {
  serviceId: string;
  minutes: number;
  hourlyRate: number;
}

export interface M2QuoteDto {
  amount: number;
  items: M2QuotedItemDto[];
  eligibleCount: number;
  reasons: string[];
}

export interface M2ReservationDto {
  reservationId: string;
  elderId: string;
  status: 'PENDING_MATCH' | 'MATCHED' | 'NO_CANDIDATE' | 'CANCELLED' | 'FINISHED' | string;
  items: M2QuotedItemDto[];
  workerId: string | null;
  orderId: string | null;
  note: string | null;
  serviceDate: string;
  startTime: string;
  endTime: string;
}

export interface M2AssignmentDto {
  assignmentId: string;
  workerId: string;
  reservationId: string;
  score: number | null;
  reason?: string | null;
  status: string;
  orderId: string | null;
  endReason: string | null;
}

export interface M2SettlementDto {
  settlementId: string;
  orderId: string;
  elderId: string | null;
  workerId: string | null;
  periodLabel: string | null;
  amount: number;
  status: string;
  reviewNote: string | null;
}

export const m2Api = {
  listAvailability: (params: { workerId?: string; date?: string; page?: number; pageSize?: number } = {}) => {
    const query = new URLSearchParams({
      page: String(params.page ?? 1),
      pageSize: String(params.pageSize ?? 100),
    });
    if (params.workerId) query.set('workerId', params.workerId);
    if (params.date) query.set('date', params.date);
    return apiRequest<PageResult<M2AvailabilityDto>>(`/api/m2/availability?${query.toString()}`);
  },
  publishAvailability: (input: { serviceDate: string; startTime: string; endTime: string; availabilityId?: string }) =>
    apiRequest<M2AvailabilityDto>('/api/m2/availability', {
      method: 'POST',
      body: input,
    }),
  withdrawAvailability: (availabilityId: string) =>
    apiRequest<M2AvailabilityDto>(`/api/m2/availability/${encodeURIComponent(availabilityId)}`, {
      method: 'DELETE',
    }),
  listSlots: (params: { ownerId?: string; date?: string; page?: number; pageSize?: number } = {}) => {
    const query = new URLSearchParams({
      page: String(params.page ?? 1),
      pageSize: String(params.pageSize ?? 100),
    });
    if (params.ownerId) query.set('ownerId', params.ownerId);
    if (params.date) query.set('date', params.date);
    return apiRequest<PageResult<M2SlotDto>>(`/api/m2/slots?${query.toString()}`);
  },
  previewReservation: (input: {
    serviceDate: string;
    startTime: string;
    endTime: string;
    items: M2ItemInput[];
    note?: string;
  }) =>
    apiRequest<M2QuoteDto>('/api/m2/reservations/preview', {
      method: 'POST',
      body: input,
    }),
  createReservation: (input: {
    serviceDate: string;
    startTime: string;
    endTime: string;
    items: M2QuotedItemDto[];
    note?: string;
    requestId: string;
  }) =>
    apiRequest<M2ReservationDto>('/api/m2/reservations', {
      method: 'POST',
      body: input,
    }),
  listReservations: (params: { elderId?: string; page?: number; pageSize?: number } = {}) => {
    const query = new URLSearchParams({
      page: String(params.page ?? 1),
      pageSize: String(params.pageSize ?? 100),
    });
    if (params.elderId) query.set('elderId', params.elderId);
    return apiRequest<PageResult<M2ReservationDto>>(`/api/m2/reservations?${query.toString()}`);
  },
  listAssignments: (reservationId: string) =>
    apiRequest<M2AssignmentDto[]>(`/api/m2/reservations/${encodeURIComponent(reservationId)}/assignments`),
  retryReservation: (reservationId: string) =>
    apiRequest<M2ReservationDto>(`/api/m2/reservations/${encodeURIComponent(reservationId)}/retry`, {
      method: 'POST',
    }),
  cancelReservation: (reservationId: string, reason: string) =>
    apiRequest<M2ReservationDto>(`/api/m2/reservations/${encodeURIComponent(reservationId)}/cancel`, {
      method: 'POST',
      body: { reason },
    }),
  returnAssignment: (assignmentId: string, reason: string) =>
    apiRequest<M2AssignmentDto>(`/api/m2/assignments/${encodeURIComponent(assignmentId)}/return`, {
      method: 'POST',
      body: { reason },
    }),
  listPendingSettlements: (params: { page?: number; pageSize?: number } = {}) => {
    const query = new URLSearchParams({
      page: String(params.page ?? 1),
      pageSize: String(params.pageSize ?? 100),
    });
    return apiRequest<PageResult<M2SettlementDto>>(`/api/m2/settlements?${query.toString()}`);
  },
  reviewSettlement: (settlementId: string, amount: number, reason: string) =>
    apiRequest<M2SettlementDto>(`/api/m2/settlements/${encodeURIComponent(settlementId)}/review`, {
      method: 'POST',
      body: { amount, reason },
    }),
};
