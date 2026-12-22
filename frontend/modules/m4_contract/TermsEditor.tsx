import { AlertTriangle, Plus, Trash2 } from 'lucide-react';
import type { Frequency, ItemView, TermsInput, TermsView } from './m4Api';
import { WEEKDAY_LABELS } from './m4Api';

export interface ServiceOption {
  serviceId: string;
  name: string;
}

export interface TermItemDraft {
  serviceId: string;
  minutes: string;
}

export interface TermsDraft {
  frequency: Frequency;
  weekdays: number[];
  monthDay: string;
  startTime: string;
  endTime: string;
  items: TermItemDraft[];
  monthlySalary: string;
}

export function emptyTermsDraft(): TermsDraft {
  return {
    frequency: 'WEEKLY',
    weekdays: [1],
    monthDay: '',
    startTime: '09:00',
    endTime: '11:00',
    items: [{ serviceId: '', minutes: '120' }],
    monthlySalary: '',
  };
}

export function draftFromItems(items: ItemView[]): TermItemDraft[] {
  return items.map((item) => ({ serviceId: item.serviceId, minutes: String(item.minutes) }));
}

export function draftFromTerms(terms: TermsView): TermsDraft {
  return {
    frequency: terms.frequency,
    weekdays: (terms.weekdays ?? []).slice(),
    monthDay: terms.monthDay === undefined || terms.monthDay === null ? '' : String(terms.monthDay),
    startTime: terms.startTime,
    endTime: terms.endTime,
    items: draftFromItems(terms.items),
    monthlySalary: String(terms.monthlySalary ?? ''),
  };
}

const TIME_PATTERN = /^([01]\d|2[0-3]):[0-5]\d$/;

/** 窗口分钟数；非法或 end <= start 时返回 NaN。 */
export function windowMinutesOf(startTime: string, endTime: string): number {
  if (!TIME_PATTERN.test(startTime) || !TIME_PATTERN.test(endTime)) return Number.NaN;
  const [sh, sm] = startTime.split(':').map(Number);
  const [eh, em] = endTime.split(':').map(Number);
  return eh * 60 + em - (sh * 60 + sm);
}

/** 纯前端条款校验，与后端 14004 的规则保持一致；返回空数组表示可提交。 */
export function validateTermsDraft(draft: TermsDraft): string[] {
  const errors: string[] = [];
  if (draft.frequency === 'WEEKLY') {
    if (draft.weekdays.length === 0) errors.push('每周规则至少选择一天');
    if (draft.weekdays.some((day) => day < 1 || day > 7 || !Number.isInteger(day))) {
      errors.push('周几须为 1–7');
    }
    if (new Set(draft.weekdays).size !== draft.weekdays.length) errors.push('周几不得重复');
  } else if (draft.frequency === 'MONTHLY') {
    const day = Number(draft.monthDay);
    if (!draft.monthDay.trim() || !Number.isInteger(day) || day < 1 || day > 31) {
      errors.push('每月日期须为 1–31 的整数');
    }
  }

  const windowMinutes = windowMinutesOf(draft.startTime, draft.endTime);
  if (Number.isNaN(windowMinutes) || windowMinutes <= 0) {
    errors.push('服务窗口须为有效的开始时刻且早于结束时刻');
  }

  if (draft.items.length === 0) {
    errors.push('至少需要一项服务内容');
  }
  const seen = new Set<string>();
  let totalMinutes = 0;
  let itemsValid = true;
  draft.items.forEach((item, index) => {
    const serviceId = item.serviceId.trim();
    if (!serviceId) {
      errors.push(`第 ${index + 1} 项服务未选择`);
      itemsValid = false;
    } else if (serviceId.length > 32) {
      errors.push(`第 ${index + 1} 项服务标识过长`);
      itemsValid = false;
    } else if (seen.has(serviceId)) {
      errors.push(`服务项目重复：${serviceId}`);
      itemsValid = false;
    } else {
      seen.add(serviceId);
    }
    const minutes = Number(item.minutes);
    if (!item.minutes.trim() || !Number.isInteger(minutes) || minutes < 1 || minutes > 1439) {
      errors.push(`第 ${index + 1} 项分钟数须为 1–1439 的整数`);
      itemsValid = false;
    } else {
      totalMinutes += minutes;
    }
  });
  if (itemsValid && !Number.isNaN(windowMinutes) && windowMinutes > 0 && totalMinutes !== windowMinutes) {
    errors.push(`服务分钟合计 ${totalMinutes} 分钟须等于窗口时长 ${windowMinutes} 分钟`);
  }

  const salaryText = draft.monthlySalary.trim();
  if (!salaryText) {
    errors.push('请填写固定月薪');
  } else if (!/^\d+(\.\d{1,2})?$/.test(salaryText)) {
    errors.push('月薪须为非负数且最多两位小数');
  } else if (Number(salaryText) > 99999999.99) {
    errors.push('月薪超出上限');
  }
  return errors;
}

