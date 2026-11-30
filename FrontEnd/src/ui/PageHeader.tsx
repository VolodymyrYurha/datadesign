import type { ReactNode } from 'react'

/** Title row of a page: title, DB badges and a count on the left, actions on the right. */
export function PageHeader({ title, meta, actions }: { title: string; meta?: ReactNode; actions?: ReactNode }) {
  return (
    <div className="flex flex-wrap items-center gap-3">
      <h1 className="text-2xl font-semibold tracking-tight">{title}</h1>
      {meta && <div className="flex items-center gap-2 text-sm text-muted">{meta}</div>}
      {actions && <div className="ml-auto flex min-w-0 flex-1 items-center justify-end gap-2">{actions}</div>}
    </div>
  )
}
