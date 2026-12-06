import { cx } from './cx'

export interface SelectOption {
  value: string
  label: string
}

/** Native select with a muted inline label, e.g. "Program  All programs ▾". value "" = no filter. */
export function Select({
  label,
  value,
  options,
  onChange,
  className,
}: {
  label?: string
  value: string
  options: SelectOption[]
  onChange: (value: string) => void
  className?: string
}) {
  return (
    <label
      className={cx(
        'relative flex h-9 items-center gap-2 rounded-control border border-line bg-surface pr-8 pl-3 text-sm',
        'focus-within:border-brand-500 focus-within:ring-2 focus-within:ring-brand-100',
        className,
      )}
    >
      {label && <span className="shrink-0 text-muted">{label}</span>}
      <select
        value={value}
        onChange={(e) => onChange(e.target.value)}
        className="min-w-0 flex-1 cursor-pointer appearance-none truncate bg-transparent font-medium text-ink focus:outline-none"
      >
        {options.map((o) => (
          <option key={o.value} value={o.value}>
            {o.label}
          </option>
        ))}
      </select>
      <svg viewBox="0 0 20 20" className="pointer-events-none absolute right-2.5 size-4 text-muted" fill="currentColor" aria-hidden>
        <path d="M5.5 7.5 10 12l4.5-4.5z" />
      </svg>
    </label>
  )
}
