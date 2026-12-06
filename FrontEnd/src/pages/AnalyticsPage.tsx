import { useState, type ReactNode } from 'react'
import type {
  AnalyticsRun,
  Db,
  SparkDbRow,
  SparkEndpointRow,
  SparkErrorRow,
  SparkFormats,
  SparkKindRow,
  SparkQueryRow,
  SparkRddVsDataFrame,
  SparkRepeatedRow,
  SparkSagaRow,
  SparkStatusRow,
  SparkTimelineRow,
} from '../api/types'
import { useApi } from '../hooks/useApi'
import { navigate, useLocation, withQueryParam } from '../router'
import {
  Alert,
  Badge,
  Card,
  DataTable,
  DbBadge,
  EmptyState,
  FactGrid,
  InfoHint,
  Modal,
  PageHeader,
  Section,
  Select,
  Spinner,
  cx,
  type Column,
  type SortState,
  type Tone,
} from '../ui'

/**
 * Analytics: results of the Spark job over the query logs (assignment level 3).
 *
 *   DataPipeline/spark/query_log_analytics.py   (PySpark, `spark` compose service, every 15 min)
 *     reads   Elasticsearch `query-logs` through the elasticsearch-spark connector (one row per request, spans exploded)
 *     runs    Spark SQL per section + the same aggregation as RDD and DataFrame + a JSON vs Parquet comparison
 *     writes  one document per run to Elasticsearch `spark-analytics`
 *
 * GET /api/analytics                 -> the latest run (404 before the first run)
 * GET /api/analytics/runs            -> run history (without sections), for the run picker
 * GET /api/analytics/runs/{runId}    -> one older run
 *
 * The page only reads the stored results; the query inspector shows the Elasticsearch search that loaded them, and
 * every card can show the Spark SQL that computed it. Clicking a query shape opens it (?open=<queryHash>).
 */

const ms = (n: number | null | undefined) =>
  n == null ? '-' : `${n < 10 ? n.toFixed(1) : Math.round(n).toLocaleString('en-US')} ms`
const num = (n: number | null | undefined) => (n == null ? '-' : Math.round(n).toLocaleString('en-US'))
const pct = (n: number | null | undefined) => (n == null ? '-' : `${(n * 100).toFixed(1)} %`)
const bytes = (n: number) => (n >= 1024 * 1024 ? `${(n / 1024 / 1024).toFixed(1)} MB` : `${(n / 1024).toFixed(1)} KB`)
const dateTime = (iso: string | null | undefined) =>
  iso ? new Date(iso).toLocaleString('en-GB', { day: '2-digit', month: 'short', hour: '2-digit', minute: '2-digit', second: '2-digit' }) : '-'
const clock = (iso: string) => new Date(iso).toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' })
/** "/api/courses/{id}" -> "/courses/{id}"; "/**" is Spring's catch-all, i.e. no endpoint matched (404). */
const route = (r: string | null | undefined) => (r === '/**' ? 'no route (404)' : (r ?? '').replace(/^\/api(?=\/|$)/, '') || '/')
const oneLine = (q: string | null) => (q ?? '').replace(/\s+/g, ' ').trim()

const DB_BAR: Record<Db, string> = { neo4j: 'bg-neo4j', mongodb: 'bg-mongodb', elasticsearch: 'bg-elastic' }
const LANGUAGE: Record<string, string> = { cypher: 'Cypher', mongo: 'MongoDB shell', 'es-dsl': 'Elasticsearch DSL' }

export function SparkBadge({ className }: { className?: string }) {
  return (
    <span className={cx('inline-flex items-center gap-1.5 rounded-md bg-spark-soft px-2 py-0.5 text-xs font-semibold text-spark', className)}>
      <span className="size-1.5 rounded-full bg-current" />
      Spark
    </span>
  )
}

