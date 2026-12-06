import { useEffect, useRef, useState } from 'react'
import { apiGet } from '../api/client'
import type { Db, LogSpan, LogStats, Page, RequestLog } from '../api/types'
import { useApi, useDebounced } from '../hooks/useApi'
import { usePersistentState } from '../hooks/usePersistentState'
import { navigate, useLocation, withQueryParam } from '../router'
import {
  Alert,
  Badge,
  Button,
  Card,
  DataTable,
  DbBadge,
  EntityPage,
  FactGrid,
  HTTP_METHODS,
  Input,
  InfoHint,
  MethodBadge,
  Modal,
  MultiSelect,
  PageHeader,
  SearchInput,
  Section,
  Select,
  Spinner,
  cx,
  type Column,
  type SortState,
  type Tone,
} from '../ui'

/**
 * Logs: every request the backend handled and the DB calls it made (Neo4j, MongoDB, Elasticsearch), read from the
 * `query-logs` data stream in Elasticsearch. Kibana is the "big" UI over the same data (button top right).
 *
 * GET /api/logs?q=&method=&outcome=&db=&minDuration=&sinceMinutes=&until=&page=&size=&sort=&order=  ->  Page<RequestLog>
 *     bool/filter + range + nested query (text inside raw DB queries), sorted and paged by Elasticsearch.
 *     The table loads lazily: the next page is fetched when the end of the table scrolls into view.
 * GET /api/logs/stats?<same filters>  ->  LogStats: count, p95 (percentiles agg), error rate (filter agg),
 *     sum of DB calls, max duration and a date_histogram for the chart.
 * GET /api/logs/{traceId}  ->  one RequestLog with its spans (raw queries, params, timings).
 *
 * The page's own reads are logged too (they are Elasticsearch requests like any other), so "GET /api/logs" shows up
 * in the table. The open modal is in the URL (?open=<traceId>), its "Open as page" button goes to /logs/<traceId>.
 */

const KIBANA_URL = import.meta.env.VITE_KIBANA_URL ?? 'http://localhost:5601'
/** Elasticsearch pages through the first 10,000 hits only (index.max_result_window). */
const MAX_WINDOW = 10_000
const DEFAULT_SORT: SortState = { key: 'time', dir: 'desc' }
/** Rows fetched per scroll step. */
const BATCH = 30

const OUTCOME_OPTIONS = [
  { value: 'success', label: '2xx / 3xx' },
  { value: 'client_error', label: '4xx' },
  { value: 'server_error', label: '5xx' },
]
const DB_OPTIONS = [
  { value: 'neo4j', label: 'Neo4j' },
  { value: 'mongodb', label: 'MongoDB' },
  { value: 'elasticsearch', label: 'Elastic' },
]
const METHOD_OPTIONS = HTTP_METHODS.map((m) => ({ value: m, label: m }))
const DURATION_OPTIONS = [
  { value: '', label: '≥ 0 ms' },
  { value: '50', label: '≥ 50 ms' },
  { value: '100', label: '≥ 100 ms' },
  { value: '500', label: '≥ 500 ms' },
]
/** "Last N <unit>": a number plus a unit, or all time. Sent to the API as sinceMinutes. */
type RangeUnit = 'minutes' | 'hours' | 'days' | 'all'
interface TimeRange {
  amount: number
  unit: RangeUnit
}
const UNIT_MINUTES: Record<Exclude<RangeUnit, 'all'>, number> = { minutes: 1, hours: 60, days: 24 * 60 }
const UNIT_OPTIONS = [
  { value: 'minutes', label: 'minutes' },
  { value: 'hours', label: 'hours' },
  { value: 'days', label: 'days' },
  { value: 'all', label: 'All time' },
]
const DEFAULT_RANGE: TimeRange = { amount: 24, unit: 'hours' }
/** null = all time (no restriction). */
const rangeMinutes = (r: TimeRange): number | null =>
  r.unit === 'all' ? null : Math.max(1, Math.round(r.amount || 1)) * UNIT_MINUTES[r.unit]

