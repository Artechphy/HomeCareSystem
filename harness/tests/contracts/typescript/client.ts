// 对应 home-care.json。注入平台壳的 apiRequest，禁止在模块内自行保存 JWT。
export type Day = string
export type Stamp = string
export type Id = string
export type Clock = string
export type Money = number
export type Text = string
export type Minutes = number
export type Stars = number
export type Code = string
export type Weekday = number
export type MonthDay = number
export type Role = 'ELDER' | 'WORKER' | 'ADMIN'
export type Account = 'ACTIVE' | 'PAUSED'
export type Source = 'RESERVATION' | 'CONTRACT'
export type OrderState = 'PENDING_VISIT' | 'IN_SERVICE' | 'PENDING_CONFIRM' | 'EXCEPTION' | 'COMPLETED' | 'CANCELLED' | 'TERMINATED'
export type BillState = 'PENDING' | 'RECORDED' | 'ADJUSTED'
export type ContractState = 'PENDING_CONFIRM' | 'ACTIVE' | 'PAUSED' | 'TERMINATED' | 'EXPIRED' | 'REJECTED'
export type ReservationState = 'PENDING_MATCH' | 'MATCHED' | 'NO_CANDIDATE' | 'CANCELLED' | 'FINISHED'
export type CaseKind = 'LATE' | 'ABSENT' | 'MISSED' | 'OVERTIME' | 'INCOMPLETE' | 'DISPUTE'
export type Category = '保洁整理' | '衣物洗护' | '居家做饭' | '日常协助'
export type Health = { application: string; database: string }
export type Module = { id: string; name: string; owner: string; branch: string; apiPrefix: string; mode: string; summary: string }
export type User = { userId: Id; role: Role; name: string; status: Account }
export type Demo = { userId: Id; role: Role; name: string; status: Account; phone: string }
export type Profile = { userId: Id; role: Role; name: string; status: Account; phone: string; age?: number | null; address?: string | null; emergencyNote?: string | null; skills?: IdsOrNull; rating?: number | null; completedOrders?: number | null; availableSummary?: string | null }
export type IdsOrNull = Array<Id> | null
export type ProfileInput = { age?: number; address?: string; emergencyNote?: string; availableSummary?: string }
export type Login = { account?: Id; phone?: Id; userId?: Id; password: Text }
export type Session = { user: Profile; permissions: Array<string> }
export type LoginResult = { token: string; expiresAt: Stamp; user: Profile; permissions: Array<string> }
export type Logout = { loggedOut: boolean }
export type ServiceInput = { category: Category; name: Text; defaultDurationMin: number; hourlyRate: Money; description: string }
export type Service = { serviceId: Id; isActive: boolean; category: Category; name: Text; defaultDurationMin: number; hourlyRate: Money; description: string }
export type ServiceStatus = { isActive: boolean }
export type StatusInput = { status: Account }
export type SkillInput = { serviceIds: Array<Id> }
export type Skills = { workerId: Id; serviceIds: Array<Id>; serviceItems: Array<Service> }
export type Counts = { total: number; active: number; paused: number }
export type Roles = { ELDER: Counts; WORKER: Counts; ADMIN: Counts }
export type CatalogStats = { total: number; active: number; inactive: number }
export type Coverage = { serviceId: Id; workerCount: number }
export type SkillStats = { totalMappings: number; workersWithSkills: number; perService: Array<Coverage> }
export type Overview = { users: Roles; services: CatalogStats; skills: SkillStats; modules: Array<Module> }
export type Contact = { address: Text; phone: Text }
export type Bill = { settlementId: Id; settlementType: 'ONCE_ORDER' | 'CONTRACT_PERIOD'; refId: Id; elderId: Id; workerId: Id; periodLabel: Text; amount: Money; status: BillState; createdAt: Stamp }
export type Review = { amount: Money; reason: Text }
export type Reason = { reason: Text }
export type Item = { serviceId: Id; minutes: Minutes }
export type QuotedItem = { serviceId: Id; minutes: Minutes; hourlyRate: Money }
export type OrderItem = { serviceId: Id; minutes: Minutes; serviceName: Text }
export type Window = { serviceDate: Day; startTime: Clock; endTime: Clock }
export type Availability = { availabilityId: Id; workerId: Id; serviceDate: Day; startTime: Clock; endTime: Clock }
export type Slot = { slotId: Id; ownerId: Id; sourceType: Source; status: 'LOCKED' | 'RELEASED'; serviceDate: Day; startTime: Clock; endTime: Clock }
export type Draft = { serviceDate: Day; startTime: Clock; endTime: Clock; items: Array<Item>; note?: string }
export type Submit = { serviceDate: Day; startTime: Clock; endTime: Clock; items: Array<QuotedItem>; note?: string; requestId: Id }
export type Quote = { eligibleCount: number; reasons: Array<string>; amount: Money; items: Array<QuotedItem> }
export type Reservation = { reservationId: Id; elderId: Id; status: ReservationState; items: Array<QuotedItem>; workerId?: Id; orderId?: Id; note?: string; serviceDate: Day; startTime: Clock; endTime: Clock }
export type Assignment = { assignmentId: Id; workerId: Id; reservationId: Id; score: number; reason: string; status: 'ACTIVE' | 'RETURNED' | 'CANCELLED' | 'FINISHED'; orderId?: Id; endReason?: string }
export type Visit = { orderId: Id; sourceType: Source; sourceId: Id; visitId: Id; planId?: Id; status: OrderState; items: Array<OrderItem>; elderId: Id; workerId: Id; serviceDate: Day; startTime: Clock; endTime: Clock }
export type FulfillmentRecord = { recordId: Id; orderId: Id; checkinAt?: Stamp; checkoutAt?: Stamp; actualMinutes?: number; summary?: string; confirmedAt?: Stamp; rating?: Stars; comment?: string }
export type Audit = { fromStatus?: OrderState; toStatus: OrderState; actorId: Id; reason: string; createdAt: Stamp }
export type Pass = { code: Code; expiresAt: Stamp }
export type CheckIn = { code: Code }
export type Checkout = { summary: Text }
export type Rating = { rating: Stars; comment?: string }
export type Issue = { kind: CaseKind; reason: Text }
export type Case = { caseId: Id; orderId: Id; kind: CaseKind; reason: Text; reportedBy: Id; createdAt: Stamp; decision?: 'TO_CONFIRM' | 'TERMINATE'; reviewerId?: Id; reviewNote?: string; reviewedAt?: Stamp }
export type Decision = { decision: 'TO_CONFIRM' | 'TERMINATE'; note: Text }
export type OnceReview = { bill: Bill; quotedAmount: Money; orderId: Id; exceptions: Array<Case> }
export type Terms = { frequency: 'WEEKLY' | 'MONTHLY'; weekdays?: Array<Weekday>; monthDay?: MonthDay; startTime: Clock; endTime: Clock; items: Array<Item>; monthlySalary: Money }
export type Proposal = { counterpartyId: Id; requestId: Id; startDate: Day; endDate: Day; terms: Terms; renewedFrom?: Id }
export type Contract = { contractId: Id; status: ContractState; startDate: Day; endDate: Day; planId: Id; versionNo: number; terms: Terms; pendingChangeId?: Id; elderId: Id; workerId: Id }
export type Amend = { kind: 'AMEND' | 'PAUSE' | 'RESUME' | 'LEAVE' | 'TERMINATE'; effectiveDate: Day; reason: Text; terms?: Terms }
export type Change = { changeId: Id; contractId: Id; kind: 'SIGN' | 'AMEND' | 'PAUSE' | 'RESUME' | 'LEAVE' | 'TERMINATE'; planId: Id; proposerId: Id; status: 'PENDING' | 'ACCEPTED' | 'REJECTED'; effectiveDate: Day; reason: Text; terms: Terms; votes: Array<Vote> }
export type Vote = { actorId: Id; approved: boolean; createdAt: Stamp }
export type Approval = { approved: boolean }
export type Collision = { serviceDate: Day; reason: Text }
export type Schedule = { windows: Array<Window>; skippedMonths: Array<string>; conflicts: Array<Collision> }
export type Occurrence = { visitId: Id; planId: Id; serviceDate: Day; status: 'SCHEDULED' | 'CANCELLED' | 'FINISHED'; orderId?: Id }
export type Delta = { kind: Text; serviceDate?: Day; orderId?: Id; reason: Text }
export type Adjustment = { reviewerId: Id; oldAmount: Money; newAmount: Money; reason: Text; createdAt: Stamp }
export type Payroll = { bill: Bill; periodStart: Day; periodEnd: Day; baseAmount: Money; differences: Array<Delta>; adjustments: Array<Adjustment> }
export type CloseMonth = { periodStart: Day }
export type Error = { code: number; message: string; data: Record<string, unknown> | null; timestamp: Stamp; traceId: Text }
export type ServicePage = { items: Array<Service>; total: number; page: number; pageSize: number }
export type UserPage = { items: Array<User>; total: number; page: number; pageSize: number }
export type BillPage = { items: Array<Bill>; total: number; page: number; pageSize: number }
export type AvailabilityPage = { items: Array<Availability>; total: number; page: number; pageSize: number }
export type SlotPage = { items: Array<Slot>; total: number; page: number; pageSize: number }
export type ReservationPage = { items: Array<Reservation>; total: number; page: number; pageSize: number }
export type OnceReviewPage = { items: Array<OnceReview>; total: number; page: number; pageSize: number }
export type VisitPage = { items: Array<Visit>; total: number; page: number; pageSize: number }
export type CasePage = { items: Array<Case>; total: number; page: number; pageSize: number }
export type ContractPage = { items: Array<Contract>; total: number; page: number; pageSize: number }
export type OccurrencePage = { items: Array<Occurrence>; total: number; page: number; pageSize: number }
export type PayrollPage = { items: Array<Payroll>; total: number; page: number; pageSize: number }
export type Transport = <T>(path: string, options: {
  method: 'GET' | 'POST' | 'PUT' | 'DELETE' | 'PATCH'
  body?: unknown
  skipAuth?: boolean
}) => Promise<{data:T; message:string; traceId:string}>

