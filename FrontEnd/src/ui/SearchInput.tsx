import type { InputHTMLAttributes, ReactNode } from 'react'
import { cx } from './cx'

const fieldClass =
  'h-9 w-full rounded-control border border-line bg-surface px-3 text-sm text-ink placeholder:text-muted ' +
  'focus:border-brand-500 focus:outline-none focus:ring-2 focus:ring-brand-100'

/** Plain text input with the app's field style. */
export function Input({ className, ...rest }: InputHTMLAttributes<HTMLInputElement>) {
  return <input {...rest} className={cx(fieldClass, className)} />
}

/** An on/off option shown as an icon button inside the search box, like VS Code's Aa / ab / .* buttons. */
export interface SearchToggle {
  icon: ReactNode
  /** Tooltip and accessible name, e.g. "Also search descriptions". */
  label: string
  active: boolean
  onChange: (active: boolean) => void
}

interface SearchInputProps extends Omit<InputHTMLAttributes<HTMLInputElement>, 'onChange' | 'value'> {
  value: string
  onChange: (value: string) => void
  /** Option buttons at the right end of the box, so the search stays on one line. */
  toggles?: SearchToggle[]
}

/**
 * One-line search box: magnifier, text, clear button, then optional toggle buttons (VS Code find box style).
 * Pair it with useDebounced for API calls.
 */
export function SearchInput({ value, onChange, toggles = [], className, ...rest }: SearchInputProps) {
  // Room on the right for the clear button (24px) and each toggle (26px).
  const padRight = 8 + (value ? 24 : 0) + toggles.length * 26
  return (
    <div className={cx('relative w-full max-w-md', className)}>
      <svg
        viewBox="0 0 20 20"
        fill="none"
        stroke="currentColor"
        strokeWidth="1.8"
        className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-muted"
      >
        <circle cx="9" cy="9" r="5.5" />
        <path d="m13.5 13.5 3.5 3.5" strokeLinecap="round" />
      </svg>
      <input
        type="search"
        {...rest}
        value={value}
        onChange={(e) => onChange(e.target.value)}
        style={{ paddingRight: padRight }}
        className={cx(fieldClass, 'pl-9 [&::-webkit-search-cancel-button]:hidden')}
      />
      <div className="absolute inset-y-0 right-1.5 flex items-center gap-0.5">
        {value && (
          <button
            type="button"
            aria-label="Clear search"
            onClick={() => onChange('')}
            className="grid size-6 place-items-center rounded text-muted hover:text-ink"
          >
            ×
          </button>
        )}
        {toggles.map((t) => (
          <button
            key={t.label}
            type="button"
            title={t.label}
            aria-label={t.label}
            aria-pressed={t.active}
            onClick={() => t.onChange(!t.active)}
            className={cx(
              'grid size-6 place-items-center rounded border transition-colors',
              t.active
                ? 'border-brand-500 bg-brand-50 text-brand-700'
                : 'border-transparent text-muted hover:bg-slate-100 hover:text-ink',
            )}
          >
            {t.icon}
          </button>
        ))}
      </div>
    </div>
  )
}