const statusTone = (status: number): Tone => (status >= 500 ? 'danger' : status >= 400 ? 'warning' : 'success')
/** "/api/courses/{id}" -> "/courses/{id}": every endpoint starts with /api, so it is left out of the display. */
const noApi = (p: string | null | undefined) => (p ?? '').replace(/^\/api(?=\/|$)/, '') || '/'
const request = (l: RequestLog) => `${l.method ?? ''} ${noApi(l.route ?? l.path)}`.trim()
const shortTrace = (id: string) => id.slice(0, 8)
const clock = (iso: string | null) => (iso ? new Date(iso).toLocaleTimeString('en-GB') : '-')
const dateTime = (iso: string | null) =>
  iso ? new Date(iso).toLocaleString('en-GB', { dateStyle: 'medium', timeStyle: 'medium' }) : '-'
/** "02 Dec 14:42" for ranges longer than a day, where the time alone would be ambiguous. */
const dayAndClock = (iso: string | null) =>
  iso ? new Date(iso).toLocaleString('en-GB', { day: '2-digit', month: 'short', hour: '2-digit', minute: '2-digit' }) : '-'
const ms = (n: number) => `${Math.round(n).toLocaleString('en-US')} ms`

export function LogsPage() {
  const [query, setQuery] = useState('')
  const [outcomes, setOutcomes] = useState<string[]>([])
  const [dbs, setDbs] = useState<string[]>([])
  const [methods, setMethods] = useState<string[]>([])
  const [minDuration, setMinDuration] = useState('')
  const [range, setRange] = usePersistentState<TimeRange>('logs.range', DEFAULT_RANGE)
  // Typing "120" should not send three requests (1, 12, 120).
  const sinceMinutes = useDebounced(rangeMinutes(range))
  const [page, setPage] = useState(1)
  const [sort, setSort] = usePersistentState<SortState>('logs.sort', DEFAULT_SORT)
  const openId = useLocation().query.get('open')

  const q = useDebounced(query.trim())
  const filters = new URLSearchParams()
  if (q) filters.set('q', q)
  if (outcomes.length) filters.set('outcome', outcomes.join(','))
  if (dbs.length) filters.set('db', dbs.join(','))
  if (methods.length) filters.set('method', methods.join(','))
  if (minDuration) filters.set('minDuration', minDuration)
  if (sinceMinutes != null) filters.set('sinceMinutes', String(sinceMinutes))
  const listParams = new URLSearchParams(filters)
  listParams.set('size', String(BATCH))
  listParams.set('sort', sort.key)
  listParams.set('order', sort.dir)
  const listKey = listParams.toString()

  const stats = useApi<LogStats>(`/api/logs/stats?${filters}`)

  // Lazy loading: `rows` grows by one page each time the table is scrolled to its end. A new filter or sort resets
  // to page 1 (the setters below also reset `page`, so both change in one render). `busy` is a ref, not state, so two
  // scroll events in the same frame cannot both ask for the next page.
  const [rows, setRows] = useState<RequestLog[]>([])
  const [total, setTotal] = useState(0)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const busy = useRef(true)
  // The list is a snapshot: page 1 fixes "until" and every later page asks for the same moment. Without it each new
  // request (including this page's own reads) pushed the rows down, so later pages came back as duplicates.
  const until = useRef('')
  const currentKey = useRef(listKey)
  currentKey.current = listKey
  useEffect(() => {
    busy.current = true
    setLoading(true)
    if (page === 1) until.current = new Date().toISOString()
    apiGet<Page<RequestLog>>(`/api/logs?${listKey}&page=${page}&until=${encodeURIComponent(until.current)}`)
      .then((res) => {
        if (currentKey.current !== listKey) return // the filter changed meanwhile: this answer is stale
        if (res.data == null) return setError(res.error?.message ?? 'Unknown error')
        const items = res.data.items
        setError(null)
        setTotal(res.data.total)
        // Safety net (e.g. a browser clock ahead of the server): never show a row twice.
        setRows((prev) => {
          if (page === 1) return items
          const seen = new Set(prev.map((r) => r.traceId))
          return [...prev, ...items.filter((r) => !seen.has(r.traceId))]
        })
      })
      .catch((e: Error) => currentKey.current === listKey && setError(e.message))
      .finally(() => {
        if (currentKey.current !== listKey) return
        busy.current = false
        setLoading(false)
      })
  }, [listKey, page])
  const loadMore = () => {
    if (busy.current) return
    busy.current = true
    setPage((p) => p + 1)
  }

  // Any change of filter or sort starts again from page 1.
  const filtered = <T,>(set: (v: T) => void) => (v: T) => {
    set(v)
    setPage(1)
  }
  // Elasticsearch only reaches the first 10,000 hits, so loading stops there; the chart still counts everything.
  const hasMore = !error && rows.length < Math.min(total, MAX_WINDOW)
  const longRange = sinceMinutes == null || sinceMinutes > 24 * 60
  const columns = logColumns(longRange)

  return (
    <section className="flex h-full min-h-[560px] flex-col gap-4">
      <PageHeader
        title="Logs"
        meta={
          <>
            <DbBadge db="elasticsearch" />
            <span>query-logs</span>
            <InfoHint title="What is logged">
              Every request the backend handles is written to Elasticsearch with each Neo4j, MongoDB and Elasticsearch
              call it made: the raw query, its parameters, timing and result size. Click a row to see them. Kibana is the
              full dashboard UI over the same data.
            </InfoHint>
          </>
        }
        actions={
          <a href={`${KIBANA_URL}/app/discover`} target="_blank" rel="noreferrer">
            <Button variant="secondary">Open in Kibana ↗</Button>
          </a>
        }
      />

      {/* Always one row: the search box gives up its width first. */}
      <div className="flex items-center gap-1.5">
        <div className="min-w-28 flex-1">
          <SearchInput value={query} onChange={filtered(setQuery)} placeholder="Trace id, route, query" />
        </div>
        <MultiSelect label="Method" values={methods} options={METHOD_OPTIONS} onChange={filtered(setMethods)} className="w-32 shrink-0" />
        <MultiSelect label="Status" values={outcomes} options={OUTCOME_OPTIONS} onChange={filtered(setOutcomes)} className="w-[124px] shrink-0" />
        <MultiSelect label="DB" values={dbs} options={DB_OPTIONS} onChange={filtered(setDbs)} className="w-28 shrink-0" />
        <Select value={minDuration} options={DURATION_OPTIONS} onChange={filtered(setMinDuration)} className="w-[104px] shrink-0" />
        <RangePicker value={range} onChange={filtered(setRange)} />
      </div>

      {(error || stats.error) && <Alert tone="danger">Backend error: {error ?? stats.error}</Alert>}

      <RequestsChart stats={stats.error ? null : stats.data} />

      <DataTable
        columns={columns}
        rows={error ? [] : rows.length === 0 && loading ? null : rows}
        rowKey={(l) => l.traceId}
        selectedKey={openId}
        onRowClick={(l) => navigate(withQueryParam('open', l.traceId))}
        empty="No requests match these filters"
        fill
        onEndReached={hasMore ? loadMore : undefined}
        sort={sort}
        onSortChange={filtered(setSort)}
        footer={
          rows.length > 0 ? (
            <div className="flex items-center gap-2 px-4 py-2.5 text-sm text-muted tabular-nums">
              {loading && <Spinner />}
              <span>
                {rows.length.toLocaleString('en-US')} of {total.toLocaleString('en-US')}
                {total > MAX_WINDOW && rows.length >= MAX_WINDOW ? ' (Elasticsearch shows the first 10,000; narrow the filter to see older requests)' : ''}
              </span>
            </div>
          ) : undefined
        }
      />

      <LogModal id={openId} />
    </section>
  )
}