function suffix(query: object) {
  const params = new URLSearchParams()
  for (const [key, value] of Object.entries(query)) {
    if (value !== undefined) params.set(key, String(value))
  }
  return params.size ? '?' + params.toString() : ''
}

export function homeCare(apiRequest: Transport) {
  return {
    health: () =>
      apiRequest<Health>(`/api/common/health`, { method: 'GET', skipAuth: true }),
    modules: () =>
      apiRequest<Module[]>(`/api/common/modules`, { method: 'GET', skipAuth: true }),
    demo: () =>
      apiRequest<Demo[]>(`/api/common/auth/demo-accounts`, { method: 'GET', skipAuth: true }),
    login: (body: Login) =>
      apiRequest<LoginResult>(`/api/common/auth/login`, { method: 'POST', body, skipAuth: true }),
    me: () =>
      apiRequest<Session>(`/api/common/auth/me`, { method: 'GET' }),
    logout: () =>
      apiRequest<Logout>(`/api/common/auth/logout`, { method: 'POST' }),
    services: (query: { category?: Category; isActive?: boolean; keyword?: string; page?: number; pageSize?: number } = {}) =>
      apiRequest<ServicePage>(`/api/m1/services` + suffix(query), { method: 'GET' }),
    service: (serviceId: Id) =>
      apiRequest<Service>(`/api/m1/services/${encodeURIComponent(serviceId)}`, { method: 'GET' }),
    addService: (body: ServiceInput) =>
      apiRequest<Service>(`/api/m1/services`, { method: 'POST', body }),
    editService: (serviceId: Id, body: ServiceInput) =>
      apiRequest<Service>(`/api/m1/services/${encodeURIComponent(serviceId)}`, { method: 'PUT', body }),
    publish: (serviceId: Id, body: ServiceStatus) =>
      apiRequest<Service>(`/api/m1/services/${encodeURIComponent(serviceId)}/status`, { method: 'PATCH', body }),
    workers: (serviceId: Id) =>
      apiRequest<User[]>(`/api/m1/services/${encodeURIComponent(serviceId)}/workers`, { method: 'GET' }),
    users: (query: { role?: Role; status?: Account; page?: number; pageSize?: number } = {}) =>
      apiRequest<UserPage>(`/api/m1/users` + suffix(query), { method: 'GET' }),
    user: (userId: Id) =>
      apiRequest<Profile>(`/api/m1/users/${encodeURIComponent(userId)}`, { method: 'GET' }),
    editProfile: (body: ProfileInput) =>
      apiRequest<Profile>(`/api/m1/users/me/profile`, { method: 'PUT', body }),
    account: (userId: Id, body: StatusInput) =>
      apiRequest<User>(`/api/m1/users/${encodeURIComponent(userId)}/status`, { method: 'PATCH', body }),
    skills: (workerId: Id) =>
      apiRequest<Skills>(`/api/m1/workers/${encodeURIComponent(workerId)}/skills`, { method: 'GET' }),
    saveSkills: (workerId: Id, body: SkillInput) =>
      apiRequest<Skills>(`/api/m1/workers/${encodeURIComponent(workerId)}/skills`, { method: 'PUT', body }),
    overview: () =>
      apiRequest<Overview>(`/api/m1/admin/overview`, { method: 'GET' }),
    contact: (orderId: Id) =>
      apiRequest<Contact>(`/api/m1/orders/${encodeURIComponent(orderId)}/contact`, { method: 'GET' }),
    bills: (query: { status?: BillState; page?: number; pageSize?: number } = {}) =>
      apiRequest<BillPage>(`/api/m1/settlements` + suffix(query), { method: 'GET' }),
    availability: (query: { serviceDate?: Day; page?: number; pageSize?: number } = {}) =>
      apiRequest<AvailabilityPage>(`/api/m2/availability` + suffix(query), { method: 'GET' }),
    offer: (body: Window) =>
      apiRequest<Availability>(`/api/m2/availability`, { method: 'POST', body }),
    withdraw: (availabilityId: Id) =>
      apiRequest<Availability>(`/api/m2/availability/${encodeURIComponent(availabilityId)}`, { method: 'DELETE' }),
    slots: (query: { serviceDate?: Day; ownerId?: Id; page?: number; pageSize?: number } = {}) =>
      apiRequest<SlotPage>(`/api/m2/slots` + suffix(query), { method: 'GET' }),
    quote: (body: Draft) =>
      apiRequest<Quote>(`/api/m2/reservations/preview`, { method: 'POST', body }),
    reserve: (body: Submit) =>
      apiRequest<Reservation>(`/api/m2/reservations`, { method: 'POST', body }),
    reservations: (query: { status?: ReservationState; page?: number; pageSize?: number } = {}) =>
      apiRequest<ReservationPage>(`/api/m2/reservations` + suffix(query), { method: 'GET' }),
    reservation: (reservationId: Id) =>
      apiRequest<Reservation>(`/api/m2/reservations/${encodeURIComponent(reservationId)}`, { method: 'GET' }),
    assignments: (reservationId: Id) =>
      apiRequest<Assignment[]>(`/api/m2/reservations/${encodeURIComponent(reservationId)}/assignments`, { method: 'GET' }),
    retry: (reservationId: Id) =>
      apiRequest<Reservation>(`/api/m2/reservations/${encodeURIComponent(reservationId)}/retry`, { method: 'POST' }),
    cancel: (reservationId: Id, body: Reason) =>
      apiRequest<Reservation>(`/api/m2/reservations/${encodeURIComponent(reservationId)}/cancel`, { method: 'POST', body }),
    giveBack: (assignmentId: Id, body: Reason) =>
      apiRequest<Assignment>(`/api/m2/assignments/${encodeURIComponent(assignmentId)}/return`, { method: 'POST', body }),
    onceReviews: (query: { status?: BillState; page?: number; pageSize?: number } = {}) =>
      apiRequest<OnceReviewPage>(`/api/m2/settlements` + suffix(query), { method: 'GET' }),
    reviewOnce: (settlementId: Id, body: Review) =>
      apiRequest<Bill>(`/api/m2/settlements/${encodeURIComponent(settlementId)}/review`, { method: 'POST', body }),
    orders: (query: { status?: OrderState; serviceDate?: Day; sourceType?: Source; page?: number; pageSize?: number } = {}) =>
      apiRequest<VisitPage>(`/api/m3/orders` + suffix(query), { method: 'GET' }),
    order: (orderId: Id) =>
      apiRequest<Visit>(`/api/m3/orders/${encodeURIComponent(orderId)}`, { method: 'GET' }),
    record: (orderId: Id) =>
      apiRequest<FulfillmentRecord>(`/api/m3/orders/${encodeURIComponent(orderId)}/record`, { method: 'GET' }),
    events: (orderId: Id) =>
      apiRequest<Audit[]>(`/api/m3/orders/${encodeURIComponent(orderId)}/events`, { method: 'GET' }),
    issueCode: (orderId: Id) =>
      apiRequest<Pass>(`/api/m3/orders/${encodeURIComponent(orderId)}/code`, { method: 'POST' }),
    checkIn: (orderId: Id, body: CheckIn) =>
      apiRequest<Visit>(`/api/m3/orders/${encodeURIComponent(orderId)}/check-in`, { method: 'POST', body }),
    checkOut: (orderId: Id, body: Checkout) =>
      apiRequest<Visit>(`/api/m3/orders/${encodeURIComponent(orderId)}/check-out`, { method: 'POST', body }),
    complete: (orderId: Id) =>
      apiRequest<Visit>(`/api/m3/orders/${encodeURIComponent(orderId)}/confirm`, { method: 'POST' }),
    rate: (orderId: Id, body: Rating) =>
      apiRequest<FulfillmentRecord>(`/api/m3/orders/${encodeURIComponent(orderId)}/rating`, { method: 'POST', body }),
    report: (orderId: Id, body: Issue) =>
      apiRequest<Case>(`/api/m3/orders/${encodeURIComponent(orderId)}/exceptions`, { method: 'POST', body }),
    cases: (query: { orderId?: Id; page?: number; pageSize?: number } = {}) =>
      apiRequest<CasePage>(`/api/m3/exceptions` + suffix(query), { method: 'GET' }),
    resolve: (caseId: Id, body: Decision) =>
      apiRequest<Case>(`/api/m3/exceptions/${encodeURIComponent(caseId)}/resolve`, { method: 'POST', body }),
    preview: (body: Proposal) =>
      apiRequest<Schedule>(`/api/m4/contracts/preview`, { method: 'POST', body }),
    propose: (body: Proposal) =>
      apiRequest<Contract>(`/api/m4/contracts`, { method: 'POST', body }),
    contracts: (query: { status?: ContractState; page?: number; pageSize?: number } = {}) =>
      apiRequest<ContractPage>(`/api/m4/contracts` + suffix(query), { method: 'GET' }),
    contract: (contractId: Id) =>
      apiRequest<Contract>(`/api/m4/contracts/${encodeURIComponent(contractId)}`, { method: 'GET' }),
    occurrences: (contractId: Id, query: { serviceDate?: Day; page?: number; pageSize?: number } = {}) =>
      apiRequest<OccurrencePage>(`/api/m4/contracts/${encodeURIComponent(contractId)}/occurrences` + suffix(query), { method: 'GET' }),
    changes: (contractId: Id) =>
      apiRequest<Change[]>(`/api/m4/contracts/${encodeURIComponent(contractId)}/changes`, { method: 'GET' }),
    change: (contractId: Id, body: Amend) =>
      apiRequest<Change>(`/api/m4/contracts/${encodeURIComponent(contractId)}/changes`, { method: 'POST', body }),
    schedule: (changeId: Id) =>
      apiRequest<Schedule>(`/api/m4/changes/${encodeURIComponent(changeId)}/preview`, { method: 'GET' }),
    decide: (changeId: Id, body: Approval) =>
      apiRequest<Contract>(`/api/m4/changes/${encodeURIComponent(changeId)}/decision`, { method: 'POST', body }),
    payroll: (query: { status?: BillState; contractId?: Id; page?: number; pageSize?: number } = {}) =>
      apiRequest<PayrollPage>(`/api/m4/settlements` + suffix(query), { method: 'GET' }),
    closeMonth: (contractId: Id, body: CloseMonth) =>
      apiRequest<Payroll>(`/api/m4/contracts/${encodeURIComponent(contractId)}/close-month`, { method: 'POST', body }),
    reviewMonth: (settlementId: Id, body: Review) =>
      apiRequest<Payroll>(`/api/m4/settlements/${encodeURIComponent(settlementId)}/review`, { method: 'POST', body }),
  }
}
