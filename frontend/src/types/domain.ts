import type { ReactNode } from 'react';

/** 三方业务角色（严格遵循基线：老人、劳务人员、平台） */
export type RoleCode = 'ELDER' | 'WORKER' | 'ADMIN';

/** 四人纵向模块标识 */
export type ModuleId = 'm1_platform' | 'm2_dispatch' | 'm3_fulfillment' | 'm4_contract';

/** 细粒度权限码（后端/路由级鉴权契约草案） */
export type PermissionCode =
  | 'm1:service:read'
  | 'm1:service:write'
  | 'm1:user:read'
  | 'm2:reservation:create'
  | 'm2:availability:write'
  | 'm3:workorder:checkin'
  | 'm3:workorder:confirm'
  | 'm3:exception:resolve'
  | 'm4:contract:confirm'
  | 'shared:settlement:read';

/** 1. 用户（M1 维护） */
export interface User {
  userId: string;
  role: RoleCode;
  name: string;
  phone: string;
  status: 'ACTIVE' | 'PAUSED';
  /** 老人专属字段 */
  age?: number;
  address?: string;
  emergencyNote?: string;
  /** 劳务人员专属字段 */
  skills?: string[];
  rating?: number;
  completedOrders?: number;
  availableSummary?: string;
}

/** 2. 服务项目（M1 维护） */
export interface ServiceItem {
  serviceId: string;
  category: '保洁整理' | '衣物洗护' | '居家做饭' | '日常协助';
  name: string;
  defaultDurationMin: number;
  hourlyRate: number;
  isActive: boolean;
  description: string;
}

/** 3. 时间窗口与资源占用（M2 维护，M4 共用） */
export interface TimeWindowSlot {
  slotId: string;
  ownerUserId: string;
  ownerRole: 'ELDER' | 'WORKER';
  date: string; // YYYY-MM-DD
  startTime: string; // HH:mm
  endTime: string; // HH:mm
  occupancyType: 'CONTRACT' | 'TEMP_ORDER';
  sourceId: string;
  title: string;
  status: 'LOCKED' | 'RELEASED';
}

/** 4. 预约单（M2 维护） */
export type ReservationStatus = 'PENDING_MATCH' | 'MATCHED' | 'NO_CANDIDATE' | 'CANCELLED';

export interface Reservation {
  reservationId: string;
  elderId: string;
  serviceId: string;
  serviceDate: string;
  windowStart: string;
  windowEnd: string;
  requiredMinutes: number;
  status: ReservationStatus;
  assignedWorkerId?: string;
  matchScore?: number;
  matchReason?: string;
  note?: string;
  createdAt: string;
}

/** 5. 服务合同与周期计划（M4 维护） */
export type ContractStatus = 'PENDING_CONFIRM' | 'ACTIVE' | 'PAUSED' | 'TERMINATED' | 'EXPIRED';

export interface ServiceContract {
  contractId: string;
  elderId: string;
  workerId: string;
  serviceIds: string[];
  startDate: string;
  endDate: string;
  weekdays: number[]; // 1=周一 ... 7=周日
  windowStart: string;
  windowEnd: string;
  monthlySalary: number;
  status: ContractStatus;
  elderConfirmed: boolean;
  workerConfirmed: boolean;
  nextGenerateDate: string;
}

/** 6. 统一服务工单（M3 维护，M2/M4 调用创建） */
export type WorkOrderSource = 'RESERVATION' | 'CONTRACT';
export type WorkOrderStatus =
  | 'PENDING_VISIT' // 待上门
  | 'IN_SERVICE' // 服务中
  | 'PENDING_CONFIRM' // 待确认
  | 'COMPLETED' // 已完成
  | 'EXCEPTION' // 履约异常
  | 'CANCELLED' // 已取消
  | 'TERMINATED'; // 已终止

export interface WorkOrder {
  orderId: string;
  sourceType: WorkOrderSource;
  sourceId: string;
  idempotencyKey: string;
  elderId: string;
  workerId: string;
  serviceIds: string[];
  serviceDate: string;
  windowStart: string;
  windowEnd: string;
  status: WorkOrderStatus;
  checkinCode: string;
  createdAt: string;
}

/** 7. 履约记录与评价（M3 维护） */
export interface FulfillmentRecord {
  recordId: string;
  orderId: string;
  checkinAt?: string;
  elderConfirmedArrival: boolean;
  checkoutAt?: string;
  actualMinutes?: number;
  serviceSummary?: string;
  elderConfirmedDone: boolean;
  rating?: number;
  reviewComment?: string;
  exceptionReason?: string;
  resolutionNote?: string;
}