/** Time range as two fields: a number and a unit, e.g. [24] [hours ▾] = the last 24 hours. */
function RangePicker({ value, onChange }: { value: TimeRange; onChange: (r: TimeRange) => void }) {
  const all = value.unit === 'all'
  return (
    <>
      {!all && (
        <Input
          type="number"
          min={1}
          aria-label="Time range: how many"
          title="The last N minutes, hours or days"
          value={value.amount || ''}
          onChange={(e) => onChange({ ...value, amount: Number(e.target.value) })}
          className="!w-16 shrink-0 [appearance:textfield] text-right font-medium tabular-nums [&::-webkit-inner-spin-button]:appearance-none"
        />
      )}
      <Select
        value={value.unit}
        options={UNIT_OPTIONS}
        onChange={(unit) => onChange({ ...value, unit: unit as RangeUnit })}
        className="w-[104px] shrink-0"
      />
    </>
  )
}

function logColumns(longRange: boolean): Column<RequestLog>[] {
  return [
    {
      header: 'Trace',
      cell: (l) => (
        <span className="font-mono text-xs text-muted" title={l.traceId}>
          {shortTrace(l.traceId)}
        </span>
      ),
    },
    {
      header: 'Time',
      sortKey: 'time',
      className: 'whitespace-nowrap text-muted',
      cell: (l) => <span title={dateTime(l.timestamp)}>{longRange ? dayAndClock(l.timestamp) : clock(l.timestamp)}</span>,
    },
    { header: 'Method', cell: (l) => <MethodBadge method={l.method} /> },
    {
      header: 'Request',
      sortKey: 'request',
      // overflow-clip, not hidden/truncate: an overflow:hidden cell is a scroll container and swallows the mouse wheel.
      className: 'max-w-0 w-full overflow-clip text-ellipsis whitespace-nowrap',
      cell: (l) => <span title={l.path ?? undefined}>{noApi(l.route ?? l.path)}</span>,
    },
    { header: 'Status', sortKey: 'status', cell: (l) => <Badge tone={statusTone(l.status)}>{l.status}</Badge> },
    { header: 'Duration', sortKey: 'duration', align: 'right', className: 'whitespace-nowrap', cell: (l) => ms(l.durationMs) },
    { header: 'DB calls', className: 'w-56', cell: (l) => <DbCalls log={l} /> },
  ]
}

