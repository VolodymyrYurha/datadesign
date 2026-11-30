import type { ReactNode } from 'react'
import type { Db } from '../api/types'
import { cx } from './cx'

export type Tone = 'neutral' | 'brand' | 'success' | 'danger' | 'warning'

const tones: Record<Tone, string> = {
  neutral: 'bg-slate-100 text-slate-700',
  brand: 'bg-brand-100 text-brand-800',
  success: 'bg-success-soft text-success',
  danger: 'bg-danger-soft text-danger',
  warning: 'bg-warning-soft text-warning',
}

/** Small label for statuses, roles, counts. */
export function Badge({ tone = 'neutral', children, className }: { tone?: Tone; children: ReactNode; className?: string }) {
  return (
    <span className={cx('inline-flex items-center rounded-full px-2 py-0.5 text-xs font-medium', tones[tone], className)}>
      {children}
    </span>
  )
}

const dbStyles: Record<Db, { label: string; className: string }> = {
  neo4j: { label: 'Neo4j', className: 'bg-neo4j-soft text-neo4j' },
  mongodb: { label: 'MongoDB', className: 'bg-mongodb-soft text-mongodb' },
  elasticsearch: { label: 'Elastic', className: 'bg-elastic-soft text-elastic' },
}

/** Which database powers a block. Every screen section and every inspector query shows one. */
export function DbBadge({ db, className }: { db: Db; className?: string }) {
  const s = dbStyles[db]
  return (
    <span
      className={cx('inline-flex items-center gap-1.5 rounded-md px-2 py-0.5 text-xs font-semibold', s.className, className)}
    >
      <span className="size-1.5 rounded-full bg-current" />
      {s.label}
    </span>
  )
}
