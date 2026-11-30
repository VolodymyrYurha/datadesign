import type { InputHTMLAttributes } from 'react'
import { cx } from './cx'

const fieldClass =
  'h-9 w-full rounded-control border border-line bg-surface px-3 text-sm text-ink placeholder:text-muted ' +
  'focus:border-brand-500 focus:outline-none focus:ring-2 focus:ring-brand-100'

/** Plain text input with the app's field style. */
export function Input({ className, ...rest }: InputHTMLAttributes<HTMLInputElement>) {
  return <input {...rest} className={cx(fieldClass, className)} />
}

interface SearchInputProps extends Omit<InputHTMLAttributes<HTMLInputElement>, 'onChange' | 'value'> {
  value: string
  onChange: (value: string) => void
}

/** Search box with a magnifier icon and a clear button. Pair it with useDebounced for API calls. */
export function SearchInput({ value, onChange, className, ...rest }: SearchInputProps) {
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
        className={cx(fieldClass, 'pr-8 pl-9 [&::-webkit-search-cancel-button]:hidden')}
      />
      {value && (
        <button
          type="button"
          aria-label="Clear search"
          onClick={() => onChange('')}
          className="absolute top-1/2 right-2 -translate-y-1/2 rounded px-1 text-muted hover:text-ink"
        >
          ×
        </button>
      )}
    </div>
  )
}
