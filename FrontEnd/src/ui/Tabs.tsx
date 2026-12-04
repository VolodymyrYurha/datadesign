import { cx } from './cx'

export interface TabItem<K extends string> {
  key: K
  label: string
  count?: number
}

/** Underline tabs. Controlled: the parent keeps the active key in state. */
export function Tabs<K extends string>({
  items,
  active,
  onChange,
}: {
  items: TabItem<K>[]
  active: K
  onChange: (key: K) => void
}) {
  return (
    <div role="tablist" className="flex gap-1 border-b border-line">
      {items.map((t) => {
        const on = t.key === active
        return (
          <button
            key={t.key}
            role="tab"
            aria-selected={on}
            onClick={() => onChange(t.key)}
            className={cx(
              '-mb-px flex items-center gap-2 border-b-2 px-3 py-2 text-sm font-medium transition-colors',
              on ? 'border-brand-600 text-brand-700' : 'border-transparent text-muted hover:text-ink',
            )}
          >
            {t.label}
            {t.count != null && (
              <span
                className={cx(
                  'rounded-full px-1.5 text-xs tabular-nums',
                  on ? 'bg-brand-100 text-brand-800' : 'bg-slate-100 text-slate-600',
                )}
              >
                {t.count}
              </span>
            )}
          </button>
        )
      })}
    </div>
  )
}
