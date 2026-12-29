import { AlertTriangle, CalendarCheck2, CalendarX2 } from 'lucide-react';
import type { ScheduleView } from './m4Api';

interface ScheduleSummaryProps {
  schedule: ScheduleView;
  title?: string;
}

/**
 * 排期预览摘要：逐日列出将生成的发生项，逐月列出被跳过的短月，并单独高亮冲突日期。
 * 冲突只展示日期与通用原因（与后端 14003 data.conflicts 对齐），不暴露其他合同参与方。
 */
export function ScheduleSummary({ schedule, title = '排期预览' }: ScheduleSummaryProps) {
  const windows = schedule.windows ?? [];
  const skippedMonths = schedule.skippedMonths ?? [];
  const conflicts = schedule.conflicts ?? [];

  return (
    <section
      className="card"
      style={{ background: 'var(--color-bg, #f8fafc)', marginBottom: '0.9rem' }}
      aria-label={title}
    >
      <div className="card-head" style={{ marginBottom: '0.4rem' }}>
        <h3 style={{ margin: 0, fontSize: '1rem' }}>
          <CalendarCheck2 size={16} aria-hidden="true" /> {title} · 共 {windows.length} 次上门
        </h3>
      </div>

      {windows.length === 0 ? (
        <div className="callout warn" role="status">
          <CalendarX2 size={16} aria-hidden="true" />
          <span>该期间内没有可执行的日期（零次上门，不能发起或生效），请调整周期规则、起止日期或每月日期。</span>
        </div>
      ) : (
        <ul
          style={{
            listStyle: 'none',
            padding: 0,
            margin: '0.3rem 0 0.6rem',
            display: 'flex',
            flexWrap: 'wrap',
            gap: '0.4rem',
          }}
        >
          {windows.map((window) => (
            <li key={`${window.serviceDate}-${window.startTime}`} className="badge badge-neutral mono">
              {window.serviceDate} {window.startTime}–{window.endTime}
            </li>
          ))}
        </ul>
      )}

      {skippedMonths.length > 0 && (
        <div className="callout" role="status" style={{ marginBottom: '0.5rem' }}>
          <AlertTriangle size={16} aria-hidden="true" />
          <span>
            因当月没有该日期而整月跳过：<strong className="mono">{skippedMonths.join('、')}</strong>
            （不会挪到月末补一次）。
          </span>
        </div>
      )}

      {conflicts.length > 0 && (
        <div className="callout danger" role="alert" style={{ marginBottom: '0.2rem' }}>
          <AlertTriangle size={16} aria-hidden="true" />
          <div>
            <strong>时间资源冲突，以下日期需要调整：</strong>
            <ul style={{ margin: '0.3rem 0 0 1.1rem', padding: 0 }}>
              {conflicts.map((conflict) => (
                <li key={`${conflict.serviceDate}-${conflict.reason}`}>
                  <span className="mono">{conflict.serviceDate}</span>
                  {conflict.reason ? `：${conflict.reason}` : ''}
                </li>
              ))}
            </ul>
          </div>
        </div>
      )}
    </section>
  );
}