/** One badge per database the request touched, or a hint when it touched none (e.g. rejected by the auth guard). */
function DbCalls({ log }: { log: RequestLog }) {
  if (log.dbs.length === 0) {
    return <span className="text-xs text-muted">{log.status === 401 || log.status === 403 ? 'no DB call (auth guard)' : 'no DB call'}</span>
  }
  return (
    <span className="flex gap-1">
      {log.dbs.map((d) => (
        <DbBadge key={d} db={d} />
      ))}
    </span>
  )
}

/**
 * "Requests over time": five numbers and one bar per time bucket, all from Elasticsearch aggregations.
 * Each bar stacks successful requests (blue), 4xx (amber) and 5xx (red); hover shows the exact numbers.
 */
function RequestsChart({ stats }: { stats: LogStats | null }) {
  const max = Math.max(1, ...(stats?.buckets.map((b) => b.count) ?? []))
  const peak = stats ? stats.buckets.reduce((best, b) => (b.count > best.count ? b : best), stats.buckets[0] ?? { count: 0 }) : null
  const number = (n: number | undefined) => (n == null ? '-' : n.toLocaleString('en-US'))
  const items: Array<[string, string, string?]> = [
    ['Requests', number(stats?.requests)],
    ['p95 latency', stats ? ms(stats.p95Ms) : '-'],
    ['Errors', stats ? `${(stats.errorRate * 100).toFixed(1)} %` : '-', stats && stats.errorRate > 0 ? 'text-danger' : undefined],
    ['DB calls', number(stats?.dbCalls)],
    ['Slowest', stats ? ms(stats.slowestMs) : '-'],
  ]
  const buckets = stats?.buckets ?? []

  return (
    <Card className="p-0">
      <div className="flex items-center gap-2 border-b border-line px-4 py-3">
        <h2 className="text-sm font-semibold">Requests over time</h2>
        <DbBadge db="elasticsearch" className="ml-auto" />
      </div>
      <div className="flex flex-col gap-3 p-4">
        <dl className="flex flex-wrap gap-x-10 gap-y-2">
          {items.map(([label, value, tone]) => (
            <div key={label}>
              <dt className="text-xs text-muted">{label}</dt>
              <dd className={cx('text-xl font-semibold tabular-nums', tone)}>{value}</dd>
            </div>
          ))}
        </dl>
        <div className="flex h-[90px] items-end gap-1" role="img" aria-label="Requests per time bucket">
          {buckets.map((b, i) => {
            const ok = b.count - b.clientErrors - b.serverErrors
            return (
              <div key={b.start} className="group relative flex h-full flex-1 flex-col justify-end">
                <div
                  className={cx('flex min-h-px flex-col rounded-t-[3px]', b === peak ? 'bg-brand-600' : 'bg-brand-200')}
                  style={{ height: `${(b.count / max) * 100}%` }}
                >
                  {b.serverErrors > 0 && <div className="rounded-t-[3px] bg-danger" style={{ height: `${(b.serverErrors / b.count) * 100}%`, minHeight: 2 }} />}
                  {b.clientErrors > 0 && <div className="bg-warning" style={{ height: `${(b.clientErrors / b.count) * 100}%`, minHeight: 2 }} />}
                </div>
                <div
                  role="tooltip"
                  className={cx(
                    'pointer-events-none absolute bottom-full z-20 mb-1.5 hidden w-max min-w-44 rounded-control border border-line bg-surface px-3 py-2 text-xs shadow-pop group-hover:block',
                    i < buckets.length / 2 ? 'left-0' : 'right-0',
                  )}
                >
                  <div className="mb-1 font-semibold text-ink">{bucketRange(b.start, stats!.bucketMinutes)}</div>
                  <TooltipRow color="bg-brand-400" label="Successful" value={ok} />
                  <TooltipRow color="bg-warning" label="Client errors (4xx)" value={b.clientErrors} />
                  <TooltipRow color="bg-danger" label="Server errors (5xx)" value={b.serverErrors} />
                  <div className="mt-1 flex justify-between gap-4 border-t border-line pt-1 text-muted">
                    <span>Total</span>
                    <span className="font-medium text-ink tabular-nums">{b.count.toLocaleString('en-US')}</span>
                  </div>
                </div>
              </div>
            )
          })}
          {buckets.length === 0 && <span className="m-auto text-sm text-muted">No requests in this range</span>}
        </div>
      </div>
    </Card>
  )
}