export function AnalyticsPage() {
  const [runId, setRunId] = useState('')
  const runs = useApi<AnalyticsRun[]>('/api/analytics/runs?limit=20')
  const run = useApi<AnalyticsRun>(runId ? `/api/analytics/runs/${encodeURIComponent(runId)}` : '/api/analytics')
  const openHash = useLocation().query.get('open')

  const runOptions = [
    { value: '', label: 'Latest run' },
    ...(runs.data ?? []).map((r) => ({ value: r.runId, label: dateTime(r.timestamp) })),
  ]
  const notRunYet = run.error != null && /not run yet/i.test(run.error)
  const data = run.data
  const s = data?.sections ?? {}

  return (
    <section className="flex flex-col gap-4">
      <PageHeader
        title="Analytics"
        meta={
          <>
            <SparkBadge />
            <span>query-logs → spark-analytics</span>
            <InfoHint title="How this is computed">
              A PySpark job reads every logged request from Elasticsearch (<code>query-logs</code>), flattens the DB calls
              into a second table and answers each question below with Spark SQL. It runs every 15 minutes in the{' '}
              <code>spark</code> container and stores one result document per run in Elasticsearch, which this page reads.
              Use the <b>Spark SQL</b> button on a card to see the exact query.
            </InfoHint>
          </>
        }
        actions={<Select value={runId} options={runOptions} onChange={setRunId} className="w-48" />}
      />

      {notRunYet ? (
        <Card>
          <EmptyState title="Spark has not run yet">
            Start it with <code className="font-mono">docker compose up -d spark</code> (it runs at start, then every 15
            minutes), or trigger a run now with <code className="font-mono">docker compose exec spark /opt/spark-job/run.sh once</code>.
          </EmptyState>
        </Card>
      ) : run.error ? (
        <Alert tone="danger">Backend error: {run.error}</Alert>
      ) : !data ? (
        <div className="flex items-center gap-2 text-sm text-muted">
          <Spinner /> Loading the latest Spark run…
        </div>
      ) : (
        <>
          <RunCard run={data} />
          {!s.overview ? (
            <Card>
              <EmptyState title="No logs to analyse">This run found no requests in query-logs. Use the app for a bit and wait for the next run.</EmptyState>
            </Card>
          ) : (
            <>
              <Overview o={s.overview.rows[0]} />
              <div className="grid gap-4 xl:grid-cols-2">
                {s.databases && <DatabasesCard section={s.databases} />}
                {s.timeline && <TimelineCard section={s.timeline} />}
              </div>
              <div className="grid gap-4 2xl:grid-cols-2">
                {s.readsVsWrites && <ReadsWritesCard section={s.readsVsWrites} />}
                {s.statusCodes && <StatusCard section={s.statusCodes} />}
              </div>
              {s.writeSaga && <WriteSagaCard section={s.writeSaga} />}
              {s.errors && <ErrorsCard section={s.errors} />}
              {s.endpoints && <EndpointsCard section={s.endpoints} />}
              {s.slowQueries && <QueriesCard section={s.slowQueries} openHash={openHash} />}
              {s.repeatedQueries && <RepeatedCard section={s.repeatedQueries} />}
              <div className="grid gap-4 xl:grid-cols-2">
                {s.rddVsDataFrame && <RddCard data={s.rddVsDataFrame} />}
                {s.formats && <FormatsCard data={s.formats} />}
              </div>
            </>
          )}
          <QueryModal row={s.slowQueries?.rows.find((r) => r.queryHash === openHash) ?? null} open={openHash != null} />
        </>
      )}
    </section>
  )
}

// ---------- building blocks ----------

/** Card with a title, a Spark badge and a "Spark SQL" toggle that shows the code that produced the card. */
function SparkCard({
  title,
  hint,
  code,
  ranMs,
  right,
  children,
  flush,
}: {
  title: string
  hint?: ReactNode
  code?: string
  ranMs?: number
  right?: ReactNode
  children: ReactNode
  /** no padding around the body (tables) */
  flush?: boolean
}) {
  const [showCode, setShowCode] = useState(false)
  return (
    <Card className="flex flex-col p-0">
      <div className="flex items-center gap-2 border-b border-line px-4 py-3">
        <h2 className="text-sm font-semibold whitespace-nowrap">{title}</h2>
        {hint && <InfoHint title={title}>{hint}</InfoHint>}
        <div className="ml-auto flex items-center gap-2">
          {right}
          {code && (
            <button
              type="button"
              onClick={() => setShowCode(!showCode)}
              aria-pressed={showCode}
              className={cx(
                'rounded-md border px-2 py-0.5 font-mono text-xs transition-colors',
                showCode ? 'border-spark bg-spark-soft text-spark' : 'border-line text-muted hover:text-ink',
              )}
            >
              <span className="whitespace-nowrap">{'</>'} Spark SQL</span>
            </button>
          )}
          <SparkBadge />
        </div>
      </div>
      {showCode && code && <CodeBlock code={code} note={ranMs != null ? `ran in ${ms(ranMs)}` : undefined} />}
      <div className={cx('flex-1', !flush && 'p-4')}>{children}</div>
    </Card>
  )
}

function CodeBlock({ code, note }: { code: string; note?: string }) {
  return (
    <div className="border-b border-line bg-code-bg">
      <pre className="max-h-72 overflow-auto px-4 py-3 font-mono text-xs whitespace-pre text-code-ink">{code}</pre>
      {note && <div className="px-4 pb-2 text-right text-[11px] text-muted">{note}</div>}
    </div>
  )
}

/** Horizontal share bar, 0..1. */
function Bar({ value, className }: { value: number; className?: string }) {
  return (
    <div className="h-1.5 w-full overflow-hidden rounded-full bg-slate-100">
      <div className={cx('h-full rounded-full', className ?? 'bg-brand-500')} style={{ width: `${Math.max(0, Math.min(1, value)) * 100}%` }} />
    </div>
  )
}

/** Client-side sorting for the small result tables (they hold at most 25 rows). */
function useSorted<T>(rows: T[], initial: SortState) {
  const [sort, setSort] = useState<SortState>(initial)
  const sorted = [...rows].sort((a, b) => {
    const x = (a as Record<string, unknown>)[sort.key]
    const y = (b as Record<string, unknown>)[sort.key]
    const c = typeof x === 'number' && typeof y === 'number' ? x - y : String(x ?? '').localeCompare(String(y ?? ''))
    return sort.dir === 'asc' ? c : -c
  })
  return { rows: sorted, sort, setSort }
}

// ---------- sections ----------

