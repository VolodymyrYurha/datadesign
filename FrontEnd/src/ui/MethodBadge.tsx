import { cx } from './cx'

/** Swagger/Scalar-style HTTP method colors, the same on the Logs and Analytics pages. */
const METHOD_STYLES: Record<string, string> = {
  GET: 'bg-sky-100 text-sky-700',
  POST: 'bg-emerald-100 text-emerald-700',
  PUT: 'bg-amber-100 text-amber-700',
  PATCH: 'bg-violet-100 text-violet-700',
  DELETE: 'bg-rose-100 text-rose-700',
}

export const HTTP_METHODS = Object.keys(METHOD_STYLES)

export function MethodBadge({ method }: { method: string | null | undefined }) {
  const m = method ?? '-'
  return (
    <span className={cx('inline-flex rounded-md px-2 py-0.5 font-mono text-xs font-semibold', METHOD_STYLES[m] ?? 'bg-slate-100 text-slate-700')}>
      {m}
    </span>
  )
}
