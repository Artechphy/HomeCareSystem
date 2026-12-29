import type { ServiceItem, User } from '@/types/domain';
import type { OrderStatus, VisitView } from '@/views/fulfillment/m3Api';

const WEEKDAYS_SHORT = ['日', '一', '二', '三', '四', '五', '六'];
const WEEKDAYS_FULL = ['星期日', '星期一', '星期二', '星期三', '星期四', '星期五', '星期六'];

/** Asia/Shanghai 业务当前日期与时刻 */
export function shanghaiNowParts(now = new Date()) {
  const formatter = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Asia/Shanghai',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  });
  const parts = formatter.formatToParts(now);
  const pick = (type: string) => parts.find((p) => p.type === type)?.value ?? '00';
  const year = Number(pick('year'));
  const month = Number(pick('month'));
  const day = Number(pick('day'));
  const hour = Number(pick('hour')) % 24;
  const minute = Number(pick('minute'));
  const isoDate = `${pick('year')}-${pick('month')}-${pick('day')}`;
  const clock = `${String(hour).padStart(2, '0')}:${String(minute).padStart(2, '0')}`;
  const weekdayIdx = new Date(`${isoDate}T12:00:00+08:00`).getDay();
  return {
    year,
    month,
    day,
    hour,
    minute,
    isoDate,
    clock,
    weekdayIdx,
    weekdayFull: WEEKDAYS_FULL[weekdayIdx],
    shortDateLabel: `${month}月${day}日 ${WEEKDAYS_FULL[weekdayIdx]}`,
    fullDateLabel: `${year}年${month}月${day}日 ${WEEKDAYS_FULL[weekdayIdx]}`,
  };
}

export function timeGreeting(hour: number): string {
  if (hour < 9) return '早上好';
  if (hour < 12) return '上午好';
  if (hour < 14) return '中午好';
  if (hour < 18) return '下午好';
  return '晚上好';
}

/** 构造以参考日所在周（周一至周日）的 7 天数组 */
export function buildWeekDays(anchorIsoDate: string): {
  isoDate: string;
  dayNum: number;
  weekdayShort: string;
  isMondayFirstIndex: number;
}[] {
  const anchor = new Date(`${anchorIsoDate}T12:00:00+08:00`);
  const dayOfWeek = anchor.getDay(); // 0=Sun..6=Sat
  const offsetToMonday = dayOfWeek === 0 ? -6 : 1 - dayOfWeek;
  const monday = new Date(anchor.getTime() + offsetToMonday * 86400000);
  const result = [];
  for (let i = 0; i < 7; i += 1) {
    const d = new Date(monday.getTime() + i * 86400000);
    const y = d.getUTCFullYear();
    const m = String(d.getUTCMonth() + 1).padStart(2, '0');
    const day = String(d.getUTCDate()).padStart(2, '0');
    const iso = `${y}-${m}-${day}`;
    const wd = new Date(`${iso}T12:00:00+08:00`).getDay();
    result.push({
      isoDate: iso,
      dayNum: Number(day),
      weekdayShort: WEEKDAYS_SHORT[wd],
      isMondayFirstIndex: i,
    });
  }
  return result;
}

export function relativeVisitDateLabel(serviceDate: string, todayIso: string): string {
  if (serviceDate === todayIso) return '今天';
  const todayMs = Date.parse(`${todayIso}T00:00:00+08:00`);
  const targetMs = Date.parse(`${serviceDate}T00:00:00+08:00`);
  const diffDays = Math.round((targetMs - todayMs) / 86400000);
  if (diffDays === 1) return '明天';
  if (diffDays === -1) return '昨天';
  const d = new Date(`${serviceDate}T12:00:00+08:00`);
  const month = d.getUTCMonth() + 1;
  const day = d.getUTCDate();
  if (diffDays >= 2 && diffDays <= 6) {
    return `周${WEEKDAYS_SHORT[d.getDay()]}`;
  }
  return `${month}月${day}日`;
}

export function timeMinutes(hhmm: string): number {
  const [h, m] = hhmm.split(':').map(Number);
  return (h || 0) * 60 + (m || 0);
}

export function formatDuration(startTime: string, endTime: string): string {
  const mins = Math.max(0, timeMinutes(endTime) - timeMinutes(startTime));
  if (mins >= 60 && mins % 60 === 0) {
    return `${mins / 60}小时`;
  }
  if (mins > 60) {
    const h = Math.floor(mins / 60);
    const r = mins % 60;
    return `${h}小时${r}分`;
  }
  return `${mins}分钟`;
}

export function formatTotalHours(totalMinutes: number): string {
  if (totalMinutes === 0) return '0小时';
  if (totalMinutes % 60 === 0) return `${totalMinutes / 60}小时`;
  return `${(totalMinutes / 60).toFixed(1)}小时`;
}

/**
 * 判断待上门工单是否处于“临近上门”可出码窗口：
 * 与后端 ServiceCodeCodec.ISSUE_EARLY_MINUTES 对齐（开始前 earlyMinutes 至窗口结束）。
 */
