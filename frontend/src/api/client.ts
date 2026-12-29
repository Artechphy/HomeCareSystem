import type {
  MountedBackendModule,
  PermissionCode,
  RoleCode,
  ServiceItem,
  SettlementRecord,
  User,
} from '../types/domain';

export interface ApiEnvelope<T> {
  code: number;
  message: string;
  data: T;
  timestamp: string;
  traceId: string;
}

export interface PageResult<T> {
  items: T[];
  total: number;
  page: number;
  pageSize: number;
}

export class ApiClientError extends Error {
  readonly httpStatus: number;
  readonly code: number;
  readonly traceId?: string;

  constructor(httpStatus: number, code: number, message: string, traceId?: string) {
    super(message);
    this.name = 'ApiClientError';
    this.httpStatus = httpStatus;
    this.code = code;
    this.traceId = traceId;
  }
}

const TOKEN_STORAGE_KEY = 'home_care_m1_jwt_token_v1';

type ApiErrorListener = (error: ApiClientError) => void;
const apiErrorListeners = new Set<ApiErrorListener>();

export function registerApiErrorHandler(listener: ApiErrorListener): () => void {
  apiErrorListeners.add(listener);
  return () => {
    apiErrorListeners.delete(listener);
  };
}

export function getAuthToken(): string | null {
  try {
    return window.sessionStorage.getItem(TOKEN_STORAGE_KEY);
  } catch {
    return null;
  }
}

export function setAuthToken(token: string | null): void {
  try {
    if (token) {
      window.sessionStorage.setItem(TOKEN_STORAGE_KEY, token);
    } else {
      window.sessionStorage.removeItem(TOKEN_STORAGE_KEY);
    }
  } catch {
    // Ignore storage restrictions
  }
}

export async function apiRequest<T>(
  path: string,
  options: {
    method?: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE';
    body?: unknown;
    token?: string | null;
    skipAuth?: boolean;
    cache?: RequestCache;
  } = {}
): Promise<{ data: T; traceId: string; message: string }> {
  const headers: Record<string, string> = {
    Accept: 'application/json',
  };
  if (options.body !== undefined) {
    headers['Content-Type'] = 'application/json';
  }
  let sentAuthToken = false;
  if (!options.skipAuth) {
    const authToken = options.token !== undefined ? options.token : getAuthToken();
    if (authToken) {
      headers.Authorization = `Bearer ${authToken}`;
      sentAuthToken = true;
    }
  }

  const res = await fetch(path, {
    method: options.method ?? 'GET',
    headers,
    cache: options.cache,
    body: options.body !== undefined ? JSON.stringify(options.body) : undefined,
  });

  let payload: ApiEnvelope<T> | null = null;
  try {
    payload = (await res.json()) as ApiEnvelope<T>;
  } catch {
    payload = null;
  }

  if (!res.ok || !payload || payload.code !== 0) {
    const err = new ApiClientError(
      res.status,
      payload?.code ?? res.status,
      payload?.message ?? `HTTP ${res.status} 请求失败`,
      payload?.traceId ?? res.headers.get('X-Trace-Id') ?? undefined
    );
    if (!options.skipAuth && sentAuthToken && (err.httpStatus === 401 || err.httpStatus === 403)) {
      if (err.httpStatus === 401) {
        setAuthToken(null);
      }
      for (const listener of apiErrorListeners) {
        listener(err);
      }
    }
    throw err;
  }

  return {
    data: payload.data,
    traceId: payload.traceId,
    message: payload.message,
  };
}

export interface HealthData {
  application: string;
  database: string;
}

export interface DemoAccountSummary {
  userId: string;
  role: RoleCode;
  name: string;
  phone: string;
  status: 'ACTIVE' | 'PAUSED';
}

export interface LoginResponseData {
  token: string;
  expiresAt: string;
  user: User;
  permissions: PermissionCode[];
}

export interface MeResponseData {
  user: User;
  permissions: PermissionCode[];
}

export const m1Api = {
  checkHealth: () => apiRequest<HealthData>('/api/common/health', { skipAuth: true }),
  fetchModules: () => apiRequest<MountedBackendModule[]>('/api/common/modules', { skipAuth: true }),
  fetchDemoAccounts: () =>
    apiRequest<DemoAccountSummary[]>('/api/common/auth/demo-accounts', { skipAuth: true }),
  login: (account: string, password: string) =>
    apiRequest<LoginResponseData>('/api/common/auth/login', {
      method: 'POST',
      body: { account, password },
      skipAuth: true,
    }),
  fetchMe: () => apiRequest<MeResponseData>('/api/common/auth/me'),
  logout: () => apiRequest<{ loggedOut: boolean }>('/api/common/auth/logout', { method: 'POST' }),
  fetchServices: (params?: { category?: string; isActive?: boolean; keyword?: string }) => {
    const query = new URLSearchParams({ page: '1', pageSize: '100' });
    if (params?.category) query.set('category', params.category);
    if (params?.isActive !== undefined) query.set('isActive', String(params.isActive));
    if (params?.keyword) query.set('keyword', params.keyword);
    return apiRequest<PageResult<ServiceItem>>(`/api/m1/services?${query.toString()}`);
  },
  createService: (input: Omit<ServiceItem, 'serviceId' | 'isActive'>) =>
    apiRequest<ServiceItem>('/api/m1/services', { method: 'POST', body: input }),
  updateService: (serviceId: string, input: Omit<ServiceItem, 'serviceId' | 'isActive'>) =>
    apiRequest<ServiceItem>(`/api/m1/services/${encodeURIComponent(serviceId)}`, {
      method: 'PUT',
      body: input,
    }),
  updateServiceStatus: (serviceId: string, isActive: boolean) =>
    apiRequest<ServiceItem>(`/api/m1/services/${encodeURIComponent(serviceId)}/status`, {
      method: 'PATCH',
      body: { isActive },
    }),
  fetchUsers: () => apiRequest<PageResult<User>>('/api/m1/users?page=1&pageSize=100'),
  updateUserStatus: (userId: string, status: 'ACTIVE' | 'PAUSED') =>
    apiRequest<User>(`/api/m1/users/${encodeURIComponent(userId)}/status`, {
      method: 'PATCH',
      body: { status },
    }),
  fetchWorkerSkills: (workerId: string) =>
    apiRequest<{ workerId: string; serviceIds: string[]; serviceItems: ServiceItem[] }>(
      `/api/m1/workers/${encodeURIComponent(workerId)}/skills`
    ),
  replaceWorkerSkills: (workerId: string, serviceIds: string[]) =>
    apiRequest<{ workerId: string; serviceIds: string[]; serviceItems: ServiceItem[] }>(
      `/api/m1/workers/${encodeURIComponent(workerId)}/skills`,
      { method: 'PUT', body: { serviceIds } }
    ),
  fetchVisitContact: (orderId: string) =>
    apiRequest<{ phone: string; address: string }>(
      `/api/m1/orders/${encodeURIComponent(orderId)}/contact`,
      { cache: 'no-store' }
    ),
  fetchUnifiedSettlements: (params?: { status?: string; page?: number; pageSize?: number }) => {
    const query = new URLSearchParams({
      page: String(params?.page ?? 1),
      pageSize: String(params?.pageSize ?? 100),
    });
    if (params?.status) query.set('status', params.status);
    return apiRequest<PageResult<SettlementRecord>>(`/api/m1/settlements?${query.toString()}`);
  },
  fetchAdminOverview: () => apiRequest<Record<string, unknown>>('/api/m1/admin/overview'),
};
