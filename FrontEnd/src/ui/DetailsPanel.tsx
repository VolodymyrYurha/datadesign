import { useEffect, type ReactNode } from 'react'
import { cx } from './cx'
import { Icons } from './icons'

/** Right-hand details card next to a table (the "open a row" pattern). */
export function DetailsPanel({
  title,
  subtitle,
  badge,
  onClose,
  children,
  className,
}: {
  title: ReactNode
  subtitle?: ReactNode
  badge?: ReactNode
  onClose?: () => void
  children: ReactNode
  className?: string
}) {
  return (
    <aside className={cx('h-fit rounded-card border border-line bg-surface shadow-card lg:sticky lg:top-0', className)}>
      <div className="flex items-start gap-3 border-b border-line p-4">
        <div className="min-w-0 flex-1">
          <h2 className="text-lg font-semibold">{title}</h2>
          {subtitle && <p className="text-sm text-muted">{subtitle}</p>}
        </div>
        {badge}
        {onClose && (
          <button aria-label="Close" onClick={onClose} className="rounded px-1 text-lg leading-none text-muted hover:text-ink">
            ×
          </button>
        )}
      </div>
      <div className="space-y-4 p-4 text-sm">{children}</div>
    </aside>
  )
}

/** Labelled group inside a details panel or modal. `badge` goes next to the title (e.g. the DB that answered). */
export function Section({ title, badge, id, children }: { title: string; badge?: ReactNode; id?: string; children: ReactNode }) {
  return (
    <section id={id} className={id ? 'scroll-mt-6' : undefined}>
      <h3 className="mb-1.5 flex items-center gap-2 text-xs font-semibold tracking-wide text-muted uppercase">
        {title}
        {badge && <span className="normal-case tracking-normal">{badge}</span>}
      </h3>
      {children}
    </section>
  )
}

/** Facts in columns, label above value (the "Details" block of the course modal). */
export function FactGrid({ items, columns = 3 }: { items: Array<[label: string, value: ReactNode]>; columns?: 2 | 3 }) {
  return (
    <dl className={cx('grid gap-x-6 gap-y-3', columns === 3 ? 'sm:grid-cols-3' : 'sm:grid-cols-2')}>
      {items.map(([label, value]) => (
        <div key={label} className="min-w-0">
          <dt className="text-xs text-muted">{label}</dt>
          <dd className="mt-0.5 break-words">{value ?? '-'}</dd>
        </div>
      ))}
    </dl>
  )
}

/** Label/value rows, e.g. "Position: Full Professor". */
export function InfoGrid({ items }: { items: Array<[label: string, value: ReactNode]> }) {
  return (
    <dl className="grid grid-cols-[140px_1fr] gap-x-4 gap-y-2">
      {items.map(([label, value]) => (
        <div key={label} className="contents">
          <dt className="text-muted">{label}</dt>
          <dd className="min-w-0 break-words">{value ?? '-'}</dd>
        </div>
      ))}
    </dl>
  )
}

/**
 * Centered dialog with a dimmed backdrop. Closes on Escape, the × button and a backdrop click.
 * The body scrolls when it is taller than the window. Use size="lg" for entity details.
 */
export function Modal({
  open,
  title,
  subtitle,
  badge,
  size = 'md',
  footer,
  onClose,
  onExpand,
  children,
}: {
  open: boolean
  title: ReactNode
  subtitle?: ReactNode
  badge?: ReactNode
  size?: 'md' | 'lg'
  footer?: ReactNode
  onClose: () => void
  /** Shows an "Open as page" button (like Notion's peek view) that calls this. */
  onExpand?: () => void
  children: ReactNode
}) {
  useEffect(() => {
    if (!open) return
    const onKey = (e: KeyboardEvent) => e.key === 'Escape' && onClose()
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [open, onClose])

  if (!open) return null
  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/30 p-4" onClick={onClose}>
      <div
        role="dialog"
        aria-modal
        onClick={(e) => e.stopPropagation()}
        className={cx(
          'flex max-h-[85vh] w-full flex-col rounded-card bg-surface shadow-pop',
          size === 'lg' ? 'max-w-2xl' : 'max-w-lg',
        )}
      >
        <div className="flex items-start gap-3 border-b border-line px-6 py-4">
          <div className="min-w-0 flex-1">
            <h2 className="text-lg font-semibold">{title}</h2>
            {subtitle && <p className="text-sm text-muted">{subtitle}</p>}
          </div>
          {badge && <div className="flex items-center gap-1.5">{badge}</div>}
          {onExpand && (
            <button
              aria-label="Open as page"
              title="Open as page"
              onClick={onExpand}
              className="grid size-7 place-items-center rounded-control text-muted hover:bg-brand-50 hover:text-brand-700"
            >
              <Icons.expand className="size-4" />
            </button>
          )}
          <button aria-label="Close" onClick={onClose} className="text-xl leading-none text-muted hover:text-ink">
            ×
          </button>
        </div>
        <div className="space-y-5 overflow-y-auto px-6 py-5 text-sm">{children}</div>
        {footer && <div className="flex justify-end gap-2 border-t border-line px-6 py-3">{footer}</div>}
      </div>
    </div>
  )
}
