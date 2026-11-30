import { useEffect, useMemo, useState, type ReactNode } from 'react'
import type {
  GraphEdge,
  GraphLabel,
  GraphNode,
  GraphNodeDetails,
  GraphOverview,
  GraphPath,
  GraphRel,
  GraphView,
} from '../api/types'
import { GraphCanvas, edgeKey, edgeText } from '../components/GraphCanvas'
import { GraphLegend } from '../components/GraphLegend'
import { formatEcts, languageLabel, semesterInfo } from '../format'
import { useApi, useDebounced } from '../hooks/useApi'
import { usePersistentState } from '../hooks/usePersistentState'
import { Link, navigate, useLocation, withQueryParam } from '../router'
import { entityPath, type EntityKind } from '../routes'
import {
  Alert,
  Badge,
  Button,
  Card,
  DbBadge,
  EmptyState,
  InfoHint,
  Marquee,
  PageHeader,
  SearchInput,
  Select,
  Spinner,
  cx,
  type Tone,
} from '../ui'

/**
 * Graph: explore the Neo4j graph around one node (the "focus").
 *
 * GET /api/graph/overview                     ->  node count per label, edge count per type, most connected nodes
 * GET /api/graph/neighbourhood?focus=&depth=&labels=&rels=&limit=
 *                                             ->  variable-length path (f)-[:TYPES*1..depth]-(n), then the edges between them
 * GET /api/graph/nodes/{id}                   ->  degree per relationship type (Neo4j) + facts from the record (MongoDB)
 * GET /api/graph/path?from=&to=&rels=         ->  shortestPath between the focus and another node
 * GET /api/graph/search?q=                    ->  find a node by name (focus and path pickers)
 *
 * The focus and the path target are in the URL (?focus=course:35278803&to=prof:...), so Back walks through
 * the nodes you visited and a view can be shared.
 */

const LABELS: GraphLabel[] = ['Course', 'Professor', 'Program', 'Student']
const RELS: GraphRel[] = ['INCLUDES', 'TEACHES', 'REQUIRES', 'ENROLLED_IN', 'TOOK']
const DEFAULT_LABELS: GraphLabel[] = ['Course', 'Professor', 'Program']
const DEFAULT_RELS: GraphRel[] = ['INCLUDES', 'TEACHES', 'REQUIRES']
const START_NAME = 'Data Design'

const relHints: Record<GraphRel, string> = {
  INCLUDES: 'Program → Course, compulsory (red) or elective (azure), with the study year',
  TEACHES: 'Professor → Course, as director (solid) or assistant (dashed)',
  REQUIRES: 'Course → Course it builds on (prerequisite)',
  ENROLLED_IN: 'Student → Program',
  TOOK: 'Student → Course, passed (green) or failed (red), with the grade',
}

const labelTone: Record<GraphLabel, Tone> = {
  Course: 'neutral',
  Professor: 'neutral',
  Program: 'brand',
  Student: 'neutral',
}
const pageOf: Partial<Record<GraphLabel, EntityKind>> = {
  Course: 'courses',
  Professor: 'professors',
  Program: 'programs',
}

/** Link to the entity's own page (students have none). */
export function graphNodePath(n: Pick<GraphNode, 'id' | 'label'>) {
  const kind = pageOf[n.label]
  return kind ? entityPath(kind, n.id) : null
}

const graphPath = (focus: string, to?: string | null) =>
  `/graph?focus=${encodeURIComponent(focus)}${to ? `&to=${encodeURIComponent(to)}` : ''}`