export function isNearVisitWindow(
  order: Pick<VisitView, 'status' | 'serviceDate' | 'startTime' | 'endTime'>,
  nowMs = Date.now(),
  earlyMinutes = 15
): boolean {
  if (order.status !== 'PENDING_VISIT') return false;
  const startMs = Date.parse(`${order.serviceDate}T${order.startTime}:00+08:00`);
  const endMs = Date.parse(`${order.serviceDate}T${order.endTime}:00+08:00`);
  if (Number.isNaN(startMs) || Number.isNaN(endMs)) return false;
  const earliestMs = startMs - earlyMinutes * 60 * 1000;
  return nowMs >= earliestMs && nowMs < endMs;
}

export function formatCurrency(value: number | null | undefined): string {
  if (value === null || value === undefined || Number.isNaN(value)) return '—';
  return `¥${value.toLocaleString('zh-CN', {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  })}`;
}

export function formatCompactClock(isoOrStamp?: string | null): string {
  if (!isoOrStamp) return '—';
  const d = new Date(isoOrStamp);
  if (Number.isNaN(d.getTime())) {
    const m = isoOrStamp.match(/\d{2}:\d{2}/);
    return m ? m[0] : isoOrStamp;
  }
  const formatter = new Intl.DateTimeFormat('en-GB', {
    timeZone: 'Asia/Shanghai',
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  });
  return formatter.format(d);
}

export function resolveDisplayName(
  userId: string | null | undefined,
  directory: Map<string, string>,
  fallbackUsers?: User[]
): string {
  if (!userId) return '待指派';
  const hit = directory.get(userId);
  if (hit) return hit;
  const fromList = fallbackUsers?.find((u) => u.userId === userId)?.name;
  return fromList ?? userId;
}

export function summarizeOrderServices(
  order: Pick<VisitView, 'items'>,
  serviceMap?: Map<string, ServiceItem>
): string {
  if (!order.items || order.items.length === 0) return '居家上门服务';
  return order.items
    .map((it) => it.serviceName || serviceMap?.get(it.serviceId)?.name || it.serviceId)
    .join('、');
}

export function elderStatusLabel(status: OrderStatus, nearVisit: boolean): string {
  switch (status) {
    case 'PENDING_VISIT':
      return nearVisit ? '等待上门' : '已安排服务人员';
    case 'IN_SERVICE':
      return '正在为您服务';
    case 'PENDING_CONFIRM':
      return '请确认服务结果';
    case 'EXCEPTION':
      return '问题处理中';
    case 'COMPLETED':
      return '服务已完成';
    case 'CANCELLED':
      return '已取消';
    case 'TERMINATED':
      return '已终止';
  }
}

export function workerStatusLabel(status: OrderStatus): string {
  switch (status) {
    case 'PENDING_VISIT':
      return '待上门';
    case 'IN_SERVICE':
      return '服务中';
    case 'PENDING_CONFIRM':
      return '等待老人确认';
    case 'EXCEPTION':
      return '异常处理中';
    case 'COMPLETED':
      return '已完成';
    case 'CANCELLED':
      return '已取消';
    case 'TERMINATED':
      return '已终止';
  }
}

export function adminStatusLabel(status: OrderStatus): string {
  switch (status) {
    case 'PENDING_VISIT':
      return '待履约';
    case 'IN_SERVICE':
      return '履约中';
    case 'PENDING_CONFIRM':
      return '待确认';
    case 'EXCEPTION':
      return '待裁决/异常';
    case 'COMPLETED':
      return '已完成';
    case 'CANCELLED':
      return '已取消';
    case 'TERMINATED':
      return '已终止';
  }
}

export function sortOrdersBySchedule(orders: VisitView[]): VisitView[] {
  return [...orders].sort((a, b) => {
    if (a.serviceDate !== b.serviceDate) return a.serviceDate.localeCompare(b.serviceDate);
    return a.startTime.localeCompare(b.startTime);
  });
}

/** 选出首页最优先展示的一单 */
export function pickPrimaryVisit(orders: VisitView[], todayIso: string): VisitView | null {
  const active = orders.filter((o) =>
    ['PENDING_VISIT', 'IN_SERVICE', 'PENDING_CONFIRM', 'EXCEPTION'].includes(o.status)
  );
  if (active.length === 0) return null;

  const scoreStatus = (s: OrderStatus) => {
    if (s === 'IN_SERVICE') return 0;
    if (s === 'PENDING_VISIT') return 1;
    if (s === 'PENDING_CONFIRM') return 2;
    if (s === 'EXCEPTION') return 3;
    return 9;
  };

  return [...active].sort((a, b) => {
    const aToday = a.serviceDate === todayIso ? 0 : a.serviceDate > todayIso ? 1 : 2;
    const bToday = b.serviceDate === todayIso ? 0 : b.serviceDate > todayIso ? 1 : 2;
    if (aToday !== bToday) return aToday - bToday;
    const sa = scoreStatus(a.status);
    const sb = scoreStatus(b.status);
    if (sa !== sb) return sa - sb;
    if (a.serviceDate !== b.serviceDate) return a.serviceDate.localeCompare(b.serviceDate);
    return a.startTime.localeCompare(b.startTime);
  })[0];
}
