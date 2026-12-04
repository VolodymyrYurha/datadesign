import { useEffect, useLayoutEffect, useRef, useState, type ReactNode } from 'react'
import { Spinner } from './Button'
import { EmptyState } from './Alert'
import { cx } from './cx'

export interface Column<T> {
  header: string
  /** What to render in the cell. */
  cell: (row: T) => ReactNode
  align?: 'left' | 'right'
  className?: string
  /** API sort field. Set it to make the header clickable. */
  sortKey?: string
}

export interface SortState {
  key: string
  dir: 'asc' | 'desc'
}

interface DataTableProps<T> {
  columns: Column<T>[]
  rows: T[] | null
  rowKey: (row: T) => string
  onRowClick?: (row: T) => void
  selectedKey?: string | null
  loading?: boolean
  empty?: string
  /** Rendered under the rows, inside the card (e.g. <Pagination />). */
  footer?: ReactNode
  /**
   * Use inside a full-height flex column. The table takes the space that is left: `fitRows` rows
   * (usually the page size) are sized to fill it exactly, between ROW_MIN and ROW_MAX px each.
   * A shorter last page keeps the same row height and the card just gets shorter (no empty space).
   * When the rows can't fit even at ROW_MIN (e.g. 50 per page), they scroll inside while the header
   * and footer stay visible.
   */
  fill?: boolean
  fitRows?: number
  /** Current sort; headers of columns with a `sortKey` toggle it (asc, then desc). */
  sort?: SortState
  onSortChange?: (sort: SortState) => void
  /**
   * Lazy loading, use with `fill`: called when the rows are scrolled to the end (or do not fill the table yet).
   * Pass undefined while loading or when everything is loaded, so it is called once per page.
   */
  onEndReached?: () => void
}

/**
 * Row height limits in px. 41 is the normal comfortable row (py-2.5); on a short screen rows may shrink
 * a little below that so a full page of 20 still fits without a scrollbar.
 */
const ROW_MIN = 34
const ROW_MAX = 56

/**
 * Read-only table, like a DataGrid bound to a list. `rows = null` means "still loading".
 * Columns are a config array, so each page only says what to show, not how.
 */