function RunCard({ run }: { run: AnalyticsRun }) {
  return (
    <Card className="flex flex-wrap items-center gap-x-8 gap-y-2 py-3 text-sm">
      <div>
        <div className="text-xs text-muted">Run</div>
        <div className="font-medium" title={run.runId}>
          {dateTime(run.timestamp)}
        </div>
      </div>
      <div>
        <div className="text-xs text-muted">Took</div>
        <div className="font-medium tabular-nums">{(run.durationMs / 1000).toFixed(1)} s</div>
      </div>
      <div>
        <div className="text-xs text-muted">Engine</div>
        <div className="font-medium">
          Spark {run.sparkVersion} · <span className="font-mono text-xs">{run.master}</span>
        </div>
      </div>
      <div className="min-w-0">
        <div className="text-xs text-muted">Input</div>
        <div className="flex items-center gap-2 font-medium tabular-nums">
          {num(run.input.requests)} requests · {num(run.input.spans)} DB calls
          <span className="text-xs font-normal text-muted">read from</span>
          <DbBadge db="elasticsearch" />
          <span className="font-mono text-xs">{run.source}</span>
          <span className="text-xs font-normal text-muted">in {ms(run.input.loadMs)}</span>
        </div>
      </div>
    </Card>
  )
}

function Overview({ o }: { o: NonNullable<NonNullable<AnalyticsRun['sections']>['overview']>['rows'][number] }) {
  const items: Array<[string, string, string?]> = [
    ['Requests', num(o.requests)],
    ['Errors', pct(o.requests ? o.errors / o.requests : 0), o.errors > 0 ? 'text-danger' : undefined],
    ['p50 / p95 / p99', `${num(o.p50Ms)} / ${num(o.p95Ms)} / ${num(o.p99Ms)} ms`],
    ['Slowest', ms(o.maxMs)],
    ['DB calls', num(o.dbCalls)],
    ['Time in DBs', pct(o.dbShare)],
    ['Endpoints', num(o.endpoints)],
  ]
  return (
    <Card>
      <dl className="flex flex-wrap gap-x-10 gap-y-3">
        {items.map(([label, value, tone]) => (
          <div key={label}>
            <dt className="text-xs text-muted">{label}</dt>
            <dd className={cx('text-xl font-semibold tabular-nums', tone)}>{value}</dd>
          </div>
        ))}
      </dl>
      <p className="mt-3 text-xs text-muted">
        Logs from {dateTime(o.fromTs)} to {dateTime(o.toTs)}
      </p>
    </Card>
  )
}

function DatabasesCard({ section }: { section: { code: string; ms: number; rows: SparkDbRow[] } }) {
  const totalMs = section.rows.reduce((sum, r) => sum + r.totalMs, 0) || 1
  return (
    <SparkCard
      title="Latency per database"
      code={section.code}
      ranMs={section.ms}
      hint="One row per DB after exploding each request's nested spans. The bar is the database's share of all time spent in DB calls."
    >
      <ul className="flex flex-col gap-4">
        {section.rows.map((r) => (
          <li key={r.db} className="flex flex-col gap-1.5">
            <div className="flex items-center gap-3 text-sm whitespace-nowrap">
              <DbBadge db={r.db} className="w-[76px] justify-center" />
              <span className="tabular-nums">{num(r.calls)} calls</span>
              <span className="text-xs text-muted tabular-nums">in {num(r.requests)} requests</span>
              <span className="ml-auto text-xs text-muted tabular-nums">{pct(r.totalMs / totalMs)} of DB time</span>
            </div>
            <Bar value={r.totalMs / totalMs} className={DB_BAR[r.db]} />
            <div className="flex gap-4 text-xs text-muted tabular-nums">
              <span>
                avg <b className="text-ink">{ms(r.avgMs)}</b>
              </span>
              <span>
                p95 <b className="text-ink">{ms(r.p95Ms)}</b>
              </span>
              <span>max {ms(r.maxMs)}</span>
              {r.avgRows != null && <span>{r.avgRows.toFixed(1)} rows / call</span>}
            </div>
            {r.errors > 0 && <span className="text-xs text-danger">{num(r.errors)} failed calls</span>}
          </li>
        ))}
      </ul>
    </SparkCard>
  )
}