function TooltipRow({ color, label, value }: { color: string; label: string; value: number }) {
  return (
    <div className="flex items-center gap-2 py-px">
      <span className={cx('size-2 rounded-full', color)} />
      <span className="text-muted">{label}</span>
      <span className="ml-auto pl-4 font-medium text-ink tabular-nums">{value.toLocaleString('en-US')}</span>
    </div>
  )
}

/** "2 Dec, 17:00 – 18:00" (or both dates when the bucket crosses midnight, e.g. daily bars). */
function bucketRange(startIso: string, minutes: number) {
  const start = new Date(startIso)
  const end = new Date(start.getTime() + minutes * 60_000)
  const time = (d: Date) => d.toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' })
  const day = (d: Date) => d.toLocaleDateString('en-GB', { day: 'numeric', month: 'short' })
  return start.toDateString() === end.toDateString() ? `${day(start)}, ${time(start)} – ${time(end)}` : `${day(start)} ${time(start)} – ${day(end)} ${time(end)}`
}

/** Loads GET /api/logs/{traceId}; returns null until the data for this id has arrived. */
function useLog(id: string | null) {
  const details = useApi<RequestLog>(id ? `/api/logs/${encodeURIComponent(id)}` : null)
  return { data: details.data && details.data.traceId === id ? details.data : null, error: details.error }
}

/** Peek view over the list. Close = remove ?open from the URL; expand = go to /logs/<traceId>. */
function LogModal({ id }: { id: string | null }) {
  const { data: log, error } = useLog(id)
  return (
    <Modal
      open={id != null}
      size="lg"
      onClose={() => navigate(withQueryParam('open', null))}
      onExpand={id ? () => navigate(`/logs/${encodeURIComponent(id)}`) : undefined}
      title={log ? request(log) : 'Loading…'}
      subtitle={log ? `${dateTime(log.timestamp)} · trace ${shortTrace(log.traceId)}` : undefined}
      badge={<DbBadge db="elasticsearch" />}
    >
      {error && <Alert tone="danger">Backend error: {error}</Alert>}
      {log && <LogBody log={log} />}
    </Modal>
  )
}

/** /logs/{traceId}: the same content as the modal, as a page of its own. */
export function LogPage({ id }: { id: string }) {
  const { data: log, error } = useLog(id)
  return (
    <EntityPage
      back={{ to: '/logs', label: 'Logs' }}
      title={log ? request(log) : error ? 'Request not found' : 'Loading…'}
      subtitle={log ? `${dateTime(log.timestamp)} · trace ${shortTrace(log.traceId)}` : undefined}
      badge={<DbBadge db="elasticsearch" />}
    >
      {error && <Alert tone="danger">Backend error: {error}</Alert>}
      {log && <LogBody log={log} />}
    </EntityPage>
  )
}