export function toTermsInput(draft: TermsDraft): TermsInput {
  return {
    frequency: draft.frequency,
    weekdays:
      draft.frequency === 'WEEKLY'
        ? Array.from(new Set(draft.weekdays)).sort((a, b) => a - b)
        : null,
    monthDay: draft.frequency === 'MONTHLY' ? Number(draft.monthDay) : null,
    startTime: draft.startTime,
    endTime: draft.endTime,
    items: draft.items.map((item) => ({ serviceId: item.serviceId.trim(), minutes: Number(item.minutes) })),
    monthlySalary: Number(draft.monthlySalary),
  };
}

interface TermsEditorProps {
  value: TermsDraft;
  onChange: (next: TermsDraft) => void;
  services: ServiceOption[];
  idPrefix: string;
  disabled?: boolean;
}

/**
 * 条款编辑器：双方固定（对方由外层选择）、起止日期在外层；此处维护周期规则、周几/月日、
 * 项目与分钟、固定月薪。界面实时校验分钟合计与窗口时长；错误以文字与颜色同时呈现。
 */
export function TermsEditor({ value, onChange, services, idPrefix, disabled = false }: TermsEditorProps) {
  const errors = validateTermsDraft(value);
  const windowMinutes = windowMinutesOf(value.startTime, value.endTime);
  const totalMinutes = value.items.reduce((sum, item) => {
    const minutes = Number(item.minutes);
    return Number.isFinite(minutes) ? sum + minutes : sum;
  }, 0);
  const minutesMatch = !Number.isNaN(windowMinutes) && windowMinutes > 0 && totalMinutes === windowMinutes;

  const update = (patch: Partial<TermsDraft>) => onChange({ ...value, ...patch });

  const toggleWeekday = (day: number) => {
    const next = value.weekdays.includes(day)
      ? value.weekdays.filter((item) => item !== day)
      : [...value.weekdays, day].sort((a, b) => a - b);
    update({ weekdays: next });
  };

  const updateItem = (index: number, patch: Partial<TermItemDraft>) => {
    update({ items: value.items.map((item, i) => (i === index ? { ...item, ...patch } : item)) });
  };

  const removeItem = (index: number) => {
    update({ items: value.items.filter((_, i) => i !== index) });
  };

  const addItem = () => {
    update({ items: [...value.items, { serviceId: '', minutes: '' }] });
  };

  const serviceName = (serviceId: string) =>
    services.find((service) => service.serviceId === serviceId)?.name ?? serviceId;

  return (
    <div className="form-grid">
      <div className="form-row-2">
        <div className="field">
          <label htmlFor={`${idPrefix}-frequency`}>周期规则</label>
          <select
            id={`${idPrefix}-frequency`}
            value={value.frequency}
            disabled={disabled}
            onChange={(event) =>
              update({
                frequency: event.target.value as Frequency,
                weekdays: event.target.value === 'WEEKLY' && value.weekdays.length === 0 ? [1] : value.weekdays,
              })
            }
          >
            <option value="WEEKLY">每周固定周几</option>
            <option value="MONTHLY">每月固定日期</option>
          </select>
        </div>
        <div className="field">
          <label htmlFor={`${idPrefix}-salary`}>固定月薪（元 / 月）</label>
          <input
            id={`${idPrefix}-salary`}
            type="number"
            min={0}
            step="0.01"
            inputMode="decimal"
            placeholder="例如 2800"
            value={value.monthlySalary}
            disabled={disabled}
            onChange={(event) => update({ monthlySalary: event.target.value })}
          />
          <p className="field-hint">非负、最多两位小数；核算以该金额为基准，差异只提示不自动扣减。</p>
        </div>
      </div>

      {value.frequency === 'WEEKLY' ? (
        <fieldset style={{ border: 'none', padding: 0, margin: 0 }}>
          <legend style={{ fontWeight: 600, fontSize: '0.9rem', marginBottom: '0.4rem' }}>
            每周上门日（可多选）
          </legend>
          <div style={{ display: 'flex', gap: '0.45rem', flexWrap: 'wrap' }} role="group" aria-label="每周上门日">
            {[1, 2, 3, 4, 5, 6, 7].map((day) => {
              const selected = value.weekdays.includes(day);
              return (
                <button
                  key={day}
                  type="button"
                  className={selected ? 'btn btn-primary btn-sm' : 'btn btn-sm'}
                  aria-pressed={selected}
                  disabled={disabled}
                  onClick={() => toggleWeekday(day)}
                >
                  {WEEKDAY_LABELS[day]}
                </button>
              );
            })}
          </div>
        </fieldset>
      ) : (
        <div className="field">
          <label htmlFor={`${idPrefix}-monthday`}>每月日期（1–31）</label>
          <input
            id={`${idPrefix}-monthday`}
            type="number"
            min={1}
            max={31}
            step={1}
            inputMode="numeric"
            value={value.monthDay}
            disabled={disabled}
            onChange={(event) => update({ monthDay: event.target.value })}
          />
          <p className="field-hint">短月（如 2 月无 30 / 31 日）整月跳过，不会挪到月末；预览会列出被跳过的月份。</p>
        </div>
      )}

      <div className="form-row-2">
        <div className="field">
          <label htmlFor={`${idPrefix}-start`}>上门开始时刻</label>
          <input
            id={`${idPrefix}-start`}
            type="time"
            value={value.startTime}
            disabled={disabled}
            onChange={(event) => update({ startTime: event.target.value })}
          />
        </div>
        <div className="field">
          <label htmlFor={`${idPrefix}-end`}>上门结束时刻</label>
          <input
            id={`${idPrefix}-end`}
            type="time"
            value={value.endTime}
            disabled={disabled}
            onChange={(event) => update({ endTime: event.target.value })}
          />
          <p className="field-hint">
            窗口 {Number.isNaN(windowMinutes) || windowMinutes <= 0 ? '—' : `${windowMinutes} 分钟`}；服务分钟合计{' '}
            <strong>{totalMinutes}</strong> 分钟{' '}
            <span className={minutesMatch ? 'badge badge-ok' : 'badge badge-danger'}>
              {minutesMatch ? '与窗口一致' : '与窗口不一致'}
            </span>
          </p>
        </div>
      </div>

      <div>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '0.4rem' }}>
          <strong style={{ fontSize: '0.9rem' }}>服务项目与分钟</strong>
          <button type="button" className="btn btn-sm" onClick={addItem} disabled={disabled}>
            <Plus size={14} aria-hidden="true" /> 添加项目
          </button>
        </div>
        {value.items.map((item, index) => (
          <div
            key={`${idPrefix}-item-${index}`}
            style={{ display: 'flex', gap: '0.5rem', alignItems: 'flex-start', marginBottom: '0.5rem', flexWrap: 'wrap' }}
          >
            <div className="field" style={{ flex: '1 1 200px', margin: 0 }}>
              <label htmlFor={`${idPrefix}-item-service-${index}`}>服务项目 {index + 1}</label>
              <select
                id={`${idPrefix}-item-service-${index}`}
                value={item.serviceId}
                disabled={disabled}
                onChange={(event) => updateItem(index, { serviceId: event.target.value })}
              >
                <option value="">请选择服务项目</option>
                {item.serviceId && !services.some((service) => service.serviceId === item.serviceId) && (
                  <option value={item.serviceId}>{serviceName(item.serviceId)}（未在服务目录中）</option>
                )}
                {services.map((service) => (
                  <option key={service.serviceId} value={service.serviceId}>
                    {service.name}（{service.serviceId}）
                  </option>
                ))}
              </select>
            </div>
            <div className="field" style={{ flex: '0 0 130px', margin: 0 }}>
              <label htmlFor={`${idPrefix}-item-minutes-${index}`}>分钟</label>
              <input
                id={`${idPrefix}-item-minutes-${index}`}
                type="number"
                min={1}
                max={1439}
                step={1}
                inputMode="numeric"
                value={item.minutes}
                disabled={disabled}
                onChange={(event) => updateItem(index, { minutes: event.target.value })}
              />
            </div>
            <button
              type="button"
              className="btn btn-sm btn-danger"
              style={{ marginTop: '1.45rem' }}
              disabled={disabled || value.items.length <= 1}
              aria-label={`删除第 ${index + 1} 项服务`}
              onClick={() => removeItem(index)}
            >
              <Trash2 size={14} aria-hidden="true" /> 删除
            </button>
          </div>
        ))}
      </div>

      {errors.length > 0 && (
        <div className="callout warn" role="status" aria-live="polite">
          <AlertTriangle size={16} aria-hidden="true" />
          <div>
            <strong>条款待修正：</strong>
            <ul style={{ margin: '0.3rem 0 0 1.1rem', padding: 0 }}>
              {errors.map((error) => (
                <li key={error}>{error}</li>
              ))}
            </ul>
          </div>
        </div>
      )}
    </div>
  );
}