export function GraphPage() {
  const { query } = useLocation()
  const focus = query.get('focus')
  const to = query.get('to')

  const [labels, setLabels] = usePersistentState<GraphLabel[]>('graph.labels', DEFAULT_LABELS)
  const [rels, setRels] = usePersistentState<GraphRel[]>('graph.rels', DEFAULT_RELS)
  const [depth, setDepth] = usePersistentState('graph.depth', 2)
  const [limit, setLimit] = usePersistentState('graph.limit', 150)
  const [selected, setSelected] = useState<string | null>(focus)
  useEffect(() => setSelected(focus), [focus])

  const overview = useApi<GraphOverview>('/api/graph/overview')

  // No focus yet: start from this course (Data Design & Modeling), else from the most connected course.
  const start = useApi<GraphNode[]>(
    focus ? null : `/api/graph/search?q=${encodeURIComponent(START_NAME)}&labels=Course`,
  )
  useEffect(() => {
    if (focus || !overview.data || !start.data) return
    const first = start.data[0] ?? overview.data.hubs.find((h) => h.label === 'Course') ?? overview.data.hubs[0]
    if (first) navigate(graphPath(first.id), { replace: true })
  }, [focus, overview.data, start.data])

  const params = `labels=${labels.join(',')}&rels=${rels.join(',')}`
  const view = useApi<GraphView>(
    focus
      ? `/api/graph/neighbourhood?focus=${encodeURIComponent(focus)}&depth=${depth}&limit=${limit}&${params}`
      : null,
  )
  const path = useApi<GraphPath>(
    focus && to
      ? `/api/graph/path?from=${encodeURIComponent(focus)}&to=${encodeURIComponent(to)}&rels=${rels.join(',')}`
      : null,
  )
  const details = useApi<GraphNodeDetails>(selected ? `/api/graph/nodes/${encodeURIComponent(selected)}` : null)

  // What the canvas draws: the neighbourhood, plus the path (its nodes may be further away than the depth).
  const { nodes, edges } = useMemo(() => {
    const v = view.data
    if (!v) return { nodes: [] as GraphNode[], edges: [] as GraphEdge[] }
    const byId = new Map<string, GraphNode>([[v.focus.id, v.focus], ...v.nodes.map((n) => [n.id, n] as const)])
    const es = new Map(v.edges.map((e) => [edgeKey(e), e]))
    path.data?.nodes.forEach((n, i) => byId.has(n.id) || byId.set(n.id, { ...n, hops: i }))
    path.data?.edges.forEach((e) => es.set(edgeKey(e), e))
    return { nodes: [...byId.values()], edges: [...es.values()] }
  }, [view.data, path.data])

  const pathNodeIds = useMemo(() => new Set(path.data?.nodes.map((n) => n.id) ?? []), [path.data])
  const pathEdgeKeys = useMemo(() => new Set(path.data?.edges.map(edgeKey) ?? []), [path.data])

  const toggle = <T,>(list: T[], item: T, set: (v: T[]) => void) =>
    list.includes(item) ? list.length > 1 && set(list.filter((x) => x !== item)) : set([...list, item])
  const count = (kind: 'labels' | 'relationships', name: string) =>
    overview.data?.[kind].find((c) => c.name === name)?.count

  return (
    <div className="space-y-4">
      <PageHeader
        title="Graph"
        meta={
          <>
            <DbBadge db="neo4j" />
            {view.data && (
              <span className="tabular-nums">
                {nodes.length} nodes · {edges.length} relationships
              </span>
            )}
            <InfoHint title="How to use the graph">
              Click a node to see its details on the right, double-click it to make it the new focus. Drag nodes to move
              them, drag the background to pan, scroll to zoom. Hover a node to highlight its neighbours, hover a line
              to see its properties. Pick a second node under "Path to" to see the shortest path.
            </InfoHint>
          </>
        }
      />

      {/* Fixed height on wide screens: the graph and the right column are exactly as tall as the window allows, and the cards scroll inside instead of growing. */}
      <div className="grid gap-4 xl:h-[max(640px,calc(100vh-96px))] xl:grid-cols-[minmax(0,1fr)_300px] xl:grid-rows-[minmax(0,1fr)]">
        <div className="relative h-[600px] overflow-hidden rounded-card border border-line bg-[#fafbfc] shadow-card xl:h-full">
          <div className="absolute inset-0">
            {view.error && !view.loading ? (
              <div className="p-4">
                <Alert tone="danger">{view.error}</Alert>
              </div>
            ) : !view.data ? (
              <div className="grid h-full place-items-center text-sm text-muted">
                <span className="flex items-center gap-2">
                  <Spinner /> Loading the graph…
                </span>
              </div>
            ) : (
              <GraphCanvas
                nodes={nodes}
                edges={edges}
                focusId={view.data.focus.id}
                selectedId={selected}
                pathNodeIds={pathNodeIds}
                pathEdgeKeys={pathEdgeKeys}
                onSelect={setSelected}
                onFocus={(id) => navigate(graphPath(id, to === id ? null : to))}
                overlay={
                  <GraphLegend
                    labels={labels}
                    rels={rels}
                    allLabels={LABELS}
                    allRels={RELS}
                    onToggleLabel={(l) => toggle(labels, l, setLabels)}
                    onToggleRel={(r) => toggle(rels, r, setRels)}
                    count={count}
                    relHints={relHints}
                  />
                }
              />
            )}
            {view.loading && view.data && (
              <span className="absolute top-3 right-3 flex items-center gap-2 rounded-full bg-surface px-3 py-1 text-xs text-muted shadow-card">
                <Spinner /> Updating
              </span>
            )}
            {view.data?.truncated && (
              <span className="absolute top-3 left-3 flex items-center gap-1.5 rounded-full bg-warning-soft px-3 py-1 text-xs font-medium text-warning">
                Showing the {limit} closest nodes
                <InfoHint title="Limit reached">
                  There are more nodes within {depth} hops. Raise the limit, lower the depth or switch some node and
                  relationship types off.
                </InfoHint>
              </span>
            )}
          </div>
        </div>

        <div className="flex min-h-0 flex-col gap-4">
          <Card className="shrink-0 space-y-3">
            <CardTitle hint="The node the graph is drawn around. Every node within the chosen number of hops is shown, closest first, up to the limit.">
              Focus
            </CardTitle>
            <NodePicker
              placeholder={view.data?.focus.name ?? 'Search a course, professor…'}
              onPick={(n) => navigate(graphPath(n.id, to))}
            />
            <div className="grid grid-cols-2 gap-2">
              <Select
                label="Depth"
                value={String(depth)}
                options={[1, 2, 3].map((d) => ({ value: String(d), label: String(d) }))}
                onChange={(v) => setDepth(Number(v))}
              />
              <Select
                label="Limit"
                value={String(limit)}
                options={[50, 100, 150, 300, 500].map((d) => ({ value: String(d), label: String(d) }))}
                onChange={(v) => setLimit(Number(v))}
              />
            </div>
          </Card>

          <Card className="shrink-0 space-y-3">
            <CardTitle hint="The shortest chain of relationships between the focus and another node (Neo4j shortestPath), over the relationship types switched on above.">
              Path to
            </CardTitle>
            <NodePicker placeholder="Search the other end…" onPick={(n) => navigate(graphPath(focus ?? n.id, n.id))} />
            {to && (
              <PathResult
                path={path.data}
                loading={path.loading}
                error={path.error}
                onClear={() => navigate(withQueryParam('to', null))}
              />
            )}
          </Card>

          <SelectedNode
            details={details.data}
            loading={details.loading}
            focus={focus}
            onFocus={(id) => navigate(graphPath(id, to === id ? null : to))}
          />
          <MostConnected overview={overview.data} focus={focus} to={to} />
        </div>
      </div>
    </div>
  )
}

