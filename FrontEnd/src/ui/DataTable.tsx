import type { ReactNode } from 'react'
import { Spinner } from './Button'
import { EmptyState } from './Alert'
import { cx } from './cx'

export interface Column<T> {
  header: string
  /** What to render in the cell. */
  cell: (row: T) => ReactNode
  align?: 'left' | 'right'
  className?: string
}

interface DataTableProps<T> {
  columns: Column<T>[]
  rows: T[] | null
  rowKey: (row: T) => string
  onRowClick?: (row: T) => void
  selectedKey?: string | null
  loading?: boolean
  empty?: string
}

/**
 * Read-only table, like a DataGrid bound to a list. `rows = null` means "still loading".
 * Columns are a config array, so each page only says what to show, not how.
 */
export function DataTable<T>({ columns, rows, rowKey, onRowClick, selectedKey, loading, empty = 'Nothing found' }: DataTableProps<T>) {
  return (
    <div className="overflow-hidden rounded-card border border-line bg-surface shadow-card">
      <table className="w-full text-left text-sm">
        <thead className="border-b border-line bg-slate-50/70 text-xs font-medium text-muted">
          <tr>
            {columns.map((c) => (
              <th key={c.header} className={cx('px-4 py-2.5 font-medium', c.align === 'right' && 'text-right')}>
                {c.header}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {rows?.map((row) => {
            const key = rowKey(row)
            const selected = key === selectedKey
            return (
              <tr
                key={key}
                onClick={onRowClick && (() => onRowClick(row))}
                className={cx(
                  'border-b border-line last:border-0',
                  onRowClick && 'cursor-pointer hover:bg-brand-50/60',
                  selected && 'bg-brand-50 shadow-[inset_3px_0_0_var(--color-brand-600)]',
                )}
              >
                {columns.map((c) => (
                  <td key={c.header} className={cx('px-4 py-2.5', c.align === 'right' && 'text-right tabular-nums', c.className)}>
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
  )
}
