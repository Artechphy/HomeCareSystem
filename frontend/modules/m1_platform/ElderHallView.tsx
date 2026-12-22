import { useMemo, useState } from 'react';
import {
  CalendarClock,
  CheckCircle2,
  ClipboardCheck,
  Clock,
  FileText,
  KeyRound,
  ShieldAlert,
  Sparkles,
} from 'lucide-react';
import { ModalDialog } from '@shell/components/ModalDialog';
import type { ServiceItem, ShellRuntimeContext } from '@shell/types/domain';

export function ElderHallView({ ctx }: { ctx: ShellRuntimeContext }) {
  const { db, currentUser, actions, notify, navigate } = ctx;
  const [selectedCategory, setSelectedCategory] = useState<string>('全部');
  const [bookingService, setBookingService] = useState<ServiceItem | null>(null);
  const [bookingStep, setBookingStep] = useState<1 | 2 | 3>(1);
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
  const myNextVisit = db.workOrders.find(
    (w) => w.elderId === currentUser.userId && w.status === 'PENDING_VISIT'
  );
  const nextWorkerName = myNextVisit
    ? db.users.find((u) => u.userId === myNextVisit.workerId)?.name ?? myNextVisit.workerId
    : '';
  const myContracts = db.serviceContracts.filter((c) => c.elderId === currentUser.userId);
  const pendingContractCount = myContracts.filter((c) => c.status === 'PENDING_CONFIRM').length;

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
    setBookingStep(1);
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
    if (res.ok) setBookingService(null);
    notify(res.message, res.ok ? 'success' : 'error');
  };

  const scrollToServices = () => {
    document.getElementById('elder-service-catalog')?.scrollIntoView({ behavior: 'smooth' });
  };

  return (
    <div>
      {/* 政务蓝沉浸首屏 + 核心服务码蓝卡（参考国家医保 & 浙里办） */}
      <section className="gov-hero" aria-label="老人端首屏状态与服务码">
        <div className="gov-hero-top">
          <div>
            <h1 className="gov-hero-greeting">您好，{currentUser.name}</h1>
            <p className="gov-hero-sub">
              已约定 {mySlots.length} 个服务窗口 · 其余时段均为您的自主生活时间
            </p>
          </div>
          <span className="badge" style={{ background: 'rgba(255,255,255,0.2)', color: '#fff' }}>
            自主居家
          </span>
        </div>

        <div className="service-code-card">
          <div className="service-code-header">
            <span style={{ fontWeight: 800, display: 'inline-flex', alignItems: 'center', gap: 6 }}>
              <KeyRound size={18} color="#1677ff" aria-hidden="true" />
              下次上门签到服务码
            </span>
            <span className="badge badge-brand">核验防冒充</span>
          </div>

          {myNextVisit ? (
            <div style={{ display: 'flex', flexWrap: 'wrap', alignItems: 'center', justifyContent: 'space-between', gap: '0.6rem' }}>
              <div>
                <div style={{ fontWeight: 700, fontSize: '0.96rem' }}>
                  {myNextVisit.serviceDate} {myNextVisit.windowStart}–{myNextVisit.windowEnd}
                </div>
                <div className="field-hint">
                  上门人员：{nextWorkerName} · {myNextVisit.sourceType === 'CONTRACT' ? '长期合同固定上门' : '临时预约派单'}
                </div>
              </div>
              <div className="service-code-digits" aria-label={`签到服务码 ${myNextVisit.checkinCode}`}>
                {myNextVisit.checkinCode}
              </div>
            </div>
          ) : (
            <p className="field-hint" style={{ margin: 0 }}>
              近期暂无待上门工单，您可随时从下方大厅预约所需服务。
            </p>
          )}
        </div>
      </section>

      <div className="mobile-inner-pad">
        {/* 2 列柔和色块大卡片（参考国家医保大字版 & 支付宝关怀版） */}
        <section className="care-tile-grid" aria-label="高频核心入口">
          <button type="button" className="care-tile temp" onClick={scrollToServices}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <CalendarClock size={26} aria-hidden="true" />
              <span className="badge badge-temp">灵活预约</span>
            </div>
            <div>
              <div className="care-tile-title">预约上门服务</div>
              <div className="care-tile-desc">保洁、做饭、洗衣，自选窗口</div>
            </div>
          </button>

          <button
            type="button"
            className="care-tile contract"
            onClick={() => navigate('m4-contract-view')}
          >
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <FileText size={26} aria-hidden="true" />
              {pendingContractCount > 0 ? (
                <span className="badge badge-danger">{pendingContractCount} 份待确认</span>
              ) : (
                <span className="badge badge-contract">固定周期</span>
              )}
            </div>
            <div>
              <div className="care-tile-title">我的长期合同</div>
              <div className="care-tile-desc">固定人员与时段，免每次预约</div>
            </div>
          </button>

          <button
            type="button"
            className={`care-tile ${myPendingConfirm.length > 0 ? 'danger' : 'ok'}`}
            onClick={() => navigate('m3-fulfillment-view')}
          >
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <ClipboardCheck size={26} aria-hidden="true" />
              {myPendingConfirm.length > 0 ? (
                <span className="badge badge-danger">{myPendingConfirm.length} 单待确认</span>
              ) : (
                <span className="badge badge-ok">全部已结</span>
              )}
            </div>
            <div>
              <div className="care-tile-title">服务确认评价</div>
              <div className="care-tile-desc">核对服务结果、打分或提异议</div>
            </div>
          </button>

          <button
            type="button"
            className="care-tile ok"
            onClick={() => navigate('m2-dispatch-view')}
          >
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <Sparkles size={26} aria-hidden="true" />
              <span className="badge badge-ok">{mySlots.length} 个窗口</span>
            </div>
            <div>
              <div className="care-tile-title">我的时间窗口</div>
              <div className="care-tile-desc">查看合同与临时服务占用日历</div>
            </div>
          </button>
        </section>

        {/* 自主生活时间边界条 */}
        <section className="card">
          <div className="card-head">
            <h2>近期已约定上门窗口</h2>
            <span className="badge badge-neutral">其余均自由</span>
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
                  </strong>
                  <div style={{ fontSize: '0.9rem' }}>{slot.title}</div>
                </div>
                <span className={`badge ${slot.occupancyType === 'CONTRACT' ? 'badge-contract' : 'badge-temp'}`}>
                  {slot.occupancyType === 'CONTRACT' ? '长期合同' : '临时预约'}
                </span>
              </div>
            ))}
          </div>
        </section>

        {/* 服务项目大厅（大字大按钮单/双列） */}
        <section className="card" id="elder-service-catalog">
          <div className="card-head">
            <h2>线上服务大厅</h2>
            <span className="field-hint">点击即可三步完成预约</span>
          </div>

          <div
            style={{ display: 'flex', flexWrap: 'wrap', gap: '0.45rem', marginBottom: '0.9rem' }}
            role="group"
            aria-label="服务分类筛选"
          >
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

          <div className="grid-2">
            {activeServices.map((svc) => (
              <article
                key={svc.serviceId}
                className="card"
                style={{ marginBottom: 0, background: 'var(--bg-elevated)' }}
              >
                <div className="card-head" style={{ marginBottom: '0.4rem' }}>
                  <span className="badge badge-brand">{svc.category}</span>
                  <strong style={{ color: 'var(--brand-primary-deep)', fontSize: '1.05rem' }}>
                    ¥{svc.hourlyRate} / 小时
                  </strong>
                </div>
                <h3 style={{ margin: '0 0 0.35rem', fontSize: '1.08rem' }}>{svc.name}</h3>
                <p className="field-hint" style={{ margin: '0 0 0.85rem' }}>
                  {svc.description}
                </p>
                <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: '0.5rem' }}>
                  <span className="field-hint" style={{ display: 'inline-flex', alignItems: 'center', gap: 4 }}>
                    <Clock size={15} aria-hidden="true" /> 建议 {svc.defaultDurationMin} 分钟
                  </span>
                  <button
                    type="button"
                    className="btn btn-primary btn-sm"
                    onClick={() => openBooking(svc)}
                  >
                    预约此服务
                  </button>
                </div>
              </article>
            ))}
          </div>
        </section>
      </div>

      {/* 随申办「一件事三步法」预约向导弹窗 */}
      <ModalDialog
        open={Boolean(bookingService)}
        title={bookingService ? `三步预约：${bookingService.name}` : '预约服务'}
        onClose={() => setBookingService(null)}
      >
        {bookingService && (
          <form className="form-grid" onSubmit={submitBooking}>
            <ol className="stepper" aria-label="预约步骤进度">
              <li className={`stepper-item ${bookingStep === 1 ? 'active' : 'done'}`}>
                ① 确认服务
              </li>
              <li
                className={`stepper-item ${
                  bookingStep === 2 ? 'active' : bookingStep > 2 ? 'done' : ''
                }`}
              >
                ② 选上门窗口
              </li>
              <li className={`stepper-item ${bookingStep === 3 ? 'active' : ''}`}>
                ③ 核对并提交
              </li>
            </ol>

            {bookingStep === 1 && (
              <>
                <div className="callout" style={{ marginBottom: 0 }}>
                  <div style={{ fontWeight: 800, fontSize: '1.02rem', marginBottom: '0.25rem' }}>
                    {bookingService.name}（¥{bookingService.hourlyRate} / 小时）
                  </div>
                  <div>{bookingService.description}</div>
                </div>
                <div className="field">
                  <label htmlFor="book-mins">您本次需要的服务时长（分钟）</label>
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
                <div className="field">
                  <label htmlFor="book-note">饮食禁忌或特别叮嘱（选填）</label>
                  <textarea
                    id="book-note"
                    rows={2}
                    placeholder="例如：少油少盐、不需要动书桌物品"
                    value={note}
                    onChange={(e) => setNote(e.target.value)}
                  />
                </div>
                <button
                  type="button"
                  className="btn btn-primary btn-full"
                  onClick={() => setBookingStep(2)}
                >
                  下一步：选择上门时间窗口
                </button>
              </>
            )}

            {bookingStep === 2 && (
              <>
                <div className="field">
                  <label htmlFor="book-date">希望上门的日期</label>
                  <input
                    id="book-date"
                    type="date"
                    required
                    value={serviceDate}
                    onChange={(e) => setServiceDate(e.target.value)}
                  />
                  <span className="field-hint">
                    演示提示：选 2026-12-11 的 09:00–11:00 可立即体验合同窗口冲突拦截；选 13:00–15:00 可成功匹配。
                  </span>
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

                {matchPreview?.elderConflict ? (
                  <div className="callout danger" role="alert" style={{ marginBottom: 0 }}>
                    <ShieldAlert size={18} aria-hidden="true" style={{ verticalAlign: 'text-bottom', marginRight: 6 }} />
                    <strong>发现时间窗口冲突：</strong>
                    {matchPreview.elderConflict}。请改选其他空闲时段，系统绝不擅自改动您的合同窗口。
                  </div>
                ) : (
                  <div className="callout" style={{ marginBottom: 0 }}>
                    <CheckCircle2 size={16} aria-hidden="true" style={{ verticalAlign: 'text-bottom', marginRight: 6 }} />
                    该时间窗口与您已有合同及临时预约无冲突，可进入下一步查看匹配人员。
                  </div>
                )}

                <div style={{ display: 'flex', gap: '0.6rem' }}>
                  <button
                    type="button"
                    className="btn"
                    style={{ flex: 1 }}
                    onClick={() => setBookingStep(1)}
                  >
                    上一步
                  </button>
                  <button
                    type="button"
                    className="btn btn-primary"
                    style={{ flex: 2 }}
                    onClick={() => setBookingStep(3)}
                  >
                    下一步：查看候选人员
                  </button>
                </div>
              </>
            )}

            {bookingStep === 3 && (
              <>
                <div className="callout" style={{ marginBottom: 0 }}>
                  <div><strong>预约项目：</strong>{bookingService.name}（{requiredMinutes} 分钟）</div>
                  <div><strong>约定窗口：</strong>{serviceDate} {windowStart}–{windowEnd}</div>
                  {note && <div><strong>补充说明：</strong>{note}</div>}
                </div>

                {matchPreview?.elderConflict ? (
                  <div className="callout danger" role="alert" style={{ marginBottom: 0 }}>
                    <strong>当前窗口存在冲突：</strong>{matchPreview.elderConflict}
                  </div>
                ) : (
                  <div className="card" style={{ marginBottom: 0, background: 'var(--bg-elevated)' }}>
                    <strong style={{ display: 'block', marginBottom: '0.45rem' }}>
                      M2 硬约束过滤与软约束排序结果：
                    </strong>
                    <ul style={{ margin: 0, paddingLeft: '1.2rem' }}>
                      {matchPreview?.candidates.map((c) => (
                        <li key={c.worker.userId} style={{ marginBottom: '0.35rem' }}>
                          <strong>{c.worker.name}</strong>：
                          {c.eligible ? (
                            <span style={{ color: 'var(--status-ok)', fontWeight: 600 }}>
                              推荐匹配（分值 {c.score} · {c.reasons.join('、')}）
                            </span>
                          ) : (
                            <span style={{ color: 'var(--ink-secondary)' }}>
                              已过滤（{c.conflictDetail}）
                            </span>
                          )}
                        </li>
                      ))}
                    </ul>
                  </div>
                )}

                <div style={{ display: 'flex', gap: '0.6rem' }}>
                  <button
                    type="button"
                    className="btn"
                    style={{ flex: 1 }}
                    onClick={() => setBookingStep(2)}
                  >
                    修改时间
                  </button>
                  <button type="submit" className="btn btn-primary" style={{ flex: 2 }}>
                    确认提交并生成工单
                  </button>
                </div>
              </>
            )}
          </form>
        )}
      </ModalDialog>
    </div>
  );
}
