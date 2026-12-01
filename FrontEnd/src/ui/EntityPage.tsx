import type { ReactNode } from 'react'
import { Link } from '../router'

/**
 * Full-page view of one entity (the "open as page" target of a details modal, like a Notion page).
 * Same content as the modal, more room: back link, title row, then the sections in a card.
 */
export function EntityPage({
  back,
  title,
  subtitle,
  badge,
  children,
}: {
  back: { to: string; label: string }
  title: ReactNode
  subtitle?: ReactNode
  badge?: ReactNode
  children: ReactNode
}) {
  return (
    <article className="mx-auto max-w-4xl space-y-4">
      <Link to={back.to} className="inline-flex items-center gap-1 text-sm text-muted hover:text-brand-700">
        ← {back.label}
      </Link>
      <header className="flex flex-wrap items-start gap-3">
        <div className="min-w-0 flex-1">
          <h1 className="text-2xl font-semibold tracking-tight">{title}</h1>
          {subtitle && <p className="mt-0.5 text-sm text-muted">{subtitle}</p>}
        </div>
        {badge && <div className="flex items-center gap-2">{badge}</div>}
      </header>
      <div className="space-y-6 rounded-card border border-line bg-surface p-6 text-sm shadow-card">{children}</div>
    </article>
  )
}
