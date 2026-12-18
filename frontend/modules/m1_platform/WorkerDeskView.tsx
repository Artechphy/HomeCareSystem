import { useState } from 'react';
import { WORK_ORDER_STATUS_LABELS } from '@shell/mock/seedData';
import type { ShellRuntimeContext } from '@shell/types/domain';

export function WorkerDeskView({ ctx }: { ctx: ShellRuntimeContext }) {
  const { db, currentUser, actions, notify } = ctx;
  const [codeInputs, setCodeInputs] = useState<Record<string, string>>({});
  const [summaryInputs, setSummaryInputs] = useState<Record<string, string>>({});

  const myOrders = db.workOrders.filter((w) => w.workerId === currentUser.userId);
  const mySlots = db.timeWindowSlots.filter(
    (s) => s.ownerUserId === currentUser.userId && s.status === 'LOCKED'
  );
  const mySettlements = db.settlementRecords.filter((s) => s.workerId === currentUser.userId);

  const elderName = (id: string) => db.users.find((u) => u.userId === id)?.name ?? id;
  const serviceText = (ids: string[]) =>
    ids.map((id) => db.serviceItems.find((s) => s.serviceId === id)?.name ?? id).join('、');

  return (
    <div>
      <div className="page-header">
        <div>
          <span className="badge badge-brand">M1 平台框架 LIVE · 劳务人员工作台</span>
          <h1>工作台：{currentUser.name}</h1>
          <p className="page-subtitle">
            {currentUser.availableSummary ?? '可承接临时派单与长期合同周期任务'} · 评分 {currentUser.rating ?? '—'} · 累计完成{' '}
            {currentUser.completedOrders ?? 0} 单
          </p>
        </div>
      </div>

      <section className="kpi-grid" aria-label="劳务工作概览">
        <div className="kpi-card">
          <div className="kpi-label">我的统一工单</div>
          <div className="kpi-value">{myOrders.length}</div>
          <div className="kpi-foot">临时预约与合同任务统一打卡执行</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-label">已锁定排班时段</div>
          <div className="kpi-value">{mySlots.length}</div>
          <div className="kpi-foot">合同占满以外的空闲窗口可接临单</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-label">结算记录总额（演示）</div>
          <div className="kpi-value">
            ¥{mySettlements.reduce((sum, s) => sum + s.amount, 0)}
          </div>
          <div className="kpi-foot">含按次报酬与合同周期薪资记录</div>
        </div>
      </section>

      <div className="card">
        <div className="card-head">
          <h2>待执行与历史工单（统一打卡履约）</h2>
          <span className="badge badge-neutral">状态机校验：防跳步、防重复签到、服务码核验</span>
        </div>

        <div className="grid-2">
          {myOrders.map((wo) => (
            <article className="card" key={wo.orderId} style={{ marginBottom: 0 }}>
              <div className="card-head">
                <div>
                  <span className="mono" style={{ fontWeight: 700 }}>{wo.orderId}</span>{' '}
                  <span className={`badge ${wo.sourceType === 'CONTRACT' ? 'badge-contract' : 'badge-temp'}`}>
                    {wo.sourceType === 'CONTRACT' ? '长期合同来源' : '临时预约来源'}
                  </span>
                </div>
                <span className="badge badge-warn">{WORK_ORDER_STATUS_LABELS[wo.status] ?? wo.status}</span>
              </div>

              <p style={{ margin: '0 0 0.35rem', fontWeight: 600 }}>{serviceText(wo.serviceIds)}</p>
              <p className="field-hint" style={{ margin: '0 0 0.75rem' }}>
                服务对象：{elderName(wo.elderId)} ｜ 窗口：{wo.serviceDate} {wo.windowStart}–{wo.windowEnd} ｜ 演示服务码：
                <strong className="mono">{wo.checkinCode}</strong>
              </p>

              {wo.status === 'PENDING_VISIT' && (
                <div className="form-grid">
                  <div className="field">
                    <label htmlFor={`code-${wo.orderId}`}>输入老人提供的到达服务码</label>
                    <input
                      id={`code-${wo.orderId}`}
                      type="text"
                      placeholder={`请输入 ${wo.checkinCode}`}
                      value={codeInputs[wo.orderId] ?? ''}
                      onChange={(e) =>
                        setCodeInputs((prev) => ({ ...prev, [wo.orderId]: e.target.value }))
                      }
                    />
                  </div>
                  <button
                    type="button"
                    className="btn btn-primary btn-sm"
                    onClick={() => {
                      const res = actions.workerCheckIn(wo.orderId, codeInputs[wo.orderId] ?? '');
                      notify(res.message, res.ok ? 'success' : 'error');
                    }}
                  >
                    提交到达签到（待上门 → 服务中）
                  </button>
                </div>
              )}

              {wo.status === 'IN_SERVICE' && (
                <div className="form-grid">
                  <div className="field">
                    <label htmlFor={`sum-${wo.orderId}`}>填写完成服务记录</label>
                    <textarea
                      id={`sum-${wo.orderId}`}
                      rows={2}
                      placeholder="请简述已完成的服务内容与注意事项"
                      value={summaryInputs[wo.orderId] ?? ''}
                      onChange={(e) =>
                        setSummaryInputs((prev) => ({ ...prev, [wo.orderId]: e.target.value }))
                      }
                    />
                  </div>
                  <button
                    type="button"
                    className="btn btn-primary btn-sm"
                    onClick={() => {
                      const res = actions.workerCheckOut(wo.orderId, summaryInputs[wo.orderId] ?? '');
                      notify(res.message, res.ok ? 'success' : 'error');
                    }}
                  >
                    完成签退并提交结果（服务中 → 待确认）
                  </button>
                </div>
              )}

              {wo.status !== 'PENDING_VISIT' && wo.status !== 'IN_SERVICE' && (
                <p className="field-hint" style={{ margin: 0 }}>
                  当前工单已离开劳务人员操作阶段，不可重复签到或签退。
                </p>
              )}
            </article>
          ))}
        </div>
      </div>

      <div className="card">
        <div className="card-head">
          <h2>我的结算记录（按次报酬 + 合同周期薪资）</h2>
        </div>
        <div className="table-wrapper" tabIndex={0} role="region" aria-labelledby="cap-worker-settle">
          <table className="data-table">
            <caption id="cap-worker-settle">劳务人员结算明细 Mock 数据</caption>
            <thead>
              <tr>
                <th scope="col">结算单号</th>
                <th scope="col">类型</th>
                <th scope="col">关联单号</th>
                <th scope="col">周期/项目说明</th>
                <th scope="col">金额</th>
                <th scope="col">状态</th>
              </tr>
            </thead>
            <tbody>
              {mySettlements.map((s) => (
                <tr key={s.settlementId}>
                  <th scope="row" className="mono">{s.settlementId}</th>
                  <td>
                    <span className={`badge ${s.settlementType === 'CONTRACT_PERIOD' ? 'badge-contract' : 'badge-temp'}`}>
                      {s.settlementType === 'CONTRACT_PERIOD' ? '合同周期薪资' : '按次报酬'}
                    </span>
                  </td>
                  <td className="mono">{s.refId}</td>
                  <td>{s.periodLabel}</td>
                  <td><strong>¥{s.amount}</strong></td>
                  <td>{s.status === 'RECORDED' ? '已记账' : '周期累计中'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
}
