import { cx } from './cx'

export interface ChipOption<K extends string> {
  key: K
  label: string
  title?: string
}

/** A row of pill buttons where one is selected, e.g. "All semesters | ❄️ Fall | ☀️ Spring". */
export function FilterChips<K extends string>({
  options,
  value,
  onChange,
  label,
}: {
  options: ChipOption<K>[]
  value: K
  onChange: (key: K) => void
  label?: string
}) {
  return (
    <div role="radiogroup" aria-label={label} className="flex flex-wrap items-center gap-2">
      {options.map((o) => {
        const on = o.key === value
        return (
          <button
            key={o.key}
            type="button"
            role="radio"
            aria-checked={on}
            title={o.title}
            onClick={() => onChange(o.key)}
            className={cx(
              'h-7 rounded-full border px-3 text-xs font-medium transition-colors',
              on
                ? 'border-brand-600 bg-brand-600 text-white'
                : 'border-line bg-surface text-ink hover:border-brand-300 hover:bg-brand-50',
            )}
          >
            {o.label}
          </button>
        )
      })}
    </div>
  )
}
