import type { ReactNode } from 'react'
import { Link } from '../router'
import { Outline, type OutlineItem } from './Outline'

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
  outline,
}: {
  back: { to: string; label: string }
  title: ReactNode
  subtitle?: ReactNode
  badge?: ReactNode
  children: ReactNode
  /** Section links shown on the left (like the Google Docs outline) when there is room for them. */
  outline?: OutlineItem[]
}) {
  const article = (
    <article className="mx-auto w-full max-w-4xl min-w-0 space-y-4">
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
  if (!outline?.length) return article
  // A container query, not a viewport one: the page is narrower when the sidebar or the inspector is open.
  return (
    <div className="@container">
      <div className="mx-auto grid max-w-6xl gap-6 @3xl:grid-cols-[160px_minmax(0,1fr)]">
        <Outline items={outline} className="hidden @3xl:block" />
        {article}
      </div>
    </div>
  )
}
