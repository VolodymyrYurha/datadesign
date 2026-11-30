import { useSyncExternalStore, type AnchorHTMLAttributes, type MouseEvent } from 'react'

/**
 * A very small client-side router (no dependency): the URL is the state, like routing in Blazor.
 * - useLocation() re-renders when the URL changes (link click, navigate(), browser back/forward).
 * - navigate('/courses/35265626') pushes a history entry, so Back works.
 * - <Link to="..."> is a real <a href>: cmd/ctrl-click still opens a new tab.
 * nginx (and the Vite dev server) serve index.html for every path, so deep links and refresh work.
 */
const listeners = new Set<() => void>()
const notify = () => listeners.forEach((l) => l())
window.addEventListener('popstate', notify)

function subscribe(listener: () => void) {
  listeners.add(listener)
  return () => {
    listeners.delete(listener)
  }
}

const currentHref = () => window.location.pathname + window.location.search

export interface Location {
  path: string
  /** Path split into parts: "/courses/35265626" -> ["courses", "35265626"]. */
  segments: string[]
  query: URLSearchParams
}

export function useLocation(): Location {
  const href = useSyncExternalStore(subscribe, currentHref)
  const url = new URL(href, window.location.origin)
  return {
    path: url.pathname,
    segments: url.pathname.split('/').filter(Boolean).map(decodeURIComponent),
    query: url.searchParams,
  }
}

export function navigate(to: string, { replace = false }: { replace?: boolean } = {}) {
  if (to === currentHref()) return
  if (replace) window.history.replaceState(null, '', to)
  else window.history.pushState(null, '', to)
  notify()
}

/** The current URL with one query parameter set (or removed when value is null). */
export function withQueryParam(name: string, value: string | null): string {
  const url = new URL(window.location.href)
  if (value == null) url.searchParams.delete(name)
  else url.searchParams.set(name, value)
  return url.pathname + url.search
}

/** In-app link. A plain click navigates without reloading; modifier clicks behave like a normal link. */
export function Link({ to, onClick, ...rest }: AnchorHTMLAttributes<HTMLAnchorElement> & { to: string }) {
  const handle = (e: MouseEvent<HTMLAnchorElement>) => {
    onClick?.(e)
    if (e.defaultPrevented || e.button !== 0 || e.metaKey || e.ctrlKey || e.shiftKey || e.altKey) return
    e.preventDefault()
    navigate(to)
  }
  return <a href={to} onClick={handle} {...rest} />
}
