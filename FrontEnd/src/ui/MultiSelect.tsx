import { useEffect, useRef, useState } from 'react'
import { cx } from './cx'
import type { SelectOption } from './Select'

/**
 * Like {@link Select}, but several options can be ticked. Same look: muted inline label, bold value.
 * An empty selection means "no filter" and reads as `allLabel` ("All"). The list stays open while you tick,
 * and closes on an outside click or Escape. Selected values keep the order of `options`.
 */
export function MultiSelect({
  label,
  values,
  options,
  onChange,
  allLabel = 'All',
  className,
}: {
  label?: string
  values: string[]
  options: SelectOption[]
  onChange: (values: string[]) => void
  allLabel?: string
  className?: string
}) {
  const [open, setOpen] = useState(false)
  const root = useRef<HTMLDivElement>(null)

  useEffect(() => {
    if (!open) return
    const outside = (e: MouseEvent) => !root.current?.contains(e.target as Node) && setOpen(false)
    const escape = (e: KeyboardEvent) => e.key === 'Escape' && setOpen(false)
    document.addEventListener('mousedown', outside)
    document.addEventListener('keydown', escape)
    return () => {
      document.removeEventListener('mousedown', outside)
      document.removeEventListener('keydown', escape)
    }
  }, [open])

  const toggle = (value: string) => {
    const next = values.includes(value) ? values.filter((v) => v !== value) : [...values, value]
    onChange(options.map((o) => o.value).filter((v) => next.includes(v)))
  }
  const chosen = options.filter((o) => values.includes(o.value))
  const summary = chosen.length === 0 ? allLabel : chosen.length <= 2 ? chosen.map((o) => o.label).join(', ') : `${chosen.length} selected`

  return (
    <div ref={root} className={cx('relative', className)}>
      <button
        type="button"
        aria-haspopup="listbox"
        aria-expanded={open}
        onClick={() => setOpen(!open)}
        className={cx(
          'flex h-9 w-full items-center gap-2 rounded-control border bg-surface pr-8 pl-3 text-sm',
          open ? 'border-brand-500 ring-2 ring-brand-100' : 'border-line',
        )}
      >
        {label && <span className="shrink-0 text-muted">{label}</span>}
        <span className="min-w-0 flex-1 truncate text-left font-medium text-ink">{summary}</span>
        <svg viewBox="0 0 20 20" className="pointer-events-none absolute right-2.5 size-4 text-muted" fill="currentColor" aria-hidden>
          <path d="M5.5 7.5 10 12l4.5-4.5z" />
        </svg>
      </button>
      {open && (
        <div role="listbox" aria-multiselectable className="absolute top-full left-0 z-30 mt-1 min-w-full rounded-control border border-line bg-surface py-1 shadow-pop">
          {options.map((o) => {
            const on = values.includes(o.value)
            return (
              <label key={o.value} className="flex cursor-pointer items-center gap-2 px-3 py-1.5 text-sm whitespace-nowrap hover:bg-brand-50">
                <input type="checkbox" checked={on} onChange={() => toggle(o.value)} className="size-4 accent-brand-600" />
                {o.label}
              </label>
            )
          })}
          {values.length > 0 && (
            <button type="button" onClick={() => onChange([])} className="mt-1 w-full border-t border-line px-3 py-1.5 text-left text-xs font-medium text-brand-700 hover:bg-brand-50">
              Clear
            </button>
          )}
        </div>
      )}
    </div>
  )
}
