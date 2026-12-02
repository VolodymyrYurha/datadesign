import { useState } from 'react'
import type { ApiCall } from '../api/client'
import type { QuerySpan } from '../api/types'
import { useInspector } from '../inspector/InspectorContext'
import { Badge, Button, DbBadge, EmptyState, IconButton, Icons, cx } from '../ui'

/**
 * Right-hand foldable panel: every API call with the raw DB queries behind it, which DB ran them,
 * how long they took and how many rows came back. Newest call on top, expanded.
 * Folded, it is a 48px rail with the call count, so the page gets the width.
 */
export function QueryInspector({ folded, onToggle }: { folded: boolean; onToggle: () => void }) {
  const { calls, clear } = useInspector()

  if (folded) {
    return (
      <aside className="flex h-full flex-col items-center gap-3 border-l border-line bg-surface py-3">
        <IconButton icon="foldLeft" label="Open query inspector" onClick={onToggle} className="text-brand-700" />
        <button onClick={onToggle} title="Open query inspector" className="flex flex-col items-center gap-3 text-brand-700">
          <Icons.inspector />
          <Badge tone="brand">{calls.length}</Badge>
          <span className="text-xs font-semibold text-muted [writing-mode:vertical-rl]">Query inspector</span>
        </button>
      </aside>
    )
  }

  return (
    <aside className="flex h-full min-w-0 flex-col border-l border-line bg-surface">
      <div className="flex items-center gap-2 border-b border-line px-4 py-3">
        <h2 className="text-sm font-semibold">Query inspector</h2>
        <Badge tone="brand">{calls.length}</Badge>
        <div className="ml-auto flex items-center gap-1">
          <Button variant="ghost" size="sm" onClick={clear} disabled={calls.length === 0}>
            Clear
          </Button>
          <IconButton icon="foldRight" label="Fold query inspector" onClick={onToggle} className="text-brand-700" />
        </div>
      </div>
      <div className="flex-1 space-y-3 overflow-y-auto bg-canvas p-3">
        {calls.length === 0 && (
          <EmptyState title="No API calls yet">Search or open something, and its queries show up here.</EmptyState>
        )}
        {calls.map((call, i) => (
          <CallCard key={`${call.at.getTime()}-${i}`} call={call} defaultOpen={i === 0} />
        ))}
      </div>
    </aside>
  )
}

function CallCard({ call, defaultOpen }: { call: ApiCall; defaultOpen: boolean }) {
  const [open, setOpen] = useState(defaultOpen)
  const { meta } = call.response
  const ok = call.status < 400

  return (
    <div className="rounded-card border border-line bg-surface shadow-card">
      <button onClick={() => setOpen(!open)} className="flex w-full items-center gap-2 px-3 py-2.5 text-left">
        <span className="rounded bg-brand-50 px-1.5 py-0.5 font-mono text-[11px] font-semibold text-brand-700">
          {call.method}
        </span>
        <span className="min-w-0 flex-1 truncate font-mono text-xs" title={call.path}>
          {call.path.replace(/^\/api(?=\/|\?|$)/, '') || '/'}
        </span>
        <Badge tone={ok ? 'success' : 'danger'}>{call.status}</Badge>
        <span className="text-xs text-muted tabular-nums">{meta.durationMs} ms</span>
      </button>
      {open && (
        <div className="space-y-2 border-t border-line px-3 pt-2 pb-3">
          <div className="flex justify-between font-mono text-[11px] text-muted">
            <span>trace {meta.traceId ?? '-'}</span>
            <span>{call.at.toLocaleTimeString()}</span>
          </div>
          {meta.queries.length === 0 && <p className="text-xs text-muted">No database queries.</p>}
          {meta.queries.map((q, j) => (
            <QueryBlock key={j} q={q} />
          ))}
        </div>
      )}
    </div>
  )
}

function QueryBlock({ q }: { q: QuerySpan }) {
  const [copied, setCopied] = useState(false)
  const copy = () => {
    navigator.clipboard?.writeText(q.query).then(() => {
      setCopied(true)
      setTimeout(() => setCopied(false), 1200)
    })
  }
  return (
    <div className={cx('rounded-control border', q.error ? 'border-rose-200' : 'border-line')}>
      <div className="flex items-center gap-2 px-2 py-1.5 text-xs">
        <DbBadge db={q.db} />
        <span className="font-medium">{q.operation}</span>
        <span className="ml-auto text-muted tabular-nums">
          {q.durationMs} ms{q.rows != null && ` · ${q.rows} rows`}
        </span>
        <button onClick={copy} className="text-brand-700 hover:underline">
          {copied ? 'Copied' : 'Copy'}
        </button>
      </div>
      <pre className="max-h-64 overflow-auto rounded-b-control bg-code-bg p-2 font-mono text-[11.5px] leading-relaxed whitespace-pre-wrap break-all text-code-ink">
        {q.query}
      </pre>
      {q.error && <div className="border-t border-rose-200 px-2 py-1 text-xs text-danger">{q.error}</div>}
    </div>
  )
}
