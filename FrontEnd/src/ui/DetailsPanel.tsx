import { useEffect, type ReactNode } from 'react'
import { cx } from './cx'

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

/** Labelled group inside a details panel or modal. */
export function Section({ title, children }: { title: string; children: ReactNode }) {
  return (
    <section>
      <h3 className="mb-1.5 text-xs font-semibold tracking-wide text-muted uppercase">{title}</h3>
      {children}
    </section>
  )
}

/** Centered dialog with a dimmed backdrop. Closes on Escape and backdrop click. */
export function Modal({ open, title, onClose, children }: { open: boolean; title: string; onClose: () => void; children: ReactNode }) {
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
        aria-label={title}
        onClick={(e) => e.stopPropagation()}
        className="w-full max-w-lg rounded-card bg-surface shadow-pop"
      >
        <div className="flex items-center border-b border-line px-5 py-3">
          <h2 className="font-semibold">{title}</h2>
          <button aria-label="Close" onClick={onClose} className="ml-auto text-lg leading-none text-muted hover:text-ink">
            ×
          </button>
        </div>
        <div className="p-5 text-sm">{children}</div>
      </div>
    </div>
  )
}