/** 8. 结算记录（M2 按次 / M4 周期，M1 统一只读聚合） */
export interface SettlementRecord {
  settlementId: string;
  settlementType: 'ONCE_ORDER' | 'CONTRACT_PERIOD';
  refId: string;
  elderId: string;
  workerId: string;
  periodLabel: string;
  amount: number;
  status: 'PENDING' | 'RECORDED' | 'ADJUSTED';
  createdAt: string;
}

/** 完整 Mock 数据库快照（八类核心业务对象） */
export interface MockDatabase {
  users: User[];
  serviceItems: ServiceItem[];
  timeWindowSlots: TimeWindowSlot[];
  reservations: Reservation[];
  serviceContracts: ServiceContract[];
  workOrders: WorkOrder[];
  fulfillmentRecords: FulfillmentRecord[];
  settlementRecords: SettlementRecord[];
}

/** 操作执行反馈 */
export interface ActionResult {
  ok: boolean;
  message: string;
  code?: string;
}

/** 候选匹配预览 */
export interface CandidateMatchPreview {
  worker: User;
  eligible: boolean;
  conflictDetail?: string;
  score: number;
  reasons: string[];
}

/** 后端挂载模块描述（来自 GET /api/common/modules） */
export interface MountedBackendModule {
  id: string;
  name: string;
  owner: string;
  branch: string;
  apiPrefix: string;
  mode: string;
  summary: string;
}

/** 平台壳后端连接态 */
export interface BackendRuntimeMeta {
  mode: 'LIVE_API' | 'MOCK_FALLBACK';
  healthy: boolean;
  databaseStatus: string;
  mountedModules: MountedBackendModule[];
  tokenPresent: boolean;
  permissions: PermissionCode[];
  lastTraceId?: string;
}

/** 权限检查与运行时上下文（传给所有挂载模块） */
export interface ShellRuntimeContext {
  currentUser: User;
  db: MockDatabase;
  backend: BackendRuntimeMeta;
  hasPermission: (perm: PermissionCode) => boolean;
  navigate: (routeId: string, params?: Record<string, string>) => void;
  routeParams?: Record<string, string>;
  notify: (msg: string, tone?: 'info' | 'success' | 'error') => void;
  actions: {
    previewMatch: (
      serviceId: string,
      date: string,
      windowStart: string,
      windowEnd: string,
      elderId: string
    ) => { elderConflict?: string; candidates: CandidateMatchPreview[] };
    createReservation: (input: {
      serviceId: string;
      serviceDate: string;
      windowStart: string;
      windowEnd: string;
      requiredMinutes: number;
      note?: string;
    }) => ActionResult;
    confirmContract: (contractId: string) => ActionResult;
    generateNextContractOrder: (contractId: string) => ActionResult;
    workerCheckIn: (orderId: string, code: string) => ActionResult;
    elderConfirmArrival: (orderId: string) => ActionResult;
    workerCheckOut: (orderId: string, summary: string) => ActionResult;
    elderConfirmCompletion: (orderId: string, rating: number, comment: string) => ActionResult;
    raiseException: (orderId: string, reason: string) => ActionResult;
    adminResolveException: (
      orderId: string,
      decision: 'TO_CONFIRM' | 'TERMINATE',
      note: string
    ) => ActionResult;
    adminToggleService: (serviceId: string) => ActionResult | Promise<ActionResult>;
    adminAddService: (
      input: Omit<ServiceItem, 'serviceId' | 'isActive'>
    ) => ActionResult | Promise<ActionResult>;
    adminToggleUserStatus: (userId: string) => Promise<ActionResult>;
    loginWithPassword: (account: string, password: string) => Promise<ActionResult>;
    logoutSession: () => Promise<void>;
    probeBackend403: () => Promise<ActionResult>;
    refreshFromBackend: () => Promise<void>;
    resetDemoData: () => void;
  };
  a11yMode?: 'standard' | 'care-large' | 'high-contrast';
  setA11yMode?: (mode: 'standard' | 'care-large' | 'high-contrast') => void;
}

/** 平台壳模块插件规范（M1–M4 共用） */
export interface ModuleRouteSpec {
  id: string;
  label: string;
  shortLabel?: string;
  description: string;
  allowedRoles: RoleCode[];
  portal: RoleCode | 'SHARED';
  order: number;
  badgeCount?: (ctx: ShellRuntimeContext) => number;
  render: (ctx: ShellRuntimeContext) => ReactNode;
}

export interface ModulePlugin {
  id: ModuleId;
  name: string;
  owner: string;
  branch: string;
  mode: 'LIVE' | 'MOCK_ADAPTER';
  summary: string;
  routes: ModuleRouteSpec[];
}

/** 用于数据建模检视器的元信息 */
export interface EntitySchemaMeta {
  key: keyof MockDatabase;
  displayName: string;
  englishName: string;
  maintainer: string;
  candidatePk: string;
  candidateFks: string[];
  modelingNotes: string;
  fields: { name: string; type: string; desc: string; constraint: string }[];
}
