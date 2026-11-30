import type { ReactNode } from 'react'
import { cx } from './cx'

type Tone = 'info' | 'danger' | 'success'
const tones: Record<Tone, string> = {
  info: 'border-brand-200 bg-brand-50 text-brand-900',
  danger: 'border-rose-200 bg-danger-soft text-danger',
  success: 'border-emerald-200 bg-success-soft text-success',
}

export function Alert({ tone = 'info', children, className }: { tone?: Tone; children: ReactNode; className?: string }) {
  return <div className={cx('rounded-control border px-3 py-2 text-sm', tones[tone], className)}>{children}</div>
}

/** Centered hint for empty lists and "select something" states. */
export function EmptyState({ title, children }: { title: string; children?: ReactNode }) {
  return (
    <div className="flex flex-col items-center justify-center gap-1 py-10 text-center">
      <div className="text-sm font-medium">{title}</div>
      {children && <div className="text-sm text-muted">{children}</div>}
    </div>
  )
}