/** Requests per bucket as bars, p95 and the 3-bucket moving average (a Spark window function) as lines. */
function TimelineCard({ section }: { section: { code: string; ms: number; rows: SparkTimelineRow[]; bucketSeconds: number } }) {
  const rows = section.rows
  const [hover, setHover] = useState<number | null>(null)
  const maxReq = Math.max(1, ...rows.map((r) => r.requests))
  const maxMs = Math.max(1, ...rows.map((r) => Math.max(r.p95Ms, r.movingAvgMs)))
  const W = 100
  const H = 100
  const x = (i: number) => (rows.length === 1 ? W / 2 : ((i + 0.5) / rows.length) * W)
  const y = (v: number) => H - (v / maxMs) * H * 0.9
  const line = (pick: (r: SparkTimelineRow) => number) => rows.map((r, i) => `${x(i)},${y(pick(r))}`).join(' ')
  const h = hover != null ? rows[hover] : null
  const minutes = Math.round(section.bucketSeconds / 60)

  return (
    <SparkCard
      title="Traffic over time"
      code={section.code}
      ranMs={section.ms}
      hint={`Requests per ${minutes}-minute bucket (bars). Lines: p95 latency and its moving average over 3 buckets, computed with a Spark window function (AVG ... OVER ... ROWS BETWEEN 2 PRECEDING AND CURRENT ROW).`}
    >
      <div className="relative h-[170px]" onMouseLeave={() => setHover(null)}>
        <div className="absolute inset-0 flex items-end gap-1">
          {rows.map((r, i) => (
            <div key={r.bucket} className="flex h-full flex-1 flex-col justify-end" onMouseEnter={() => setHover(i)}>
              <div
                className={cx('min-h-px rounded-t-[3px]', hover === i ? 'bg-brand-500' : 'bg-brand-200')}
                style={{ height: `${(r.requests / maxReq) * 100}%` }}
              >
                {r.errors > 0 && <div className="rounded-t-[3px] bg-danger/70" style={{ height: `${(r.errors / r.requests) * 100}%` }} />}
              </div>
            </div>
          ))}
        </div>
        <svg viewBox={`0 0 ${W} ${H}`} preserveAspectRatio="none" className="pointer-events-none absolute inset-0 h-full w-full overflow-visible">
          <polyline points={line((r) => r.p95Ms)} fill="none" stroke="var(--color-spark)" strokeWidth="2" vectorEffect="non-scaling-stroke" />
          <polyline
            points={line((r) => r.movingAvgMs)}
            fill="none"
            stroke="#64748b"
            strokeWidth="1.5"
            strokeDasharray="4 3"
            vectorEffect="non-scaling-stroke"
          />
        </svg>
        {h && hover != null && (
          <div
            className="pointer-events-none absolute top-0 z-10 w-44 -translate-x-1/2 rounded-control border border-line bg-surface px-3 py-2 text-xs shadow-pop"
            style={{ left: `${Math.min(85, Math.max(15, x(hover)))}%` }}
          >
            <div className="mb-1 font-medium">{dateTime(h.bucket)}</div>
            <div className="flex justify-between">
              <span className="text-muted">Requests</span>
              <span className="tabular-nums">{num(h.requests)}</span>
            </div>
            <div className="flex justify-between">
              <span className="text-muted">Errors</span>
              <span className="tabular-nums">{num(h.errors)}</span>
            </div>
            <div className="flex justify-between">
              <span className="text-muted">Avg / p95</span>
              <span className="tabular-nums">
                {ms(h.avgMs)} / {ms(h.p95Ms)}
              </span>
            </div>
            <div className="flex justify-between">
              <span className="text-muted">Moving avg</span>
              <span className="tabular-nums">{ms(h.movingAvgMs)}</span>
            </div>
          </div>
        )}
      </div>
      <div className="mt-1 flex justify-between text-[11px] text-muted tabular-nums">
        <span>{rows[0] && clock(rows[0].bucket)}</span>
        <span className="flex items-center gap-3">
          <span className="flex items-center gap-1">
            <span className="size-2 rounded-sm bg-brand-200" /> requests
          </span>
          <span className="flex items-center gap-1">
            <span className="size-2 rounded-sm bg-danger/70" /> errors
          </span>
          <span className="flex items-center gap-1">
            <span className="h-0.5 w-3 bg-spark" /> p95
          </span>
          <span className="flex items-center gap-1">
            <span className="w-3 border-t-2 border-dashed border-slate-500" /> moving avg
          </span>
          <span>
            · {rows.length} × {minutes} min
          </span>
        </span>
        <span>{rows.length > 0 && clock(rows[rows.length - 1].bucket)}</span>
      </div>
    </SparkCard>
  )
}

const statusTone = (status: number): Tone => (status >= 500 ? 'danger' : status >= 400 ? 'warning' : 'success')
const KIND_LABEL: Record<SparkKindRow['kind'], string> = { read: 'Reads', write: 'Writes', auth: 'Logins' }
const KIND_METHODS: Record<SparkKindRow['kind'], string> = { read: 'GET', write: 'POST PUT PATCH DELETE', auth: '/auth' }
const KIND_ORDER: Record<SparkKindRow['kind'], number> = { read: 0, write: 1, auth: 2 }

