import type { ReactNode } from 'react'
import { cx } from './cx'

/** White rounded container. Use for stat tiles, detail blocks, sections. */
export function Card({ children, className }: { children: ReactNode; className?: string }) {
  return <div className={cx('rounded-card border border-line bg-surface p-4 shadow-card', className)}>{children}</div>
}

/** Number + label tile, e.g. "142 courses". */
export function StatCard({ label, value, hint, badge }: { label: string; value: ReactNode; hint?: string; badge?: ReactNode }) {
  return (
    <Card>
      <div className="flex items-center justify-between text-xs font-medium text-muted">
        <span>{label}</span>
        {badge}
      </div>
      <div className="mt-2 text-2xl font-semibold tabular-nums">{value}</div>
      {hint && <div className="mt-1 text-xs text-muted">{hint}</div>}
    </Card>
  )
}
