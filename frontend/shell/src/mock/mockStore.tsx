import { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react';
import type { ReactNode } from 'react';
import type {
  ActionResult,
  CandidateMatchPreview,
  MockDatabase,
  PermissionCode,
  RoleCode,
  ServiceItem,
  ShellRuntimeContext,
  User,
} from '../types/domain';
import { INITIAL_MOCK_DB, ROLE_PERMISSIONS } from './seedData';

const STORAGE_KEY = 'home_care_m1_mock_db_v1';

function toMinutes(hhmm: string): number {
  const [h, m] = hhmm.split(':').map(Number);
  return h * 60 + m;
}

function isOverlap(startA: string, endA: string, startB: string, endB: string): boolean {
  // 左闭右开语义候选：[startA, endA) 与 [startB, endB) 相邻不算重叠
  return toMinutes(startA) < toMinutes(endB) && toMinutes(startB) < toMinutes(endA);
}

function nowStamp(): string {
  const d = new Date();
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

function loadInitialDb(): MockDatabase {
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (!raw) return structuredClone(INITIAL_MOCK_DB);
    return JSON.parse(raw) as MockDatabase;
  } catch {
    return structuredClone(INITIAL_MOCK_DB);
  }
}

interface MockShellProviderProps {
  children: ReactNode;
  activeRoute: string;
  onNavigate: (routeId: string) => void;
  onNotify: (msg: string, tone?: 'info' | 'success' | 'error') => void;
}

interface InternalStoreValue {
  ctx: ShellRuntimeContext;
  switchUserByRole: (role: RoleCode) => void;
  switchUserById: (userId: string) => void;
  activeRoute: string;
}

const ShellContext = createContext<InternalStoreValue | null>(null);

export function MockShellProvider({
  children,
  activeRoute,
  onNavigate,
  onNotify,
}: MockShellProviderProps) {
  const [db, setDb] = useState<MockDatabase>(() => loadInitialDb());
  const [currentUserId, setCurrentUserId] = useState<string>('U-ELDER-01');

  useEffect(() => {
    try {
      window.localStorage.setItem(STORAGE_KEY, JSON.stringify(db));
    } catch {
      // Ignore storage quota errors in restricted browsers
    }
  }, [db]);

  const currentUser: User = useMemo(() => {
    return db.users.find((u) => u.userId === currentUserId) ?? db.users[0];
  }, [db.users, currentUserId]);

  const hasPermission = useCallback(
    (perm: PermissionCode) => ROLE_PERMISSIONS[currentUser.role].includes(perm),
    [currentUser.role]
  );

  const switchUserByRole = useCallback(
    (role: RoleCode) => {
      const target = db.users.find((u) => u.role === role);
      if (target) {
        setCurrentUserId(target.userId);
        onNotify(`已切换身份：${target.name}（${role}）`, 'info');
      }
    },
    [db.users, onNotify]
  );

  const switchUserById = useCallback(
    (userId: string) => {
      const target = db.users.find((u) => u.userId === userId);
      if (target) {
        setCurrentUserId(target.userId);
        onNotify(`已切换账号：${target.name}`, 'info');
      }
    },
    [db.users, onNotify]
  );

  const previewMatch = useCallback(
    (
      serviceId: string,
      date: string,
      windowStart: string,
      windowEnd: string,
      elderId: string
    ) => {
      const elderConflictSlot = db.timeWindowSlots.find(
        (s) =>
          s.status === 'LOCKED' &&
          s.ownerUserId === elderId &&
          s.date === date &&
          isOverlap(s.startTime, s.endTime, windowStart, windowEnd)
      );

      const workers = db.users.filter((u) => u.role === 'WORKER');
      const candidates: CandidateMatchPreview[] = workers.map((worker) => {
        const hasSkill = Boolean(worker.skills?.includes(serviceId));
        const workerConflict = db.timeWindowSlots.find(
          (s) =>
            s.status === 'LOCKED' &&
            s.ownerUserId === worker.userId &&
            s.date === date &&
            isOverlap(s.startTime, s.endTime, windowStart, windowEnd)
        );
        const familiar = db.workOrders.some(
          (wo) => wo.elderId === elderId && wo.workerId === worker.userId && wo.status === 'COMPLETED'
        );

        const eligible = worker.status === 'ACTIVE' && hasSkill && !workerConflict;
        const reasons: string[] = [];
        let conflictDetail: string | undefined;

        if (!hasSkill) {
          conflictDetail = '未具备该项服务技能（硬约束不满足）';
        } else if (workerConflict) {
          conflictDetail = `时段冲突：${workerConflict.startTime}-${workerConflict.endTime}（${workerConflict.title}）`;
        } else {
          reasons.push('技能匹配', '无时间资源冲突');
          if (familiar) reasons.push('曾服务该老人（熟悉度加分）');
          if ((worker.rating ?? 0) >= 4.8) reasons.push(`历史高评价 ${worker.rating}`);
        }

        const score = eligible
          ? Math.round((worker.rating ?? 4.5) * 16 + (familiar ? 14 : 6))
          : 0;

        return { worker, eligible, conflictDetail, score, reasons };
      });

      candidates.sort((a, b) => Number(b.eligible) - Number(a.eligible) || b.score - a.score);

      return {
        elderConflict: elderConflictSlot
          ? `您在该时段已有安排：${elderConflictSlot.startTime}-${elderConflictSlot.endTime} ${elderConflictSlot.title}`
          : undefined,
        candidates,
      };
    },
    [db.timeWindowSlots, db.users, db.workOrders]
  );

  const createReservation = useCallback(
    (input: {
      serviceId: string;
      serviceDate: string;
      windowStart: string;
      windowEnd: string;
      requiredMinutes: number;
      note?: string;
    }): ActionResult => {
      if (!hasPermission('m2:reservation:create')) {
        return { ok: false, code: '403', message: '权限拒绝：仅老人角色可提交预约单。' };
      }
      if (toMinutes(input.windowEnd) <= toMinutes(input.windowStart)) {
        return { ok: false, code: '12001', message: '时间窗口无效：结束时间必须晚于开始时间。' };
      }
      const windowWidth = toMinutes(input.windowEnd) - toMinutes(input.windowStart);
      if (input.requiredMinutes > windowWidth) {
        return {
          ok: false,
          code: '12002',
          message: `所需时长（${input.requiredMinutes} 分钟）超出所选时间窗口宽度（${windowWidth} 分钟）。`,
        };
      }

      const { elderConflict, candidates } = previewMatch(
        input.serviceId,
        input.serviceDate,
        input.windowStart,
        input.windowEnd,
        currentUser.userId
      );
      if (elderConflict) {
        return { ok: false, code: '12003', message: `时间窗口冲突：${elderConflict}` };
      }

      const best = candidates.find((c) => c.eligible);
      const service = db.serviceItems.find((s) => s.serviceId === input.serviceId);
      const nextIndex = db.reservations.length + 1;
      const reservationId = `RES-2026-${String(nextIndex).padStart(2, '0')}`;

      if (!best) {
        setDb((prev) => ({
          ...prev,
          reservations: [
            {
              reservationId,
              elderId: currentUser.userId,
              serviceId: input.serviceId,
              serviceDate: input.serviceDate,
              windowStart: input.windowStart,
              windowEnd: input.windowEnd,
              requiredMinutes: input.requiredMinutes,
              status: 'NO_CANDIDATE',
              note: input.note,
              createdAt: nowStamp(),
            },
            ...prev.reservations,
          ],
        }));
        return {
          ok: false,
          code: '12004',
          message: '当前时间窗口暂无满足硬约束的可用劳务人员，已保留预约记录，建议调整时间窗口。',
        };
      }

      const orderId = `WO-2026-${101 + db.workOrders.length}`;
      const recordId = `FUL-${101 + db.fulfillmentRecords.length}`;
      const checkinCode = String(Math.floor(1000 + Math.random() * 9000));

      setDb((prev) => ({
        ...prev,
        reservations: [
          {
            reservationId,
            elderId: currentUser.userId,
            serviceId: input.serviceId,
            serviceDate: input.serviceDate,
            windowStart: input.windowStart,
            windowEnd: input.windowEnd,
            requiredMinutes: input.requiredMinutes,
            status: 'MATCHED',
            assignedWorkerId: best.worker.userId,
            matchScore: best.score,
            matchReason: best.reasons.join(' + '),
            note: input.note,
            createdAt: nowStamp(),
          },
          ...prev.reservations,
        ],
        timeWindowSlots: [
          {
            slotId: `SLOT-${String(prev.timeWindowSlots.length + 1).padStart(3, '0')}`,
            ownerUserId: currentUser.userId,
            ownerRole: 'ELDER',
            date: input.serviceDate,
            startTime: input.windowStart,
            endTime: input.windowEnd,
            occupancyType: 'TEMP_ORDER',
            sourceId: reservationId,
            title: `临时预约：${service?.name ?? input.serviceId}（${best.worker.name}）`,
            status: 'LOCKED',
          },
          {
            slotId: `SLOT-${String(prev.timeWindowSlots.length + 2).padStart(3, '0')}`,
            ownerUserId: best.worker.userId,
            ownerRole: 'WORKER',
            date: input.serviceDate,
            startTime: input.windowStart,
            endTime: input.windowEnd,
            occupancyType: 'TEMP_ORDER',
            sourceId: reservationId,
            title: `临时派单：${currentUser.name} ${service?.name ?? input.serviceId}`,
            status: 'LOCKED',
          },
          ...prev.timeWindowSlots,
        ],
        workOrders: [
          {
            orderId,
            sourceType: 'RESERVATION',
            sourceId: reservationId,
            idempotencyKey: reservationId,
            elderId: currentUser.userId,
            workerId: best.worker.userId,
            serviceIds: [input.serviceId],
            serviceDate: input.serviceDate,
            windowStart: input.windowStart,
            windowEnd: input.windowEnd,
            status: 'PENDING_VISIT',
            checkinCode,
            createdAt: nowStamp(),
          },
          ...prev.workOrders,
        ],
        fulfillmentRecords: [
          {
            recordId,
            orderId,
            elderConfirmedArrival: false,
            elderConfirmedDone: false,
          },
          ...prev.fulfillmentRecords,
        ],
      }));

      return {
        ok: true,
        message: `匹配成功！已指派 ${best.worker.name}（综合分 ${best.score}），生成工单 ${orderId}，服务码 ${checkinCode}。`,
      };
    },
    [currentUser.name, currentUser.userId, db.fulfillmentRecords.length, db.reservations.length, db.serviceItems, db.workOrders.length, hasPermission, previewMatch]
  );

  const confirmContract = useCallback(
    (contractId: string): ActionResult => {
      if (!hasPermission('m4:contract:confirm')) {
        return { ok: false, code: '403', message: '权限拒绝：仅服务双方可确认长期合同。' };
      }
      const contract = db.serviceContracts.find((c) => c.contractId === contractId);
      if (!contract) return { ok: false, code: '14001', message: '未找到对应合同。' };
      if (contract.status === 'ACTIVE') {
        return { ok: false, code: '14002', message: '该合同已处于生效状态。' };
      }

      // 校验下一周期排期是否与已有时间资源冲突（共享 M2 时间约束）
      const conflict = db.timeWindowSlots.find(
        (s) =>
          s.status === 'LOCKED' &&
          (s.ownerUserId === contract.elderId || s.ownerUserId === contract.workerId) &&
          s.date === contract.nextGenerateDate &&
          isOverlap(s.startTime, s.endTime, contract.windowStart, contract.windowEnd)
      );
      if (conflict) {
        return {
          ok: false,
          code: '14003',
          message: `合同首期排期（${contract.nextGenerateDate} ${contract.windowStart}-${contract.windowEnd}）与已有占用冲突：${conflict.title}`,
        };
      }

      const idempotencyKey = `${contract.contractId}:${contract.nextGenerateDate}`;
      const existingOrder = db.workOrders.find((wo) => wo.idempotencyKey === idempotencyKey);
      const orderId = `WO-2026-${101 + db.workOrders.length}`;
      const recordId = `FUL-${101 + db.fulfillmentRecords.length}`;
      const checkinCode = String(Math.floor(1000 + Math.random() * 9000));
      const worker = db.users.find((u) => u.userId === contract.workerId);
      const elder = db.users.find((u) => u.userId === contract.elderId);

      setDb((prev) => ({
        ...prev,
        serviceContracts: prev.serviceContracts.map((c) =>
          c.contractId === contractId
            ? { ...c, status: 'ACTIVE', elderConfirmed: true, workerConfirmed: true }
            : c
        ),
        timeWindowSlots: existingOrder
          ? prev.timeWindowSlots
          : [
              {
                slotId: `SLOT-${String(prev.timeWindowSlots.length + 1).padStart(3, '0')}`,
                ownerUserId: contract.elderId,
                ownerRole: 'ELDER',
                date: contract.nextGenerateDate,
                startTime: contract.windowStart,
                endTime: contract.windowEnd,
                occupancyType: 'CONTRACT',
                sourceId: contract.contractId,
                title: `长期合同：${worker?.name ?? contract.workerId}`,
                status: 'LOCKED',
              },
              {
                slotId: `SLOT-${String(prev.timeWindowSlots.length + 2).padStart(3, '0')}`,
                ownerUserId: contract.workerId,
                ownerRole: 'WORKER',
                date: contract.nextGenerateDate,
                startTime: contract.windowStart,
                endTime: contract.windowEnd,
                occupancyType: 'CONTRACT',
                sourceId: contract.contractId,
                title: `长期合同：${elder?.name ?? contract.elderId}`,
                status: 'LOCKED',
              },
              ...prev.timeWindowSlots,
            ],
        workOrders: existingOrder
          ? prev.workOrders
          : [
              {
                orderId,
                sourceType: 'CONTRACT',
                sourceId: contract.contractId,
                idempotencyKey,
                elderId: contract.elderId,
                workerId: contract.workerId,
                serviceIds: contract.serviceIds,
                serviceDate: contract.nextGenerateDate,
                windowStart: contract.windowStart,
                windowEnd: contract.windowEnd,
                status: 'PENDING_VISIT',
                checkinCode,
                createdAt: nowStamp(),
              },
              ...prev.workOrders,
            ],
        fulfillmentRecords: existingOrder
          ? prev.fulfillmentRecords
          : [
              {
                recordId,
                orderId,
                elderConfirmedArrival: false,
                elderConfirmedDone: false,
              },
              ...prev.fulfillmentRecords,
            ],
        settlementRecords: [
          {
            settlementId: `SET-2026-${String(prev.settlementRecords.length + 1).padStart(2, '0')}`,
            settlementType: 'CONTRACT_PERIOD',
            refId: contract.contractId,
            elderId: contract.elderId,
            workerId: contract.workerId,
            periodLabel: `${contract.startDate.slice(0, 7)} 合同周期薪资计划`,
            amount: contract.monthlySalary,
            status: 'PENDING',
            createdAt: nowStamp(),
          },
          ...prev.settlementRecords,
        ],
      }));

      return {
        ok: true,
        message: `合同 ${contractId} 已生效！已锁定共享时间资源并自动生成周期工单 ${existingOrder ? existingOrder.orderId : orderId}。`,
      };
    },
    [db.fulfillmentRecords.length, db.serviceContracts, db.timeWindowSlots, db.users, db.workOrders, hasPermission]
  );

  const generateNextContractOrder = useCallback(
    (contractId: string): ActionResult => {
      const contract = db.serviceContracts.find((c) => c.contractId === contractId);
      if (!contract || contract.status !== 'ACTIVE') {
        return { ok: false, code: '14004', message: '仅生效中的合同可触发周期工单生成。' };
      }
      const idempotencyKey = `${contract.contractId}:${contract.nextGenerateDate}`;
      const duplicated = db.workOrders.find((w) => w.idempotencyKey === idempotencyKey);
      if (duplicated) {
        return {
          ok: false,
          code: '13009',
          message: `幂等校验拦截：${contract.nextGenerateDate} 的周期工单（${duplicated.orderId}）已存在，未重复生成。`,
        };
      }

      const orderId = `WO-2026-${101 + db.workOrders.length}`;
      const recordId = `FUL-${101 + db.fulfillmentRecords.length}`;
      const checkinCode = String(Math.floor(1000 + Math.random() * 9000));
      setDb((prev) => ({
        ...prev,
        workOrders: [
          {
            orderId,
            sourceType: 'CONTRACT',
            sourceId: contract.contractId,
            idempotencyKey,
            elderId: contract.elderId,
            workerId: contract.workerId,
            serviceIds: contract.serviceIds,
            serviceDate: contract.nextGenerateDate,
            windowStart: contract.windowStart,
            windowEnd: contract.windowEnd,
            status: 'PENDING_VISIT',
            checkinCode,
            createdAt: nowStamp(),
          },
          ...prev.workOrders,
        ],
        fulfillmentRecords: [
          { recordId, orderId, elderConfirmedArrival: false, elderConfirmedDone: false },
          ...prev.fulfillmentRecords,
        ],
      }));
      return {
        ok: true,
        message: `已按合同 ${contractId} 生成 ${contract.nextGenerateDate} 周期工单 ${orderId}（再次点击将演示幂等防重）。`,
      };
    },
    [db.fulfillmentRecords.length, db.serviceContracts, db.workOrders]
  );

  const workerCheckIn = useCallback(
    (orderId: string, code: string): ActionResult => {
      if (!hasPermission('m3:workorder:checkin')) {
        return { ok: false, code: '403', message: '权限拒绝：仅劳务人员可执行到达签到。' };
      }
      const order = db.workOrders.find((o) => o.orderId === orderId);
      if (!order) return { ok: false, code: '13001', message: '工单不存在。' };
      if (order.workerId !== currentUser.userId) {
        return { ok: false, code: '13002', message: '越权拦截：不能对非本人负责的工单签到。' };
      }
      if (order.status !== 'PENDING_VISIT') {
        return { ok: false, code: '13003', message: `非法状态跳转：当前状态（${order.status}）不允许重复签到。` };
      }
      if (code.trim() !== order.checkinCode) {
        return { ok: false, code: '13004', message: `服务码核验失败（演示提示：该单服务码为 ${order.checkinCode}）。` };
      }
      setDb((prev) => ({
        ...prev,
        workOrders: prev.workOrders.map((o) =>
          o.orderId === orderId ? { ...o, status: 'IN_SERVICE' } : o
        ),
        fulfillmentRecords: prev.fulfillmentRecords.map((r) =>
          r.orderId === orderId ? { ...r, checkinAt: nowStamp() } : r
        ),
      }));
      return { ok: true, message: `工单 ${orderId} 签到成功，状态已转入「服务中」。` };
    },
    [currentUser.userId, db.workOrders, hasPermission]
  );

  const elderConfirmArrival = useCallback(
    (orderId: string): ActionResult => {
      if (!hasPermission('m3:workorder:confirm')) {
        return { ok: false, code: '403', message: '权限拒绝：仅老人角色可确认人员到达。' };
      }
      setDb((prev) => ({
        ...prev,
        fulfillmentRecords: prev.fulfillmentRecords.map((r) =>
          r.orderId === orderId ? { ...r, elderConfirmedArrival: true } : r
        ),
      }));
      return { ok: true, message: `已记录老人确认到达凭证（${orderId}）。` };
    },
    [hasPermission]
  );

  const workerCheckOut = useCallback(
    (orderId: string, summary: string): ActionResult => {
      if (!hasPermission('m3:workorder:checkin')) {
        return { ok: false, code: '403', message: '权限拒绝：仅劳务人员可执行完成签退。' };
      }
      const order = db.workOrders.find((o) => o.orderId === orderId);
      if (!order || order.status !== 'IN_SERVICE') {
        return { ok: false, code: '13005', message: '非法状态跳转：仅「服务中」工单可执行签退。' };
      }
      if (!summary.trim()) {
        return { ok: false, code: '13006', message: '请填写简明服务结果记录后再签退。' };
      }
      setDb((prev) => ({
        ...prev,
        workOrders: prev.workOrders.map((o) =>
          o.orderId === orderId ? { ...o, status: 'PENDING_CONFIRM' } : o
        ),
        fulfillmentRecords: prev.fulfillmentRecords.map((r) =>
          r.orderId === orderId
            ? {
                ...r,
                checkoutAt: nowStamp(),
                actualMinutes: toMinutes(order.windowEnd) - toMinutes(order.windowStart),
                serviceSummary: summary.trim(),
              }
            : r
        ),
      }));
      return { ok: true, message: `工单 ${orderId} 已签退，等待老人确认服务结果。` };
    },
    [db.workOrders, hasPermission]
  );

  const elderConfirmCompletion = useCallback(
    (orderId: string, rating: number, comment: string): ActionResult => {
      if (!hasPermission('m3:workorder:confirm')) {
        return { ok: false, code: '403', message: '权限拒绝：仅老人本人可确认完成与评价。' };
      }
      const order = db.workOrders.find((o) => o.orderId === orderId);
      if (!order || order.status !== 'PENDING_CONFIRM') {
        return { ok: false, code: '13007', message: '非法状态跳转：仅「待确认」工单可确认完成。' };
      }
      const svc = db.serviceItems.find((s) => s.serviceId === order.serviceIds[0]);
      const hours = (toMinutes(order.windowEnd) - toMinutes(order.windowStart)) / 60;
      const calcAmount = Math.round((svc?.hourlyRate ?? 45) * hours);

      setDb((prev) => ({
        ...prev,
        workOrders: prev.workOrders.map((o) =>
          o.orderId === orderId ? { ...o, status: 'COMPLETED' } : o
        ),
        fulfillmentRecords: prev.fulfillmentRecords.map((r) =>
          r.orderId === orderId
            ? { ...r, elderConfirmedDone: true, rating, reviewComment: comment.trim() || '服务已完成，确认无误。' }
            : r
        ),
        settlementRecords:
          order.sourceType === 'RESERVATION'
            ? [
                {
                  settlementId: `SET-2026-${String(prev.settlementRecords.length + 1).padStart(2, '0')}`,
                  settlementType: 'ONCE_ORDER',
                  refId: order.orderId,
                  elderId: order.elderId,
                  workerId: order.workerId,
                  periodLabel: `${order.serviceDate} 临时工单按次结算（${svc?.name ?? '上门服务'}）`,
                  amount: calcAmount,
                  status: 'RECORDED',
                  createdAt: nowStamp(),
                },
                ...prev.settlementRecords,
              ]
            : prev.settlementRecords,
      }));
      return {
        ok: true,
        message:
          order.sourceType === 'RESERVATION'
            ? `工单 ${orderId} 已确认完成（${rating} 星），并自动生成按次结算单 ¥${calcAmount}。`
            : `合同工单 ${orderId} 已确认完成（${rating} 星），履约凭证已归档至周期薪资核算。`,
      };
    },
    [db.serviceItems, db.workOrders, hasPermission]
  );

  const raiseException = useCallback(
    (orderId: string, reason: string): ActionResult => {
      if (!reason.trim()) {
        return { ok: false, code: '13008', message: '请填写异常或异议说明。' };
      }
      setDb((prev) => ({
        ...prev,
        workOrders: prev.workOrders.map((o) =>
          o.orderId === orderId ? { ...o, status: 'EXCEPTION' } : o
        ),
        fulfillmentRecords: prev.fulfillmentRecords.map((r) =>
          r.orderId === orderId ? { ...r, exceptionReason: reason.trim() } : r
        ),
      }));
      return { ok: true, message: `工单 ${orderId} 已标记为「履约异常」，转交平台后台审核。` };
    },
    []
  );

  const adminResolveException = useCallback(
    (orderId: string, decision: 'TO_CONFIRM' | 'TERMINATE', note: string): ActionResult => {
      if (!hasPermission('m3:exception:resolve')) {
        return { ok: false, code: '403', message: '权限拒绝：仅平台管理员可审结履约异常。' };
      }
      const nextStatus = decision === 'TO_CONFIRM' ? 'PENDING_CONFIRM' : 'TERMINATED';
      setDb((prev) => ({
        ...prev,
        workOrders: prev.workOrders.map((o) =>
          o.orderId === orderId ? { ...o, status: nextStatus } : o
        ),
        fulfillmentRecords: prev.fulfillmentRecords.map((r) =>
          r.orderId === orderId ? { ...r, resolutionNote: note.trim() || '平台已完成核验处理。' } : r
        ),
      }));
      return {
        ok: true,
        message: `异常工单 ${orderId} 已处理，状态流转为「${nextStatus === 'PENDING_CONFIRM' ? '待确认' : '已终止'}」。`,
      };
    },
    [hasPermission]
  );

  const adminToggleService = useCallback(
    (serviceId: string): ActionResult => {
      if (!hasPermission('m1:service:write')) {
        return { ok: false, code: '403', message: '权限拒绝：仅平台管理员可维护服务项目目录。' };
      }
      setDb((prev) => ({
        ...prev,
        serviceItems: prev.serviceItems.map((s) =>
          s.serviceId === serviceId ? { ...s, isActive: !s.isActive } : s
        ),
      }));
      return { ok: true, message: `已更新服务项目 ${serviceId} 的上架状态（老人端大厅同步生效）。` };
    },
    [hasPermission]
  );

  const adminAddService = useCallback(
    (input: Omit<ServiceItem, 'serviceId' | 'isActive'>): ActionResult => {
      if (!hasPermission('m1:service:write')) {
        return { ok: false, code: '403', message: '权限拒绝：仅平台管理员可新增服务项目。' };
      }
      const serviceId = `SVC-${String(db.serviceItems.length + 1).padStart(2, '0')}`;
      setDb((prev) => ({
        ...prev,
        serviceItems: [...prev.serviceItems, { ...input, serviceId, isActive: true }],
      }));
      return { ok: true, message: `已新增服务项目「${input.name}」（${serviceId}）。` };
    },
    [db.serviceItems.length, hasPermission]
  );

  const resetDemoData = useCallback(() => {
    const fresh = structuredClone(INITIAL_MOCK_DB);
    setDb(fresh);
    try {
      window.localStorage.removeItem(STORAGE_KEY);
    } catch {
      // ignore
    }
    onNotify('已重置全部 8 类核心对象的 Mock 演示数据。', 'info');
  }, [onNotify]);

  const ctx: ShellRuntimeContext = useMemo(
    () => ({
      currentUser,
      db,
      hasPermission,
      navigate: onNavigate,
      notify: onNotify,
      actions: {
        previewMatch,
        createReservation,
        confirmContract,
        generateNextContractOrder,
        workerCheckIn,
        elderConfirmArrival,
        workerCheckOut,
        elderConfirmCompletion,
        raiseException,
        adminResolveException,
        adminToggleService,
        adminAddService,
        resetDemoData,
      },
    }),
    [
      adminAddService,
      adminResolveException,
      adminToggleService,
      confirmContract,
      createReservation,
      currentUser,
      db,
      elderConfirmArrival,
      elderConfirmCompletion,
      generateNextContractOrder,
      hasPermission,
      onNavigate,
      onNotify,
      previewMatch,
      raiseException,
      resetDemoData,
      workerCheckIn,
      workerCheckOut,
    ]
  );

  const value = useMemo(
    () => ({ ctx, switchUserByRole, switchUserById, activeRoute }),
    [activeRoute, ctx, switchUserById, switchUserByRole]
  );

  return <ShellContext.Provider value={value}>{children}</ShellContext.Provider>;
}

export function useShell() {
  const value = useContext(ShellContext);
  if (!value) throw new Error('useShell must be used inside MockShellProvider');
  return value;
}
