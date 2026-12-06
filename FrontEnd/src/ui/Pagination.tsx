import type { ReactNode } from 'react'
import { cx } from './cx'

/** Page size that asks the API for every row (`size=0`). Shown as "All". */
export const ALL_ROWS = 0
/** Page sizes offered in the "Rows per page" select. The default lives in each page's state (usually 20). */
export const PAGE_SIZES = [10, 20, 50, 100, ALL_ROWS] as const
export const DEFAULT_PAGE_SIZE = 20

interface PaginationProps {
  page: number // 1-based
  size: number
  total: number
  totalPages: number
  onPageChange: (page: number) => void
  onSizeChange: (size: number) => void
  sizes?: readonly number[]
}

/**
 * Pager for a paged API (`Page<T>`): "1-20 of 61", rows-per-page select, and prev / numbers / next.
 * Put it in the DataTable `footer`.
 */
export function Pagination({ page, size, total, totalPages, onPageChange, onSizeChange, sizes = PAGE_SIZES }: PaginationProps) {
  const all = size === ALL_ROWS
  const from = total === 0 ? 0 : all ? 1 : (page - 1) * size + 1
  const to = all ? total : Math.min(page * size, total)

  return (
    <div className="flex flex-wrap items-center gap-x-6 gap-y-2 px-4 py-2.5 text-sm text-muted">
      <span className="tabular-nums">
        {from}–{to} of {total}
      </span>
      <label className="flex items-center gap-2">
        Rows per page
        <select
          value={size}
          onChange={(e) => onSizeChange(Number(e.target.value))}
          className="h-8 rounded-control border border-line bg-surface px-2 text-ink focus:border-brand-500 focus:ring-2 focus:ring-brand-100 focus:outline-none"
        >
          {sizes.map((s) => (
            <option key={s} value={s}>
              {s === ALL_ROWS ? 'All' : s}
            </option>
          ))}
        </select>
      </label>
      <nav className="ml-auto flex items-center gap-1" aria-label="Pagination">
        <PageButton disabled={page <= 1} onClick={() => onPageChange(page - 1)} label="Previous page">
          ‹
        </PageButton>
        {pageNumbers(page, totalPages).map((n, i) =>
          n === null ? (
            <span key={`gap-${i}`} className="px-1">
              …
            </span>
          ) : (
            <PageButton key={n} active={n === page} onClick={() => onPageChange(n)} label={`Page ${n}`}>
              {n}
            </PageButton>
          ),
        )}
        <PageButton disabled={page >= totalPages} onClick={() => onPageChange(page + 1)} label="Next page">
          ›
        </PageButton>
      </nav>
    </div>
  )
}

function PageButton({
  children,
  active,
  disabled,
  label,
  onClick,
}: {
  children: ReactNode
  active?: boolean
  disabled?: boolean
  label: string
  onClick: () => void
}) {
  return (
    <button
      type="button"
      aria-label={label}
      aria-current={active ? 'page' : undefined}
      disabled={disabled}
      onClick={onClick}
      className={cx(
        'grid h-8 min-w-8 place-items-center rounded-control px-2 tabular-nums transition-colors disabled:cursor-not-allowed disabled:opacity-40',
        active ? 'bg-brand-600 font-medium text-white' : 'text-ink hover:bg-brand-50 hover:text-brand-700',
      )}
    >
      {children}
    </button>
  )
}

/** 1 … 4 5 6 … 12: first, last, and the pages around the current one. null = gap. */
export function pageNumbers(page: number, totalPages: number): Array<number | null> {
  if (totalPages <= 7) return Array.from({ length: totalPages }, (_, i) => i + 1)
  const around = [page - 1, page, page + 1].filter((n) => n > 1 && n < totalPages)
  const out: Array<number | null> = [1]
  if (around[0] > 2) out.push(null)
  out.push(...around)
  if (around[around.length - 1] < totalPages - 1) out.push(null)
  out.push(totalPages)
  return out
}
