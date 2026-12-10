import { useMemo, useState } from 'react';
import { CalendarClock, CheckCircle2, Clock, ShieldAlert } from 'lucide-react';
import { ModalDialog } from '@shell/components/ModalDialog';
import type { ServiceItem, ShellRuntimeContext } from '@shell/types/domain';

export function ElderHallView({ ctx }: { ctx: ShellRuntimeContext }) {
  const { db, currentUser, actions, notify, navigate } = ctx;
  const [selectedCategory, setSelectedCategory] = useState<string>('全部');
  const [bookingService, setBookingService] = useState<ServiceItem | null>(null);
  const [serviceDate, setServiceDate] = useState('2026-12-11');
  const [windowStart, setWindowStart] = useState('10:00');
  const [windowEnd, setWindowEnd] = useState('12:00');
  const [requiredMinutes, setRequiredMinutes] = useState(120);
  const [note, setNote] = useState('');

  const categories = ['全部', '保洁整理', '衣物洗护', '居家做饭', '日常协助'];
  const activeServices = db.serviceItems.filter(
    (s) => s.isActive && (selectedCategory === '全部' || s.category === selectedCategory)
  );

  const mySlots = db.timeWindowSlots.filter(
    (s) => s.ownerUserId === currentUser.userId && s.status === 'LOCKED'
  );
  const myPendingConfirm = db.workOrders.filter(
    (w) => w.elderId === currentUser.userId && w.status === 'PENDING_CONFIRM'
  );
  const myContracts = db.serviceContracts.filter((c) => c.elderId === currentUser.userId);

  const matchPreview = useMemo(() => {
    if (!bookingService) return null;
    return actions.previewMatch(
      bookingService.serviceId,
      serviceDate,
      windowStart,
      windowEnd,
      currentUser.userId
    );
  }, [actions, bookingService, currentUser.userId, serviceDate, windowEnd, windowStart]);

  const openBooking = (svc: ServiceItem) => {
    setBookingService(svc);
    setRequiredMinutes(svc.defaultDurationMin);
    setServiceDate('2026-12-11');
    setWindowStart('10:00');
    setWindowEnd('12:00');
    setNote('');
  };

  const submitBooking = (e: React.FormEvent) => {
    e.preventDefault();
    if (!bookingService) return;
    const res = actions.createReservation({
      serviceId: bookingService.serviceId,
      serviceDate,
      windowStart,
      windowEnd,
      requiredMinutes,
      note,
    });
    notify(res.message, res.ok ? 'success' : 'error');
    if (res.ok) setBookingService(null);
  };

  return (
    <div>
      <div className="page-header">
        <div>
          <span className="badge badge-brand">M1 平台框架 LIVE · 老人端线上服务大厅</span>
          <h1>您好，{currentUser.name}</h1>
          <p className="page-subtitle">
            私人生活时间默认完全自主；仅在您约定的服务窗口内安排上门协助。地址：{currentUser.address}
          </p>
        </div>
        <div style={{ display: 'flex', gap: '0.5rem', flexWrap: 'wrap' }}>
          <button
            type="button"
            className="btn"
            onClick={() => navigate('m3-fulfillment-view')}
          >
            待确认服务（{myPendingConfirm.length}）
          </button>
          <button
            type="button"
            className="btn btn-primary"
            onClick={() => navigate('m4-contract-view')}
          >
            我的长期合同（{myContracts.length}）
          </button>
        </div>
      </div>

      <section className="kpi-grid" aria-label="老人端服务概览">
        <div className="kpi-card">
          <div className="kpi-label">已约定上门窗口</div>
          <div className="kpi-value">{mySlots.length}</div>
          <div className="kpi-foot">其余时段均为自由私人时间</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-label">生效中长期合同</div>
          <div className="kpi-value">
            {myContracts.filter((c) => c.status === 'ACTIVE').length}
          </div>
          <div className="kpi-foot">固定窗口自动生单，免重复预约</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-label">待您确认的服务结果</div>
          <div className="kpi-value">{myPendingConfirm.length}</div>
          <div className="kpi-foot">确认后形成履约与评价凭证</div>
        </div>
      </section>

      <div className="card">
        <div className="card-head">
          <h2>我的已约定时间窗口（自主生活边界）</h2>
          <span className="badge badge-neutral">提示：预约 2026-12-11 09:00–11:00 可触发冲突拦截演示</span>
        </div>
        <div style={{ display: 'grid', gap: '0.55rem' }}>
          {mySlots.map((slot) => (
            <div
              key={slot.slotId}
              className={`timeline-pill ${slot.occupancyType === 'CONTRACT' ? 'contract' : 'temp'}`}
            >
              <div>
                <strong className="mono">
                  {slot.date} {slot.startTime}–{slot.endTime}
                </strong>{' '}
                <span>{slot.title}</span>
              </div>
              <span className={`badge ${slot.occupancyType === 'CONTRACT' ? 'badge-contract' : 'badge-temp'}`}>
                {slot.occupancyType === 'CONTRACT' ? '长期合同固定窗口' : '临时预约窗口'}
              </span>
            </div>
          ))}
        </div>
      </div>

      <div className="card">
        <div className="card-head">
          <h2>线上服务大厅目录</h2>
          <div style={{ display: 'flex', flexWrap: 'wrap', gap: '0.4rem' }} role="group" aria-label="服务分类筛选">
            {categories.map((cat) => (
              <button
                key={cat}
                type="button"
                className={`btn btn-sm ${selectedCategory === cat ? 'btn-primary' : ''}`}
                aria-pressed={selectedCategory === cat}
                onClick={() => setSelectedCategory(cat)}
              >
                {cat}
              </button>
            ))}
          </div>
        </div>

        <div className="grid-3">
          {activeServices.map((svc) => (
            <article
              key={svc.serviceId}
              className="card"
              style={{ marginBottom: 0, display: 'flex', flexDirection: 'column', justifyContent: 'space-between' }}
            >
              <div>
                <div className="card-head" style={{ marginBottom: '0.45rem' }}>
                  <span className="badge badge-brand">{svc.category}</span>
                  <strong style={{ color: 'var(--brand-primary)' }}>¥{svc.hourlyRate} / 小时</strong>
                </div>
                <h3 style={{ margin: '0 0 0.4rem' }}>{svc.name}</h3>
                <p className="field-hint" style={{ margin: '0 0 0.75rem' }}>
                  {svc.description}
                </p>
              </div>
              <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: '0.5rem' }}>
                <span className="field-hint" style={{ display: 'inline-flex', alignItems: 'center', gap: '0.25rem' }}>
                  <Clock size={14} aria-hidden="true" /> 建议 {svc.defaultDurationMin} 分钟
                </span>
                <button
                  type="button"
                  className="btn btn-primary btn-sm"
                  onClick={() => openBooking(svc)}
                >
                  <CalendarClock size={15} aria-hidden="true" />
                  预约临时窗口
                </button>
              </div>
            </article>
          ))}
        </div>
      </div>

      <ModalDialog
        open={Boolean(bookingService)}
        title={bookingService ? `预约临时服务窗口：${bookingService.name}` : '预约服务'}
        onClose={() => setBookingService(null)}
      >
        {bookingService && (
          <form className="form-grid" onSubmit={submitBooking}>
            <div className="form-row-2">
              <div className="field">
                <label htmlFor="book-date">预约日期</label>
                <input
                  id="book-date"
                  type="date"
                  required
                  value={serviceDate}
                  onChange={(e) => setServiceDate(e.target.value)}
                />
              </div>
              <div className="field">
                <label htmlFor="book-mins">所需服务时长（分钟）</label>
                <input
                  id="book-mins"
                  type="number"
                  min={30}
                  max={240}
                  step={30}
                  required
                  value={requiredMinutes}
                  onChange={(e) => setRequiredMinutes(Number(e.target.value))}
                />
              </div>
            </div>

            <div className="form-row-2">
              <div className="field">
                <label htmlFor="book-start">窗口开始时间</label>
                <input
                  id="book-start"
                  type="time"
                  required
                  value={windowStart}
                  onChange={(e) => setWindowStart(e.target.value)}
                />
              </div>
              <div className="field">
                <label htmlFor="book-end">窗口结束时间</label>
                <input
                  id="book-end"
                  type="time"
                  required
                  value={windowEnd}
                  onChange={(e) => setWindowEnd(e.target.value)}
                />
              </div>
            </div>

            <div className="field">
              <label htmlFor="book-note">补充需求说明（选填）</label>
              <textarea
                id="book-note"
                rows={2}
                placeholder="例如：少油少盐、重点擦拭厨房台面"
                value={note}
                onChange={(e) => setNote(e.target.value)}
              />
            </div>

            {matchPreview?.elderConflict ? (
              <div className="callout danger" role="alert">
                <ShieldAlert size={16} aria-hidden="true" style={{ verticalAlign: 'text-bottom', marginRight: 6 }} />
                <strong>时间窗口冲突拦截：</strong>
                {matchPreview.elderConflict}
              </div>
            ) : (
              <div className="callout" style={{ marginBottom: 0 }}>
                <strong>M2 硬约束过滤与候选排序预览：</strong>
                <ul style={{ margin: '0.45rem 0 0', paddingLeft: '1.2rem' }}>
                  {matchPreview?.candidates.map((c) => (
                    <li key={c.worker.userId} style={{ marginBottom: '0.25rem' }}>
                      <strong>{c.worker.name}</strong>：
                      {c.eligible ? (
                        <span style={{ color: 'var(--status-ok)' }}>
                          <CheckCircle2 size={14} aria-hidden="true" style={{ verticalAlign: 'text-bottom' }} /> 合格（分值{' '}
                          {c.score} · {c.reasons.join('、')}）
                        </span>
                      ) : (
                        <span style={{ color: 'var(--ink-muted)' }}>过滤淘汰（{c.conflictDetail}）</span>
                      )}
                    </li>
                  ))}
                </ul>
              </div>
            )}

            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '0.5rem' }}>
              <button type="button" className="btn" onClick={() => setBookingService(null)}>
                取消
              </button>
              <button type="submit" className="btn btn-primary">
                确认提交预约并生成临时工单
              </button>
            </div>
          </form>
        )}
      </ModalDialog>
    </div>
  );
}