export function DataTable<T>({
  columns,
  rows,
  rowKey,
  onRowClick,
  selectedKey,
  loading,
  empty = 'Nothing found',
  footer,
  fill,
  fitRows,
  sort,
  onSortChange,
  onEndReached,
}: DataTableProps<T>) {
  const scrollRef = useRef<HTMLDivElement>(null)
  const checkEnd = () => {
    const el = scrollRef.current
    if (onEndReached && el && el.scrollHeight - el.scrollTop - el.clientHeight < 200) onEndReached()
  }
  // Also after every render: when the loaded rows do not fill the table yet, there is nothing to scroll.
  useEffect(checkEnd) // eslint-disable-line react-hooks/exhaustive-deps

  // Re-measure when the rows or the footer appear (the footer only shows once data has loaded).
  const rowHeight = useFittedRowHeight(fill ? fitRows : undefined, `${rows?.length ?? -1}:${footer ? 1 : 0}`)

  const card = (
    <div
      ref={rowHeight.cardRef}
      className={cx(
        'flex flex-col overflow-hidden rounded-card border border-line bg-surface shadow-card',
        fill && 'max-h-full min-h-0',
      )}
    >
      <div ref={scrollRef} onScroll={checkEnd} className={cx(fill && 'min-h-0 overflow-y-auto')}>
        <table className="w-full text-left text-sm">
          <thead ref={rowHeight.headRef} className="sticky top-0 z-10 border-b border-line bg-slate-50 text-xs font-medium text-muted">
            <tr>
              {columns.map((c) => {
                const active = sort && c.sortKey === sort.key
                const sortable = c.sortKey && onSortChange
                return (
                  <th
                    key={c.header}
                    aria-sort={active ? (sort.dir === 'asc' ? 'ascending' : 'descending') : undefined}
                    className={cx('px-4 py-2.5 font-medium', c.align === 'right' && 'text-right')}
                  >
                    {sortable ? (
                      <button
                        type="button"
                        onClick={() =>
                          onSortChange({ key: c.sortKey!, dir: active && sort.dir === 'asc' ? 'desc' : 'asc' })
                        }
                        className={cx(
                          'group inline-flex items-center gap-1 rounded hover:text-ink focus-visible:ring-2 focus-visible:ring-brand-100 focus-visible:outline-none',
                          c.align === 'right' && 'flex-row-reverse',
                          active && 'text-brand-700',
                        )}
                      >
                        {c.header}
                        <SortArrow dir={active ? sort.dir : null} />
                      </button>
                    ) : (
                      c.header
                    )}
                  </th>
                )
              })}
            </tr>
          </thead>
          <tbody>
            {rows?.map((row) => {
              const key = rowKey(row)
              const selected = key === selectedKey
              return (
                <tr
                  key={key}
                  style={rowHeight.px ? { height: rowHeight.px } : undefined}
                  onClick={onRowClick && (() => onRowClick(row))}
                  className={cx(
                    onRowClick && 'cursor-pointer hover:bg-brand-50/60',
                    selected && 'bg-brand-50 shadow-[inset_3px_0_0_var(--color-brand-600)]',
                  )}
                >
                  {columns.map((c) => (
                    <td key={c.header} className={cx('px-4', rowHeight.px ? 'py-0' : 'py-2.5', c.align === 'right' && 'text-right tabular-nums', c.className)}>
                      {c.cell(row)}
                    </td>
                  ))}
                </tr>
              )
            })}
          </tbody>
        </table>
        {rows === null && loading !== false && (
          <div className="flex items-center justify-center gap-2 py-10 text-sm text-muted">
            <Spinner /> Loading…
          </div>
        )}
        {rows?.length === 0 && <EmptyState title={empty} />}
      </div>
      {footer && (
        <div ref={rowHeight.footRef} className="shrink-0 border-t border-line">
          {footer}
        </div>
      )}
    </div>
  )

  // The wrapper takes all remaining height; the card inside is only as tall as it needs to be.
  return fill ? (
    <div ref={rowHeight.areaRef} className="min-h-0 flex-1">
      {card}
    </div>
  ) : (
    card
  )
}

/** Up arrow for ascending, down for descending, a faint up/down pair when the column isn't sorted. */
function SortArrow({ dir }: { dir: 'asc' | 'desc' | null }) {
  return (
    <svg viewBox="0 0 12 12" aria-hidden className={cx('size-3', !dir && 'opacity-30 group-hover:opacity-70')}>
      {dir !== 'desc' && <path d="M6 2.5 9 6H3z" fill="currentColor" />}
      {dir !== 'asc' && <path d="M6 9.5 3 6h6z" fill="currentColor" />}
    </svg>
  )
}

/** Measures the free height and works out a row height so that `count` rows fill it. */
function useFittedRowHeight(count: number | undefined, layoutKey: string) {
  const areaRef = useRef<HTMLDivElement>(null)
  const cardRef = useRef<HTMLDivElement>(null)
  const headRef = useRef<HTMLTableSectionElement>(null)
  const footRef = useRef<HTMLDivElement>(null)
  const [px, setPx] = useState<number | null>(null)

  useLayoutEffect(() => {
    const area = areaRef.current
    if (!count || !area) return
    const measure = () => {
      const border = 2
      const free = area.clientHeight - (headRef.current?.offsetHeight ?? 0) - (footRef.current?.offsetHeight ?? 0) - border
      setPx(Math.max(ROW_MIN, Math.min(ROW_MAX, Math.floor(free / count))))
    }
    measure()
    const ro = new ResizeObserver(measure)
    ro.observe(area)
    if (footRef.current) ro.observe(footRef.current)
    return () => ro.disconnect()
  }, [count, layoutKey])

  return { areaRef, cardRef, headRef, footRef, px: count ? px : null }
}