/** Reads vs writes vs logins as columns of the same numbers. */
function ReadsWritesCard({ section }: { section: { code: string; ms: number; rows: SparkKindRow[] } }) {
  const total = section.rows.reduce((sum, r) => sum + r.requests, 0) || 1
  const kinds = [...section.rows].sort((a, b) => KIND_ORDER[a.kind] - KIND_ORDER[b.kind])
  const metrics: Array<[string, (r: SparkKindRow) => ReactNode]> = [
    [
      'Requests',
      (r) => (
        <>
          {num(r.requests)} <span className="text-xs text-muted">{Math.round((r.requests / total) * 100)}%</span>
        </>
      ),
    ],
    ['Endpoints', (r) => num(r.endpoints)],
    ['Avg / p95', (r) => `${ms(r.avgMs)} / ${ms(r.p95Ms)}`],
    ['Errors', (r) => <span className={cx(r.errorRate > 0 && 'text-danger')}>{pct(r.errorRate)}</span>],
    ['DB calls / request', (r) => r.avgDbCalls.toFixed(1)],
    ['Databases / request', (r) => r.avgStores.toFixed(2)],
    ['Touch 2+ databases', (r) => pct(r.multiStoreShare)],
    ['Time in DBs', (r) => pct(r.dbShare)],
  ]
  return (
    <SparkCard
      title="Reads vs writes"
      code={section.code}
      ranMs={section.ms}
      hint="Requests split by kind: reads (GET), writes (the admin API) and logins (/api/auth). An admin write goes to MongoDB first and then to Neo4j, so a committed write touches two databases where most reads touch one."
    >
      {kinds.length === 0 ? (
        <p className="text-sm text-muted">No requests.</p>
      ) : (
        <table className="w-full text-sm">
          <thead>
            <tr className="text-left text-xs text-muted">
              <th className="pb-2 font-medium" />
              {kinds.map((r) => (
                <th key={r.kind} className="pb-2 pl-4 text-right align-bottom font-medium">
                  <div className="text-ink">{KIND_LABEL[r.kind]}</div>
                  <div className="font-mono text-[10.5px] leading-tight font-normal">{KIND_METHODS[r.kind]}</div>
                </th>
              ))}
            </tr>
          </thead>
          <tbody>
            {metrics.map(([label, cell]) => (
              <tr key={label} className="border-t border-line">
                <td className="py-2 text-muted">{label}</td>
                {kinds.map((r) => (
                  <td key={r.kind} className="py-2 pl-4 text-right whitespace-nowrap tabular-nums">
                    {cell(r)}
                  </td>
                ))}
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </SparkCard>
  )
}

/** Requests per HTTP status code, as bars. */
function StatusCard({ section }: { section: { code: string; ms: number; rows: SparkStatusRow[] } }) {
  const max = Math.max(1, ...section.rows.map((r) => r.requests))
  const total = section.rows.reduce((sum, r) => sum + r.requests, 0) || 1
  const BAR: Record<Tone, string> = { success: 'bg-success', warning: 'bg-warning', danger: 'bg-danger', brand: 'bg-brand-500', neutral: 'bg-slate-400' }
  return (
    <SparkCard
      title="Status codes"
      code={section.code}
      ranMs={section.ms}
      hint="Every logged request by HTTP status. 4xx are rejected requests (validation, not found, conflict); 5xx are server errors, including 503 when a write was rolled back."
    >
      <ul className="flex flex-col gap-2.5">
        {section.rows.map((r) => (
          <li key={r.status} className="flex items-center gap-3 text-sm">
            <Badge tone={statusTone(r.status)} className="w-12 justify-center tabular-nums">
              {r.status}
            </Badge>
            <div className="min-w-0 flex-1">
              <Bar value={r.requests / max} className={BAR[statusTone(r.status)]} />
            </div>
            <span className="w-10 shrink-0 text-right tabular-nums">{num(r.requests)}</span>
            <span className="w-12 shrink-0 text-right text-xs text-muted tabular-nums">{Math.round((r.requests / total) * 100)}%</span>
            <span className="w-20 shrink-0 text-right text-xs whitespace-nowrap text-muted tabular-nums">
              {r.endpoints} endpoint{r.endpoints === 1 ? '' : 's'}
            </span>
          </li>
        ))}
      </ul>
    </SparkCard>
  )
}

/** Admin writes and how the MongoDB -> Neo4j saga ended for each. */
function WriteSagaCard({ section }: { section: { code: string; ms: number; rows: SparkSagaRow[] } }) {
  const sum = (pick: (r: SparkSagaRow) => number) => section.rows.reduce((t, r) => t + pick(r), 0)
  const rolledBack = sum((r) => r.rolledBack)
  const inconsistent = sum((r) => r.inconsistent)
  const otherFailures = sum((r) => r.failed)
  const count = (n: number, tone: string) => <span className={cx('tabular-nums', n > 0 ? tone : 'text-muted')}>{num(n)}</span>
  const columns: Column<SparkSagaRow>[] = [
    { header: 'Method', cell: (r) => <span className="font-mono text-xs font-semibold text-slate-600">{r.method}</span> },
    { header: 'Endpoint', className: 'w-full', cell: (r) => route(r.route) },
    { header: 'Requests', align: 'right', cell: (r) => num(r.requests) },
    { header: 'Committed', align: 'right', cell: (r) => count(r.committed, 'text-success') },
    { header: 'Rejected', align: 'right', cell: (r) => count(r.rejected, 'text-warning') },
    { header: 'Rolled back', align: 'right', className: 'whitespace-nowrap', cell: (r) => count(r.rolledBack, 'text-spark font-semibold') },
    { header: 'Inconsistent', align: 'right', cell: (r) => count(r.inconsistent, 'text-danger font-semibold') },
    ...(otherFailures > 0
      ? [{ header: 'Other 5xx', align: 'right', className: 'whitespace-nowrap', cell: (r) => count(r.failed, 'text-danger') } satisfies Column<SparkSagaRow>]
      : []),
    { header: 'DBs', align: 'right', cell: (r) => r.avgStores.toFixed(1) },
    { header: 'Avg', align: 'right', className: 'whitespace-nowrap', cell: (r) => ms(r.avgMs) },
  ]
  return (
    <SparkCard
      title="Admin writes across MongoDB and Neo4j"
      code={section.code}
      ranMs={section.ms}
      flush
      hint={
        <>
          Each admin write saves to MongoDB first and then to Neo4j. If the Neo4j step fails, the MongoDB change is undone (spans named{' '}
          <code>compensate:…</code>) and the API answers 503: <b>rolled back</b>. If the undo fails too, the stores disagree and the API answers
          500: <b>inconsistent</b>. Rejected = a 4xx before anything was written. DBs = databases touched per request.
        </>
      }
      right={
        section.rows.length > 0 && (
          <span className="flex items-center gap-1.5 whitespace-nowrap">
            {rolledBack > 0 && <Badge tone="warning">{rolledBack} rolled back</Badge>}
            {inconsistent > 0 ? <Badge tone="danger">{inconsistent} inconsistent</Badge> : <Badge tone="success">stores consistent</Badge>}
          </span>
        )
      }
    >
      {section.rows.length === 0 ? (
        <p className="px-4 py-3 text-sm text-muted">No admin writes in the logs yet. Log in on /scalar and call one of the /api/admin/students endpoints.</p>
      ) : (
        <DataTable columns={columns} rows={section.rows} rowKey={(r) => `${r.method} ${r.route}`} />
      )}
    </SparkCard>
  )
}

/** 4xx/5xx per endpoint and status, with the last exception type. */
function ErrorsCard({ section }: { section: { code: string; ms: number; rows: SparkErrorRow[] } }) {
  const { rows, sort, setSort } = useSorted(section.rows, { key: 'requests', dir: 'desc' })
  const columns: Column<SparkErrorRow>[] = [
    { header: 'Status', sortKey: 'status', cell: (r) => <Badge tone={statusTone(r.status)}>{r.status}</Badge> },
    { header: 'Method', cell: (r) => <span className="font-mono text-xs font-semibold text-slate-600">{r.method}</span> },
    { header: 'Endpoint', sortKey: 'route', className: 'w-full', cell: (r) => <span className={cx(r.route === '/**' && 'text-muted')}>{route(r.route)}</span> },
    {
      header: 'Last exception',
      className: 'max-w-[260px] overflow-clip text-ellipsis whitespace-nowrap',
      cell: (r) =>
        r.lastErrorType ? (
          <span className="font-mono text-xs" title={r.lastErrorType}>
            {r.lastErrorType.split('.').pop()}
          </span>
        ) : (
          <span className="text-xs text-muted">-</span>
        ),
    },
    { header: 'Requests', sortKey: 'requests', align: 'right', cell: (r) => num(r.requests) },
    { header: 'Avg', sortKey: 'avgMs', align: 'right', className: 'whitespace-nowrap', cell: (r) => ms(r.avgMs) },
    { header: 'Last seen', sortKey: 'lastSeen', align: 'right', className: 'whitespace-nowrap', cell: (r) => dateTime(r.lastSeen) },
  ]
  return (
    <SparkCard
      title="Errors by endpoint"
      code={section.code}
      ranMs={section.ms}
      flush
      hint="Requests answered with 4xx or 5xx, grouped by status and endpoint. The exception is the one logged for the newest request of the group (max_by in Spark SQL). The /diagnostics endpoints produce a 400 and a 500 on purpose."
      right={section.rows.length === 0 ? <Badge tone="success">no errors</Badge> : undefined}
    >
      {section.rows.length === 0 ? (
        <p className="px-4 py-3 text-sm text-muted">Every logged request succeeded.</p>
      ) : (
        <DataTable columns={columns} rows={rows} rowKey={(r) => `${r.status} ${r.method} ${r.route}`} sort={sort} onSortChange={setSort} />
      )}
    </SparkCard>
  )
}

function EndpointsCard({ section }: { section: { code: string; ms: number; rows: SparkEndpointRow[] } }) {
  const { rows, sort, setSort } = useSorted(section.rows, { key: 'requests', dir: 'desc' })
  const columns: Column<SparkEndpointRow>[] = [
    { header: 'Method', cell: (r) => <span className="font-mono text-xs font-semibold text-slate-600">{r.method}</span> },
    { header: 'Endpoint', sortKey: 'route', className: 'w-full', cell: (r) => <span className={cx(r.route === '/**' && 'text-muted')}>{route(r.route)}</span> },
    { header: 'Requests', sortKey: 'requests', align: 'right', cell: (r) => num(r.requests) },
    { header: 'Avg', sortKey: 'avgMs', align: 'right', className: 'whitespace-nowrap', cell: (r) => ms(r.avgMs) },
    { header: 'p95', sortKey: 'p95Ms', align: 'right', className: 'whitespace-nowrap', cell: (r) => ms(r.p95Ms) },
    { header: 'Max', sortKey: 'maxMs', align: 'right', className: 'whitespace-nowrap', cell: (r) => ms(r.maxMs) },
    {
      header: 'Errors',
      sortKey: 'errorRate',
      align: 'right',
      className: 'whitespace-nowrap',
      cell: (r) => <span className={cx('tabular-nums', r.errorRate > 0 && 'text-danger')}>{pct(r.errorRate)}</span>,
    },
    { header: 'DB/req', sortKey: 'avgDbCalls', align: 'right', cell: (r) => r.avgDbCalls.toFixed(1) },
    {
      header: 'Time in DBs',
      sortKey: 'dbShare',
      className: 'w-36 whitespace-nowrap',
      cell: (r) => (
        <div className="flex items-center gap-2">
          <Bar value={r.dbShare} />
          <span className="w-10 shrink-0 text-right text-xs text-muted tabular-nums">{Math.round(r.dbShare * 100)}%</span>
        </div>
      ),
    },
  ]
  return (
    <SparkCard
      title="Endpoints"
      code={section.code}
      ranMs={section.ms}
      flush
      hint="Requests grouped by route template. Time in DBs = sum of the DB call durations divided by the request duration: low means the time goes into the backend itself."
    >
      <DataTable columns={columns} rows={rows} rowKey={(r) => `${r.method} ${r.route}`} sort={sort} onSortChange={setSort} empty="No requests" />
    </SparkCard>
  )
}

function QueriesCard({ section, openHash }: { section: { code: string; ms: number; rows: SparkQueryRow[] }; openHash: string | null }) {
  const { rows, sort, setSort } = useSorted(section.rows, { key: 'totalMs', dir: 'desc' })
  const maxTotal = Math.max(1, ...section.rows.map((r) => r.totalMs))
  const columns: Column<SparkQueryRow>[] = [
    { header: 'DB', cell: (r) => <DbBadge db={r.db} /> },
    {
      header: 'Query shape',
      className: 'max-w-0 w-full overflow-clip text-ellipsis whitespace-nowrap',
      cell: (r) => (
        <span className="font-mono text-xs" title={r.query ?? undefined}>
          {oneLine(r.query)}
        </span>
      ),
    },
    { header: 'Calls', sortKey: 'calls', align: 'right', cell: (r) => num(r.calls) },
    { header: 'Avg', sortKey: 'avgMs', align: 'right', className: 'whitespace-nowrap', cell: (r) => ms(r.avgMs) },
    { header: 'p95', sortKey: 'p95Ms', align: 'right', className: 'whitespace-nowrap', cell: (r) => ms(r.p95Ms) },
    {
      header: 'Total',
      sortKey: 'totalMs',
      className: 'w-40',
      cell: (r) => (
        <div className="flex items-center gap-2">
          <Bar value={r.totalMs / maxTotal} className={DB_BAR[r.db]} />
          <span className="w-16 shrink-0 text-right text-xs tabular-nums">{ms(r.totalMs)}</span>
        </div>
      ),
    },
  ]
  return (
    <SparkCard
      title="Most expensive query shapes"
      code={section.code}
      ranMs={section.ms}
      flush
      hint="DB calls grouped by query hash (the same query text with different parameters counts as one shape), ranked by the total time spent in them. Click a row for the full query."
    >
      <DataTable
        columns={columns}
        rows={rows}
        rowKey={(r) => r.queryHash}
        selectedKey={openHash}
        onRowClick={(r) => navigate(withQueryParam('open', r.queryHash))}
        sort={sort}
        onSortChange={setSort}
        empty="No DB calls"
      />
    </SparkCard>
  )
}

function RepeatedCard({ section }: { section: { code: string; ms: number; rows: SparkRepeatedRow[] } }) {
  const columns: Column<SparkRepeatedRow>[] = [
    { header: 'Endpoint', className: 'w-full', cell: (r) => route(r.route) },
    { header: 'DB', cell: (r) => <DbBadge db={r.db} /> },
    { header: 'Operation', cell: (r) => r.operation },
    { header: 'Requests', align: 'right', cell: (r) => num(r.requests) },
    { header: 'Runs / request', align: 'right', className: 'whitespace-nowrap', cell: (r) => `${r.avgRuns.toFixed(1)} (max ${r.maxRuns})` },
    { header: 'Time / request', align: 'right', className: 'whitespace-nowrap', cell: (r) => ms(r.avgMs) },
  ]
  return (
    <SparkCard
      title="Repeated queries inside one request (N+1)"
      code={section.code}
      ranMs={section.ms}
      flush
      hint="The same query shape run more than once inside one request, usually a loop that could be one query. This needs a GROUP BY over (request, query) and then over the result, which Spark SQL does in one statement."
      right={section.rows.length === 0 ? <Badge tone="success">none found</Badge> : <Badge tone="warning">{section.rows.length} found</Badge>}
    >
      {section.rows.length === 0 ? (
        <p className="px-4 py-3 text-sm text-muted">Every request runs each query shape at most once. No N+1 pattern in the logs.</p>
      ) : (
        <DataTable columns={columns} rows={section.rows} rowKey={(r) => `${r.route} ${r.queryHash}`} />
      )}
    </SparkCard>
  )
}

function RddCard({ data }: { data: SparkRddVsDataFrame }) {
  const faster = data.rdd.ms < data.dataframe.ms ? 'RDD' : 'DataFrame'
  return (
    <SparkCard
      title="RDD vs DataFrame"
      hint="The same per-database aggregation written twice: with the RDD API (functional, like LINQ-to-Objects over partitions) and with DataFrames (declarative, optimised by Catalyst, like an EF IQueryable)."
      right={data.same ? <Badge tone="success">same result</Badge> : <Badge tone="danger">results differ</Badge>}
    >
      <div className="flex flex-col gap-3">
        {(
          [
            ['RDD', data.rdd],
            ['DataFrame', data.dataframe],
          ] as const
        ).map(([label, part]) => (
          <div key={label} className="overflow-hidden rounded-control border border-line">
            <div className="flex items-center gap-2 border-b border-line bg-slate-50 px-3 py-1.5 text-sm">
              <span className="font-medium">{label}</span>
              {faster === label && <Badge tone="brand">faster</Badge>}
              <span className="ml-auto text-xs font-medium tabular-nums">{ms(part.ms)}</span>
            </div>
            <pre className="overflow-auto bg-code-bg px-3 py-2 font-mono text-[11.5px] whitespace-pre text-code-ink">{part.code}</pre>
          </div>
        ))}
        <ul className="flex flex-wrap gap-2 text-xs">
          {data.rows.map((r) => (
            <li key={r.db} className="flex items-center gap-1.5 whitespace-nowrap">
              <DbBadge db={r.db} />
              <span className="tabular-nums">
                {num(r.calls)} calls · {ms(r.avgMs)} avg
              </span>
            </li>
          ))}
        </ul>
      </div>
    </SparkCard>
  )
}

function FormatsCard({ data }: { data: SparkFormats }) {
  const maxBytes = Math.max(1, ...data.rows.map((r) => r.bytes))
  const json = data.rows.find((r) => r.format === 'json')
  const parquet = data.rows.find((r) => r.format === 'parquet')
  return (
    <SparkCard
      title="JSON vs Parquet"
      code={data.code}
      hint="The request table written to disk in both formats, then read back and aggregated (average duration per route). Parquet stores columns compressed, like a columnstore index, so it is smaller and a query reads only the columns it needs."
      right={json && parquet && <Badge tone="brand">Parquet {(json.bytes / Math.max(1, parquet.bytes)).toFixed(1)}× smaller</Badge>}
    >
      <table className="w-full text-sm">
        <thead>
          <tr className="text-left text-xs text-muted">
            <th className="pb-2 font-medium">Format</th>
            <th className="pb-2 font-medium">Size on disk</th>
            <th className="pb-2 text-right font-medium">Write</th>
            <th className="pb-2 text-right font-medium">Read + aggregate</th>
          </tr>
        </thead>
        <tbody>
          {data.rows.map((r) => (
            <tr key={r.format} className="border-t border-line">
              <td className="py-2.5 font-mono text-xs font-semibold uppercase">{r.format}</td>
              <td className="py-2.5 pr-4">
                <div className="flex items-center gap-2">
                  <Bar value={r.bytes / maxBytes} className={r.format === 'parquet' ? 'bg-spark' : 'bg-slate-400'} />
                  <span className="w-16 shrink-0 text-right text-xs tabular-nums">{bytes(r.bytes)}</span>
                </div>
              </td>
              <td className="py-2.5 text-right tabular-nums">{ms(r.writeMs)}</td>
              <td className="py-2.5 text-right tabular-nums">{ms(r.readAggMs)}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <p className="mt-3 text-xs text-muted">With a few thousand rows the timings are dominated by Spark's job start-up; the size difference is the stable result.</p>
    </SparkCard>
  )
}

/** One query shape: the full raw query, its numbers and the endpoints that run it. */
function QueryModal({ row, open }: { row: SparkQueryRow | null; open: boolean }) {
  return (
    <Modal
      open={open}
      size="lg"
      onClose={() => navigate(withQueryParam('open', null))}
      title={row ? `${row.operation ?? 'query'} · ${row.calls.toLocaleString('en-US')} calls` : 'Query shape not in this run'}
      subtitle={row ? `query hash ${row.queryHash}${row.language ? ` · ${LANGUAGE[row.language] ?? row.language}` : ''}` : undefined}
      badge={row ? <DbBadge db={row.db} /> : undefined}
    >
      {row && (
        <>
          <Section title="Timing">
            <FactGrid
              items={[
                ['Average', ms(row.avgMs)],
                ['p95', ms(row.p95Ms)],
                ['Slowest', ms(row.maxMs)],
                ['Total', ms(row.totalMs)],
                ['Calls', num(row.calls)],
                ['Rows (avg)', row.avgRows == null ? '-' : row.avgRows.toFixed(1)],
              ]}
            />
          </Section>
          <Section title="Query">
            <pre className="max-h-80 overflow-auto rounded-control bg-code-bg px-3 py-2 font-mono text-xs whitespace-pre-wrap text-code-ink">{row.query}</pre>
          </Section>
          <Section title="Run by">
            <ul className="flex flex-wrap gap-1.5">
              {row.routes.map((r) => (
                <li key={r}>
                  <Badge>{route(r)}</Badge>
                </li>
              ))}
            </ul>
          </Section>
        </>
      )}
    </Modal>
  )
}