// ---------- Side panel parts ----------

function CardTitle({ children, hint }: { children: ReactNode; hint?: string }) {
  return (
    <div className="flex items-center gap-1.5">
      <h2 className="text-sm font-semibold">{children}</h2>
      {hint && <InfoHint>{hint}</InfoHint>}
      <DbBadge db="neo4j" className="ml-auto" />
    </div>
  )
}

/** Search box with a dropdown of matching nodes (GET /api/graph/search). */
function NodePicker({ placeholder, onPick }: { placeholder: string; onPick: (n: GraphNode) => void }) {
  const [text, setText] = useState('')
  const q = useDebounced(text.trim(), 250)
  const results = useApi<GraphNode[]>(q ? `/api/graph/search?q=${encodeURIComponent(q)}` : null)
  const open = text.trim() !== '' && results.data != null
  return (
    <div className="relative">
      <SearchInput value={text} onChange={setText} placeholder={placeholder} className="max-w-none" />
      {open && (
        <ul className="absolute z-30 mt-1 max-h-72 w-full overflow-y-auto rounded-control border border-line bg-surface py-1 shadow-pop">
          {results.data!.length === 0 && <li className="px-3 py-2 text-sm text-muted">No match</li>}
          {results.data!.map((n) => (
            <li key={n.id}>
              <button
                type="button"
                onClick={() => {
                  onPick(n)
                  setText('')
                }}
                className="flex w-full items-center gap-2 px-3 py-1.5 text-left text-sm hover:bg-brand-50"
              >
                <span className="min-w-0 flex-1 truncate">{n.name}</span>
                <Badge tone={labelTone[n.label]}>{n.label}</Badge>
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}

function PathResult({
  path,
  loading,
  error,
  onClear,
}: {
  path: GraphPath | null
  loading: boolean
  error: string | null
  onClear: () => void
}) {
  if (loading) {
    return (
      <div className="flex items-center gap-2 text-sm text-muted">
        <Spinner /> Searching…
      </div>
    )
  }
  return (
    <div className="space-y-2">
      <div className="flex items-center justify-between text-sm">
        <span className="font-medium">
          {error ? 'No path' : path ? `${path.edges.length} ${path.edges.length === 1 ? 'hop' : 'hops'}` : ''}
        </span>
        <Button variant="ghost" size="sm" onClick={onClear}>
          Clear
        </Button>
      </div>
      {error && (
        <p className="text-xs text-muted">No connection over the selected relationship types. Try switching more on.</p>
      )}
      {path && !error && (
        <ol className="max-h-40 space-y-1 overflow-y-auto text-sm">
          {path.nodes.map((n, i) => (
            <li key={n.id}>
              <NodeLink node={n} />
              {i < path.edges.length && (
                <div
                  className="my-0.5 pl-3 text-[10px] tracking-wide text-muted uppercase"
                  title={edgeText(path.edges[i])}
                >
                  {path.edges[i].from === n.id ? '↓' : '↑'} {path.edges[i].type}
                </div>
              )}
            </li>
          ))}
        </ol>
      )}
    </div>
  )
}

function NodeLink({ node }: { node: Pick<GraphNode, 'id' | 'name' | 'label'> }) {
  const href = graphNodePath(node)
  return href ? (
    <Link to={href} className="text-brand-700 hover:underline">
      {node.name}
    </Link>
  ) : (
    <span>{node.name}</span>
  )
}

/** Facts from the MongoDB record, formatted like on the entity pages. */
function factLabel(key: string, value: string | number): [string, ReactNode] {
  switch (key) {
    case 'semester': {
      const s = semesterInfo(String(value))
      return ['Semester', <span title={s.hint}>{`${s.emoji} ${s.label}`}</span>]
    }
    case 'language':
      return ['Language', languageLabel(String(value))]
    case 'ects':
      return ['ECTS', formatEcts(Number(value))]
    case 'semesters':
      return ['Duration', `${value} semesters`]
    case 'level':
      return ['Level', String(value)[0].toUpperCase() + String(value).slice(1)]
    case 'position':
      return ['Position', String(value)]
    case 'courses':
      return ['Courses taught', String(value)]
    default:
      return [key, String(value)]
  }
}

function SelectedNode({
  details,
  loading,
  focus,
  onFocus,
}: {
  details: GraphNodeDetails | null
  loading: boolean
  focus: string | null
  onFocus: (id: string) => void
}) {
  if (!details) {
    return (
      <Card className="h-[300px] shrink-0">
        {loading ? (
          <span className="flex items-center gap-2 text-sm text-muted">
            <Spinner /> Loading…
          </span>
        ) : (
          <EmptyState title="No node selected">Click a node in the graph.</EmptyState>
        )}
      </Card>
    )
  }
  const n = details.node
  const href = graphNodePath(n)
  return (
    <Card className="flex h-[300px] shrink-0 flex-col gap-3">
      <div className="flex items-center gap-1.5">
        <h2 className="text-sm font-semibold">Selected</h2>
        <InfoHint>
          The degree (relationships per type, in and out) comes from Neo4j. Neo4j nodes only hold an id and a name, so
          the other facts are read from the MongoDB record with the same id.
        </InfoHint>
        <span className="ml-auto flex gap-1">
          <DbBadge db="neo4j" />
          {details.facts.length > 0 && <DbBadge db="mongodb" />}
        </span>
      </div>
      <div className="min-w-0">
        <Badge tone={labelTone[n.label]}>{n.label}</Badge>
        <Marquee key={n.id} className="mt-1.5 font-semibold">
          {n.name}
        </Marquee>
      </div>
      {/* Facts and degree take the space that is left and scroll if a node has many. */}
      <div className="min-h-0 flex-1 space-y-3 overflow-y-auto">
        {details.facts.length > 0 && (
          <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-1 text-sm">
            {details.facts.map((f) => {
              const [label, value] = factLabel(f.key, f.value)
              return (
                <div key={f.key} className="contents">
                  <dt className="text-muted">{label}</dt>
                  <dd className="text-right">{value}</dd>
                </div>
              )
            })}
          </dl>
        )}
        {details.degree.length > 0 && (
          <div className="flex flex-wrap gap-1.5">
            {details.degree.map((d) => (
              <span
                key={d.type + d.direction}
                className="rounded-md bg-slate-100 px-1.5 py-0.5 font-mono text-[11px] text-slate-700"
                title={
                  d.direction === 'in'
                    ? `${d.count} ${d.type} pointing to this node`
                    : `${d.count} ${d.type} from this node`
                }
              >
                {d.direction === 'in' ? '←' : '→'} {d.type} {d.count}
              </span>
            ))}
          </div>
        )}
      </div>
      <div className="flex shrink-0 flex-wrap gap-2">
        {href && (
          <Link
            to={href}
            className="inline-flex h-8 items-center gap-1.5 rounded-control border border-line px-3 text-xs font-medium hover:border-brand-300 hover:bg-brand-50"
          >
            Open {n.label.toLowerCase()} page →
          </Link>
        )}
        {n.id !== focus && (
          <Button variant="secondary" size="sm" onClick={() => onFocus(n.id)}>
            Focus here
          </Button>
        )}
      </div>
    </Card>
  )
}

/**
 * Start points: the courses, professors and programs with the most curriculum links. The card takes the rest of
 * the column height (the list scrolls inside), so the column ends level with the graph.
 */
function MostConnected({
  overview,
  focus,
  to,
}: {
  overview: GraphOverview | null
  focus: string | null
  to: string | null
}) {
  const hubs = overview?.hubs ?? []
  const max = Math.max(1, ...hubs.map((h) => h.degree))
  return (
    <Card className="flex min-h-[180px] flex-1 flex-col gap-3">
      <CardTitle hint="Nodes with the most INCLUDES, TEACHES and REQUIRES relationships (a COUNT subquery per node). Click one to focus it.">
        Most connected
      </CardTitle>
      <div className="relative min-h-0 flex-1">
        <ol className="absolute inset-0 -mx-2 space-y-0.5 overflow-y-auto">
          {hubs.map((h) => (
            <li key={h.id}>
              <Link
                to={graphPath(h.id, to === h.id ? null : to)}
                title={`${h.label} · ${h.degree} curriculum links`}
                className={cx(
                  'group block rounded-control px-2 py-1.5 transition-colors hover:bg-brand-50',
                  h.id === focus && 'bg-brand-50 text-brand-700',
                )}
              >
                <span className="flex items-center gap-2 text-sm">
                  <Marquee onHover className="flex-1">
                    {h.name}
                  </Marquee>
                  <span className="text-xs text-muted">{h.label}</span>
                  <span className="w-6 text-right text-xs font-medium tabular-nums">{h.degree}</span>
                </span>
                <span className="mt-1 block h-1 rounded-full bg-slate-100">
                  <span
                    className="block h-1 rounded-full bg-brand-400"
                    style={{ width: `${(h.degree / max) * 100}%` }}
                  />
                </span>
              </Link>
            </li>
          ))}
        </ol>
      </div>
    </Card>
  )
}
