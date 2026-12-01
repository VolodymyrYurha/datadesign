import type { ReactNode } from 'react'
import { Icons } from './icons'

/** Small (i) icon that shows an explanation on hover or keyboard focus, so help text does not clutter the view. */
export function InfoHint({ title, children }: { title?: string; children: ReactNode }) {
  return (
    <span className="group relative inline-flex">
      <button type="button" aria-label={title ?? 'More info'} className="rounded-full text-muted hover:text-brand-700 focus-visible:text-brand-700 focus-visible:outline-none">
        <Icons.info className="size-4" />
      </button>
      <span
        role="tooltip"
        className="invisible absolute top-1/2 left-full z-20 ml-2 w-72 -translate-y-1/2 rounded-control border border-line bg-surface px-3 py-2.5 text-xs font-normal tracking-normal text-muted normal-case opacity-0 shadow-pop transition-opacity group-focus-within:visible group-focus-within:opacity-100 group-hover:visible group-hover:opacity-100"
      >
        {title && <span className="mb-1 block font-semibold text-ink">{title}</span>}
        {children}
      </span>
    </span>
  )
}