/** The request, then each DB call with its raw query, the parameters and the timing. */
function LogBody({ log }: { log: RequestLog }) {
  const kibana = `${KIBANA_URL}/app/discover#/?_a=${encodeURIComponent(`(query:(language:kuery,query:'traceId:"${log.traceId}"'))`)}`
  return (
    <>
      <Section title="Request">
        <FactGrid
          items={[
            ['Status', <Badge tone={statusTone(log.status)}>{log.status}</Badge>],
            ['Duration', ms(log.durationMs)],
            ['Time in databases', ms(log.dbDurationMs)],
            ['Method', log.method],
            ['Route', <span className="font-mono text-xs">{log.route ? noApi(log.route) : '-'}</span>],
            ['Path', <span className="font-mono text-xs">{log.path ? noApi(log.path) + (log.query ? `?${log.query}` : '') : '-'}</span>],
            ['User', `${log.userId ?? 'anonymous'} (${log.userRole ?? 'public'})`],
            ['App version', log.appVersion],
            [
              'Trace id',
              <span className="font-mono text-xs" title="Same value as the X-Trace-Id response header">
                {log.traceId}
              </span>,
            ],
          ]}
        />
        {log.errorMessage && (
          <div className="mt-3">
            <Alert tone="danger">
              {log.errorType ? `${log.errorType}: ` : ''}
              {log.errorMessage}
            </Alert>
          </div>
        )}
        <a href={kibana} target="_blank" rel="noreferrer" className="mt-3 inline-block text-sm font-medium text-brand-700 hover:underline">
          Open this trace in Kibana ↗
        </a>
      </Section>

      {log.requestBody && (
        <Section title="Request body">
          <BodyBlock text={log.requestBody} />
        </Section>
      )}
      {log.responseBody && (
        <Section title="Response body">
          <BodyBlock text={log.responseBody} />
        </Section>
      )}

      <Section title={`DB calls (${log.spans.length})`}>
        {log.spans.length === 0 ? (
          <span className="text-muted">This request made no database call.</span>
        ) : (
          <ol className="space-y-3">
            {log.spans.map((s) => (
              <SpanCard key={s.spanIndex} span={s} />
            ))}
          </ol>
        )}
      </Section>
    </>
  )
}

/** A JSON body, pretty-printed when it is complete JSON (a body cut at the size limit is shown as it was stored). */
function BodyBlock({ text }: { text: string }) {
  let shown = text
  try {
    shown = JSON.stringify(JSON.parse(text), null, 2)
  } catch {
    // cut off or not JSON: show the stored text
  }
  return (
    <pre className="max-h-64 overflow-auto rounded-control bg-code-bg px-3 py-2 font-mono text-xs whitespace-pre-wrap break-all text-code-ink">
      {shown}
    </pre>
  )
}

const LANGUAGE: Record<string, string> = { cypher: 'Cypher', mongo: 'MongoDB shell', 'es-dsl': 'Elasticsearch DSL' }

function SpanCard({ span }: { span: LogSpan }) {
  const params = Object.keys(span.params ?? {}).length > 0 ? JSON.stringify(span.params, null, 2) : null
  return (
    <li className="overflow-hidden rounded-control border border-line">
      <div className="flex flex-wrap items-center gap-2 border-b border-line bg-slate-50 px-3 py-2 text-sm">
        <span className="text-xs text-muted tabular-nums">#{span.spanIndex + 1}</span>
        <DbBadge db={span.db as Db} />
        <span className="font-medium">{span.operation}</span>
        {span.language && <span className="text-xs text-muted">{LANGUAGE[span.language] ?? span.language}</span>}
        <span className="ml-auto flex items-center gap-3 text-xs text-muted tabular-nums">
          {span.rows != null && <span>{span.rows} rows</span>}
          <span className="font-medium text-ink">{ms(span.durationMs)}</span>
        </span>
      </div>
      <pre className="max-h-64 overflow-auto bg-code-bg px-3 py-2 font-mono text-xs whitespace-pre-wrap text-code-ink">{span.query}</pre>
      {params && (
        <details className="border-t border-line px-3 py-1.5 text-xs">
          <summary className="cursor-pointer text-muted">Parameters</summary>
          <pre className="mt-1 overflow-auto font-mono whitespace-pre-wrap">{params}</pre>
        </details>
      )}
      {span.error && <div className="border-t border-line bg-danger-soft px-3 py-1.5 text-xs text-danger">{span.error}</div>}
    </li>
  )
}
