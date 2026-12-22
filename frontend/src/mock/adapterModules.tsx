import { useState } from 'react';
import type { ModulePlugin, ShellRuntimeContext } from '../types/domain';
import { WORK_ORDER_STATUS_LABELS } from './seedData';

function getUserName(ctx: ShellRuntimeContext, userId?: string): string {
  if (!userId) return '待指派';
  return ctx.db.users.find((u) => u.userId === userId)?.name ?? userId;
}

function getServiceNames(ctx: ShellRuntimeContext, ids: string[]): string {
  return ids
    .map((id) => ctx.db.serviceItems.find((s) => s.serviceId === id)?.name ?? id)
    .join('、');
}

function DispatchMockView({ ctx }: { ctx: ShellRuntimeContext }) {
  const { db, currentUser } = ctx;
  const isElder = currentUser.role === 'ELDER';
  const slots = isElder
    ? db.timeWindowSlots.filter((s) => s.ownerUserId === currentUser.userId)
    : db.timeWindowSlots;
  const reservations = isElder
    ? db.reservations.filter((r) => r.elderId === currentUser.userId)
    : db.reservations;

  return (
    <div>
      <div className="page-header">
        <div>
          <span className="badge badge-temp">M2 契约 Mock 视图 · 等待 feat/m2-dispatch 接入真实模块</span>
          <h1>时间窗口与预约派单视图</h1>
          <p className="page-subtitle">
            展示共享时间资源占用（合同固定窗口 + 临时预约窗口）与单次预约派单匹配结果。
          </p>
        </div>
        {isElder && (
          <button
            type="button"
            className="btn btn-primary"
            onClick={() => ctx.navigate('m1-elder-hall')}
          >
            前往服务大厅发起新预约
          </button>
        )}
      </div>

      <div className="callout">
        <strong>设计原则校验：</strong>私人时间是默认状态，仅下方锁定的时间窗口允许服务介入；临时派单与长期合同共用同一份{' '}
        <code className="mono">TimeWindowSlot</code> 冲突约束。
      </div>

      <div className="card">
        <div className="card-head">
          <h2>共享时间资源占用表（TimeWindowSlot）</h2>
          <span className="badge badge-neutral">共 {slots.length} 条锁定窗口</span>
        </div>
        <div className="table-wrapper" tabIndex={0} role="region" aria-labelledby="cap-slots">
          <table className="data-table">
            <caption id="cap-slots">时间窗口与资源占用 Mock 数据</caption>
            <thead>
              <tr>
                <th scope="col">Slot ID</th>
                <th scope="col">主体（角色）</th>
                <th scope="col">日期与窗口</th>
                <th scope="col">占用来源类型</th>
                <th scope="col">来源单号</th>
                <th scope="col">占用说明</th>
              </tr>
            </thead>
            <tbody>
              {slots.map((s) => (
                <tr key={s.slotId}>
                  <th scope="row" className="mono">{s.slotId}</th>
                  <td>
                    {getUserName(ctx, s.ownerUserId)}（{s.ownerRole === 'ELDER' ? '老人' : '劳务'}）
                  </td>
                  <td className="mono">
                    {s.date} {s.startTime}–{s.endTime}
                  </td>
                  <td>
                    <span className={`badge ${s.occupancyType === 'CONTRACT' ? 'badge-contract' : 'badge-temp'}`}>
                      {s.occupancyType === 'CONTRACT' ? '长期合同占用' : '临时预约占用'}
                    </span>
                  </td>
                  <td className="mono">{s.sourceId}</td>
                  <td>{s.title}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>

      <div className="card">
        <div className="card-head">
          <h2>临时预约单记录（Reservation）</h2>
          <span className="badge badge-neutral">共 {reservations.length} 条</span>
        </div>
        <div className="table-wrapper" tabIndex={0} role="region" aria-labelledby="cap-res">
          <table className="data-table">
            <caption id="cap-res">预约单与派单匹配结果 Mock 数据</caption>
            <thead>
              <tr>
                <th scope="col">预约单号</th>
                <th scope="col">老人</th>
                <th scope="col">服务项目</th>
                <th scope="col">预约窗口 / 所需时长</th>
                <th scope="col">匹配结果</th>
                <th scope="col">指派劳务 / 评分依据</th>
              </tr>
            </thead>
            <tbody>
              {reservations.map((r) => (
                <tr key={r.reservationId}>
                  <th scope="row" className="mono">{r.reservationId}</th>
                  <td>{getUserName(ctx, r.elderId)}</td>
                  <td>{getServiceNames(ctx, [r.serviceId])}</td>
                  <td className="mono">
                    {r.serviceDate} {r.windowStart}–{r.windowEnd}（{r.requiredMinutes}m）
                  </td>
                  <td>
                    <span className={`badge ${r.status === 'MATCHED' ? 'badge-ok' : 'badge-warn'}`}>
                      {r.status}
                    </span>
                  </td>
                  <td>
                    {getUserName(ctx, r.assignedWorkerId)}
                    {r.matchScore ? `（分值 ${r.matchScore}）` : ''}
                    {r.matchReason ? <div className="field-hint">{r.matchReason}</div> : null}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
}

function FulfillmentMockView({ ctx }: { ctx: ShellRuntimeContext }) {
  const { db, currentUser, actions, notify } = ctx;
  const [ratingMap, setRatingMap] = useState<Record<string, number>>({});
  const [commentMap, setCommentMap] = useState<Record<string, string>>({});
  const [reasonMap, setReasonMap] = useState<Record<string, string>>({});

  const orders =
    currentUser.role === 'ELDER'
      ? db.workOrders.filter((w) => w.elderId === currentUser.userId)
      : currentUser.role === 'WORKER'
        ? db.workOrders.filter((w) => w.workerId === currentUser.userId)
        : db.workOrders;

  return (
    <div>
      <div className="page-header">
        <div>
          <span className="badge badge-brand">M3 契约 Mock 视图 · 等待 feat/m3-fulfillment 接入真实模块</span>
          <h1>统一工单与打卡履约视图</h1>
          <p className="page-subtitle">
            预约临时工单与长期合同工单共享同一套 7 态状态机、到达确认、完成确认与异常处理流。
          </p>
        </div>
      </div>

      <div className="grid-2">
        {orders.map((wo) => {
          const rec = db.fulfillmentRecords.find((r) => r.orderId === wo.orderId);
          return (
            <article className="card" key={wo.orderId}>
              <div className="card-head">
                <div>
                  <span className="mono" style={{ fontWeight: 700 }}>{wo.orderId}</span>{' '}
                  <span className={`badge ${wo.sourceType === 'CONTRACT' ? 'badge-contract' : 'badge-temp'}`}>
                    {wo.sourceType === 'CONTRACT' ? `合同工单 · ${wo.sourceId}` : `临时工单 · ${wo.sourceId}`}
                  </span>
                </div>
                <span
                  className={`badge ${
                    wo.status === 'COMPLETED'
                      ? 'badge-ok'
                      : wo.status === 'EXCEPTION'
                        ? 'badge-danger'
                        : 'badge-warn'
                  }`}
                >
                  {WORK_ORDER_STATUS_LABELS[wo.status] ?? wo.status}
                </span>
              </div>

              <p style={{ margin: '0 0 0.5rem', fontWeight: 600 }}>
                {getServiceNames(ctx, wo.serviceIds)}
              </p>
              <p className="field-hint" style={{ margin: '0 0 0.75rem' }}>
                时间：{wo.serviceDate} {wo.windowStart}–{wo.windowEnd} ｜ 老人：{getUserName(ctx, wo.elderId)} ｜ 劳务：
                {getUserName(ctx, wo.workerId)} ｜ 签到服务码：<strong className="mono">{wo.checkinCode}</strong>
              </p>

              <div className="callout" style={{ marginBottom: '0.75rem', fontSize: '0.84rem' }}>
                <div>签到时间：{rec?.checkinAt ?? '尚未签到'}（老人确认到达：{rec?.elderConfirmedArrival ? '已确认' : '未确认'}）</div>
                <div>签退时间：{rec?.checkoutAt ?? '尚未签退'}（老人确认完成：{rec?.elderConfirmedDone ? '已确认' : '未确认'}）</div>
                {rec?.serviceSummary ? <div>服务记录：{rec.serviceSummary}</div> : null}
                {rec?.rating ? <div>评价：{rec.rating} 星 · {rec.reviewComment}</div> : null}
                {rec?.exceptionReason ? <div style={{ color: 'var(--status-danger)' }}>异常原因：{rec.exceptionReason}</div> : null}
                {rec?.resolutionNote ? <div>平台处理：{rec.resolutionNote}</div> : null}
              </div>

              {currentUser.role === 'ELDER' && wo.status === 'IN_SERVICE' && !rec?.elderConfirmedArrival && (
                <button
                  type="button"
                  className="btn btn-primary btn-sm"
                  onClick={() => {
                    const res = actions.elderConfirmArrival(wo.orderId);
                    notify(res.message, res.ok ? 'success' : 'error');
                  }}
                >
                  确认劳务人员已到达
                </button>
              )}

              {currentUser.role === 'ELDER' && wo.status === 'PENDING_CONFIRM' && (
                <div className="form-grid" style={{ marginTop: '0.5rem' }}>
                  <div className="form-row-2">
                    <div className="field">
                      <label htmlFor={`rate-${wo.orderId}`}>服务评分（1-5星）</label>
                      <select
                        id={`rate-${wo.orderId}`}
                        value={ratingMap[wo.orderId] ?? 5}
                        onChange={(e) =>
                          setRatingMap((prev) => ({ ...prev, [wo.orderId]: Number(e.target.value) }))
                        }
                      >
                        <option value={5}>5 星（非常满意）</option>
                        <option value={4}>4 星（满意）</option>
                        <option value={3}>3 星（一般）</option>
                        <option value={2}>2 星（有待改进）</option>
                        <option value={1}>1 星（不满意）</option>
                      </select>
                    </div>
                    <div className="field">
                      <label htmlFor={`cmt-${wo.orderId}`}>评价或异议说明</label>
                      <input
                        id={`cmt-${wo.orderId}`}
                        type="text"
                        placeholder="如：服务准时细致，或填写异议原因"
                        value={commentMap[wo.orderId] ?? ''}
                        onChange={(e) =>
                          setCommentMap((prev) => ({ ...prev, [wo.orderId]: e.target.value }))
                        }
                      />
                    </div>
                  </div>
                  <div style={{ display: 'flex', flexWrap: 'wrap', gap: '0.5rem' }}>
                    <button
                      type="button"
                      className="btn btn-primary btn-sm"
                      onClick={() => {
                        const res = actions.elderConfirmCompletion(
                          wo.orderId,
                          ratingMap[wo.orderId] ?? 5,
                          commentMap[wo.orderId] ?? ''
                        );
                        notify(res.message, res.ok ? 'success' : 'error');
                      }}
                    >
                      确认服务完成并归档
                    </button>
                    <button
                      type="button"
                      className="btn btn-danger btn-sm"
                      onClick={() => {
                        const res = actions.raiseException(
                          wo.orderId,
                          commentMap[wo.orderId] || reasonMap[wo.orderId] || '老人对服务完成情况提出异议'
                        );
                        notify(res.message, res.ok ? 'success' : 'error');
                      }}
                    >
                      提出异议（转异常）
                    </button>
                  </div>
                </div>
              )}

              {currentUser.role === 'ADMIN' && wo.status === 'EXCEPTION' && (
                <div className="form-grid" style={{ marginTop: '0.5rem' }}>
                  <div className="field">
                    <label htmlFor={`res-${wo.orderId}`}>平台核验意见</label>
                    <input
                      id={`res-${wo.orderId}`}
                      type="text"
                      placeholder="例如：经核实确有迟到，协商折减后转回待确认"
                      value={reasonMap[wo.orderId] ?? ''}
                      onChange={(e) =>
                        setReasonMap((prev) => ({ ...prev, [wo.orderId]: e.target.value }))
                      }
                    />
                  </div>
                  <div style={{ display: 'flex', gap: '0.5rem' }}>
                    <button
                      type="button"
                      className="btn btn-primary btn-sm"
                      onClick={() => {
                        const res = actions.adminResolveException(
                          wo.orderId,
                          'TO_CONFIRM',
                          reasonMap[wo.orderId] ?? ''
                        );
                        notify(res.message, res.ok ? 'success' : 'error');
                      }}
                    >
                      审核修正 → 转待确认
                    </button>
                    <button
                      type="button"
                      className="btn btn-danger btn-sm"
                      onClick={() => {
                        const res = actions.adminResolveException(
                          wo.orderId,
                          'TERMINATE',
                          reasonMap[wo.orderId] ?? ''
                        );
                        notify(res.message, res.ok ? 'success' : 'error');
                      }}
                    >
                      无法继续 → 终止工单
                    </button>
                  </div>
                </div>
              )}
            </article>
          );
        })}
      </div>
    </div>
  );
}

function ContractMockView({ ctx }: { ctx: ShellRuntimeContext }) {
  const { db, currentUser, actions, notify } = ctx;
  const weekdayLabel = (days: number[]) =>
    days.map((d) => ['一', '二', '三', '四', '五', '六', '日'][d - 1]).join('、');

  const contracts =
    currentUser.role === 'ELDER'
      ? db.serviceContracts.filter((c) => c.elderId === currentUser.userId)
      : currentUser.role === 'WORKER'
        ? db.serviceContracts.filter((c) => c.workerId === currentUser.userId)
        : db.serviceContracts;

  return (
    <div>
      <div className="page-header">
        <div>
          <span className="badge badge-contract">M4 契约 Mock 视图 · 等待 feat/m4-contract 接入真实模块</span>
          <h1>长期服务合同与周期计划视图</h1>
          <p className="page-subtitle">
            通过长期合同锁定固定周期时间窗口，自动幂等生成统一工单，并关联固定周期薪资结算记录。
          </p>
        </div>
      </div>

      <div className="grid-2">
        {contracts.map((c) => (
          <article className="card" key={c.contractId}>
            <div className="card-head">
              <div>
                <span className="mono" style={{ fontWeight: 700 }}>{c.contractId}</span>{' '}
                <span className={`badge ${c.status === 'ACTIVE' ? 'badge-ok' : 'badge-warn'}`}>
                  {c.status === 'ACTIVE' ? '已生效' : '待双方确认'}
                </span>
              </div>
              <strong style={{ color: 'var(--brand-primary)' }}>¥{c.monthlySalary} / 月</strong>
            </div>

            <p style={{ margin: '0 0 0.45rem', fontWeight: 600 }}>
              服务内容：{getServiceNames(ctx, c.serviceIds)}
            </p>
            <p className="field-hint" style={{ margin: '0 0 0.5rem' }}>
              服务双方：老人 {getUserName(ctx, c.elderId)} ↔ 固定劳务 {getUserName(ctx, c.workerId)}
            </p>
            <p className="field-hint" style={{ margin: '0 0 0.75rem' }}>
              合同期限：{c.startDate} 至 {c.endDate} ｜ 固定周期：每周{weekdayLabel(c.weekdays)}{' '}
              {c.windowStart}–{c.windowEnd} ｜ 下一排期日：<span className="mono">{c.nextGenerateDate}</span>
            </p>

            <div style={{ display: 'flex', flexWrap: 'wrap', gap: '0.5rem' }}>
              {c.status === 'PENDING_CONFIRM' && ctx.hasPermission('m4:contract:confirm') && (
                <button
                  type="button"
                  className="btn btn-primary btn-sm"
                  onClick={() => {
                    const res = actions.confirmContract(c.contractId);
                    notify(res.message, res.ok ? 'success' : 'error');
                  }}
                >
                  双方确认合同生效（锁定时间并生单）
                </button>
              )}
              {c.status === 'ACTIVE' && (
                <button
                  type="button"
                  className="btn btn-sm"
                  onClick={() => {
                    const res = actions.generateNextContractOrder(c.contractId);
                    notify(res.message, res.ok ? 'success' : 'error');
                  }}
                >
                  触发下一周期工单生成（含幂等防重）
                </button>
              )}
            </div>
          </article>
        ))}
      </div>
    </div>
  );
}

export const FALLBACK_MOCK_PLUGINS: ModulePlugin[] = [
  {
    id: 'm2_dispatch',
    name: '派单算法与时间窗口匹配',
    owner: '成员二',
    branch: 'feat/m2-dispatch',
    mode: 'MOCK_ADAPTER',
    summary: '当前由壳内置契约 Mock 视图承接；待成员二合入 frontend/modules/m2_dispatch/plugin.tsx 自动无缝替换。',
    routes: [
      {
        id: 'm2-dispatch-view',
        label: '时间窗口与预约派单',
        description: '查看共享时间窗口占用与临时预约单匹配记录',
        allowedRoles: ['ELDER', 'ADMIN'],
        portal: 'ELDER',
        order: 20,
        render: (ctx) => <DispatchMockView ctx={ctx} />,
      },
    ],
  },
  {
    id: 'm3_fulfillment',
    name: '服务双方的履约设计',
    owner: '成员三',
    branch: 'feat/m3-fulfillment',
    mode: 'MOCK_ADAPTER',
    summary: '当前由壳内置契约 Mock 视图承接；待成员三合入 frontend/modules/m3_fulfillment/plugin.tsx 自动无缝替换。',
    routes: [
      {
        id: 'm3-fulfillment-view',
        label: '统一工单与履约确认',
        description: '查看所有来源工单的签到、签退、确认、评价与异常流转',
        allowedRoles: ['ELDER', 'WORKER', 'ADMIN'],
        portal: 'SHARED',
        order: 30,
        badgeCount: (ctx) =>
          ctx.db.workOrders.filter((w) => {
            if (ctx.currentUser.role === 'ELDER') {
              return w.elderId === ctx.currentUser.userId && w.status === 'PENDING_CONFIRM';
            }
            if (ctx.currentUser.role === 'ADMIN') return w.status === 'EXCEPTION';
            return w.workerId === ctx.currentUser.userId && w.status === 'PENDING_VISIT';
          }).length,
        render: (ctx) => <FulfillmentMockView ctx={ctx} />,
      },
    ],
  },
  {
    id: 'm4_contract',
    name: '长期合同设计',
    owner: '成员四',
    branch: 'feat/m4-contract',
    mode: 'MOCK_ADAPTER',
    summary: '当前由壳内置契约 Mock 视图承接；待成员四合入 frontend/modules/m4_contract/plugin.tsx 自动无缝替换。',
    routes: [
      {
        id: 'm4-contract-view',
        label: '长期合同与周期计划',
        description: '确认长期服务合同、查看固定周期窗口与幂等生单演示',
        allowedRoles: ['ELDER', 'WORKER', 'ADMIN'],
        portal: 'SHARED',
        order: 40,
        badgeCount: (ctx) =>
          ctx.db.serviceContracts.filter(
            (c) =>
              c.status === 'PENDING_CONFIRM' &&
              (ctx.currentUser.role === 'ADMIN' ||
                c.elderId === ctx.currentUser.userId ||
                c.workerId === ctx.currentUser.userId)
          ).length,
        render: (ctx) => <ContractMockView ctx={ctx} />,
      },
    ],
  },
];
