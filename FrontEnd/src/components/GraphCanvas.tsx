import { useEffect, useMemo, useRef, useState, type PointerEvent as ReactPointerEvent, type ReactNode } from 'react'
import type { GraphEdge, GraphLabel, GraphNode } from '../api/types'
import { IconButton } from '../ui'

/**
 * Interactive node-link drawing of a Neo4j subgraph, in plain SVG (no graph library).
 *
 * - Layout: a small force simulation (nodes push each other away, edges pull like springs, the focus is pinned
 *   in the middle). It runs once per data change, synchronously, so there is no jitter on screen.
 * - Click a node to select it, double-click to make it the new focus.
 * - Drag a node and its neighbours follow ("magnetic" drag, like the Neo4j Browser or d3-force): while dragging, the
 *   same forces run live, one tick per frame, and cool down after the release. A dropped node stays pinned where it
 *   was put; the focus is pinned in the middle. Pins are cleared when the layout is recomputed.
 * - Drag the background to pan, mouse wheel or the +/- buttons to zoom, the expand button fits the graph.
 */

interface Props {
  nodes: GraphNode[]
  edges: GraphEdge[]
  focusId: string
  selectedId: string | null
  /** Nodes and edges of a shortest path; when set, everything else is faded. */
  pathNodeIds?: Set<string>
  pathEdgeKeys?: Set<string>
  onSelect: (id: string) => void
  onFocus: (id: string) => void
  /** Drawn over the canvas, bottom-left (the legend / filter panel). */
  overlay?: ReactNode
}

type Pos = { x: number; y: number }
type Size = { w: number; h: number }

export const edgeKey = (e: Pick<GraphEdge, 'from' | 'to' | 'type'>) => `${e.from}|${e.type}|${e.to}`

const MAX_CHARS = 30
const shortName = (name: string) => (name.length > MAX_CHARS ? name.slice(0, MAX_CHARS - 1) + '…' : name)

/** Box of a node: students are small dots, everything else a labelled pill or box. */
function sizeOf(n: GraphNode, focusId: string): Size {
  if (n.label === 'Student' && n.id !== focusId) return { w: 12, h: 12 }
  return { w: shortName(n.name).length * 6.6 + 24, h: 26 }
}

// ---------- Layout ----------

/** Positions, velocities and links as flat arrays, shared by the one-off layout and the live drag simulation. */
interface Sim {
  n: number
  ids: string[]
  index: Map<string, number>
  xs: Float64Array
  ys: Float64Array
  vx: Float64Array
  vy: Float64Array
  dx: Float64Array
  dy: Float64Array
  ws: Float64Array
  hs: Float64Array
  links: (readonly [number, number])[]
  /** 1 = the node does not move (focus, the node being dragged, dropped nodes). */
  fixed: Uint8Array
}

function createSim(
  ids: string[],
  edges: GraphEdge[],
  sizes: Map<string, Size>,
  pos: Map<string, Pos>,
  pinned: Set<string>,
): Sim {
  const n = ids.length
  const index = new Map(ids.map((id, i) => [id, i]))
  const sim: Sim = {
    n,
    ids,
    index,
    xs: Float64Array.from(ids, (id) => pos.get(id)?.x ?? 0),
    ys: Float64Array.from(ids, (id) => pos.get(id)?.y ?? 0),
    vx: new Float64Array(n),
    vy: new Float64Array(n),
    dx: new Float64Array(n),
    dy: new Float64Array(n),
    ws: Float64Array.from(ids, (id) => sizes.get(id)?.w ?? 20),
    hs: Float64Array.from(ids, (id) => sizes.get(id)?.h ?? 20),
    links: edges
      .map((e) => [index.get(e.from), index.get(e.to)] as const)
      .filter((l): l is readonly [number, number] => l[0] != null && l[1] != null && l[0] !== l[1]),
    fixed: Uint8Array.from(ids, (id) => (pinned.has(id) ? 1 : 0)),
  }
  return sim
}

/** One round of forces into sim.dx / sim.dy: repulsion + overlap push, springs along edges, weak gravity. */
function forces(sim: Sim) {
  const { n, xs, ys, ws, hs, dx, dy } = sim
  dx.fill(0)
  dy.fill(0)
  // Repulsion between every pair (n is at most a few hundred) plus a push when two boxes overlap.
  for (let i = 0; i < n; i++) {
    for (let j = i + 1; j < n; j++) {
      let ddx = xs[i] - xs[j]
      let ddy = ys[i] - ys[j]
      if (ddx === 0 && ddy === 0) {
        ddx = Math.random() - 0.5
        ddy = Math.random() - 0.5
      }
      const d2 = Math.max(ddx * ddx + ddy * ddy, 25)
      const f = 26000 / d2
      const d = Math.sqrt(d2)
      let fx = (ddx / d) * f
      let fy = (ddy / d) * f
      const ox = (ws[i] + ws[j]) / 2 + 10 - Math.abs(ddx)
      const oy = (hs[i] + hs[j]) / 2 + 10 - Math.abs(ddy)
      if (ox > 0 && oy > 0) {
        if (ox / (ws[i] + ws[j]) < oy / (hs[i] + hs[j])) fx += Math.sign(ddx || 1) * ox * 0.9
        else fy += Math.sign(ddy || 1) * oy * 0.9
      }
      dx[i] += fx
      dy[i] += fy
      dx[j] -= fx
      dy[j] -= fy
    }
  }
  // Springs along edges, a bit longer for wide labels.
  for (const [a, b] of sim.links) {
    const ddx = xs[b] - xs[a]
    const ddy = ys[b] - ys[a]
    const d = Math.sqrt(ddx * ddx + ddy * ddy) || 1
    const rest = 70 + (ws[a] + ws[b]) / 4
    const f = (d - rest) * 0.06
    dx[a] += (ddx / d) * f
    dy[a] += (ddy / d) * f
    dx[b] -= (ddx / d) * f
    dy[b] -= (ddy / d) * f
  }
  // Gravity keeps unconnected parts from drifting away.
  for (let i = 0; i < n; i++) {
    dx[i] -= xs[i] * 0.005
    dy[i] -= ys[i] * 0.007
  }
}

/** Live simulation settings (d3-force style: alpha is the "temperature", velocity decays every tick). */
const LIVE = { dragAlpha: 0.5, decay: 0.03, stopBelow: 0.01, friction: 0.6, maxSpeed: 25 }

/** One animation frame of the live simulation: velocity integration, so motion is smooth and settles. */
function liveTick(sim: Sim, alpha: number) {
  forces(sim)
  const { n, xs, ys, vx, vy, dx, dy, fixed } = sim
  for (let i = 0; i < n; i++) {
    if (fixed[i]) {
      vx[i] = 0
      vy[i] = 0
      continue
    }
    vx[i] = (vx[i] + dx[i] * alpha) * LIVE.friction
    vy[i] = (vy[i] + dy[i] * alpha) * LIVE.friction
    const speed = Math.sqrt(vx[i] * vx[i] + vy[i] * vy[i])
    if (speed > LIVE.maxSpeed) {
      vx[i] *= LIVE.maxSpeed / speed
      vy[i] *= LIVE.maxSpeed / speed
    }
    xs[i] += vx[i]
    ys[i] += vy[i]
  }
}

function layout(
  nodes: GraphNode[],
  edges: GraphEdge[],
  focusId: string,
  sizes: Map<string, Size>,
  prev: Map<string, Pos>,
) {
  const pos = new Map<string, Pos>()
  const ids = nodes.map((n) => n.id)
  const neighbours = new Map<string, string[]>()
  for (const e of edges) {
    neighbours.set(e.from, [...(neighbours.get(e.from) ?? []), e.to])
    neighbours.set(e.to, [...(neighbours.get(e.to) ?? []), e.from])
  }
  // Start: keep known positions; new nodes go on a ring per hop, near an already placed neighbour if there is one.
  const byHop = new Map<number, number>()
  for (const n of [...nodes].sort((a, b) => a.hops - b.hops)) {
    const old = prev.get(n.id)
    if (n.id === focusId) {
      pos.set(n.id, { x: 0, y: 0 })
      continue
    }
    if (old) {
      pos.set(n.id, { ...old })
      continue
    }
    const k = byHop.get(n.hops) ?? 0
    byHop.set(n.hops, k + 1)
    const anchor = (neighbours.get(n.id) ?? []).map((id) => pos.get(id)).find(Boolean)
    const angle = k * 2.399963 // golden angle: spreads points evenly without knowing the count
    const r = anchor ? 90 : 170 * Math.max(1, n.hops)
    const base = anchor ?? { x: 0, y: 0 }
    pos.set(n.id, { x: base.x + Math.cos(angle) * r, y: base.y + Math.sin(angle) * r })
  }

  const sim = createSim(ids, edges, sizes, pos, new Set([focusId]))
  const iterations = sim.n > 250 ? 160 : 300
  for (let it = 0; it < iterations; it++) {
    const alpha = 1 - it / iterations
    forces(sim)
    const maxStep = 4 + 36 * alpha
    for (let i = 0; i < sim.n; i++) {
      if (sim.fixed[i]) continue
      const len = Math.sqrt(sim.dx[i] * sim.dx[i] + sim.dy[i] * sim.dy[i])
      const s = len > maxStep ? maxStep / len : 1
      sim.xs[i] += sim.dx[i] * s
      sim.ys[i] += sim.dy[i] * s
    }
  }
  ids.forEach((id, i) => pos.set(id, { x: sim.xs[i], y: sim.ys[i] }))
  return pos
}

// ---------- Styles ----------

export const C = {
  ink: '#0f172a',
  muted: '#64748b',
  line: '#cbd5e1',
  brand: '#0078d4',
  brandSoft: '#eff6fc',
  brandLine: '#6cb4ee',
  danger: '#be123c',
  success: '#047857',
}

function edgeStyle(e: GraphEdge): { color: string; dash?: string; width: number; opacity?: number } {
  switch (e.type) {
    case 'INCLUDES':
      return e.props.type === 'compulsory' ? { color: C.danger, width: 1.5 } : { color: C.brandLine, width: 1.5 }
    case 'TEACHES':
      return { color: '#94a3b8', width: 1.3, dash: e.props.role === 'assistant' ? '4 3' : undefined }
    case 'REQUIRES':
      return { color: C.ink, width: 1.8 }
    case 'ENROLLED_IN':
      return { color: '#a78bfa', width: 1, dash: '2 3' }
    case 'TOOK':
      return { color: e.props.status === 'failed' ? C.danger : C.success, width: 0.8, opacity: 0.35 }
  }
}

/** Tooltip text of an edge, e.g. "INCLUDES · compulsory · year 1". */
export function edgeText(e: GraphEdge) {
  const p = e.props
  const parts: string[] = [e.type]
  if (p.type) parts.push(String(p.type))
  if (p.studyYear != null) parts.push(`year ${p.studyYear}`)
  if (p.role) parts.push(String(p.role))
  if (p.status) parts.push(String(p.status))
  if (p.grade != null) parts.push(`grade ${p.grade}`)
  if (p.semester) parts.push(String(p.semester))
  if (p.startYear != null) parts.push(`since ${p.startYear}`)
  return parts.join(' · ')
}

/** Where the segment from `a` towards `b` leaves the box around `b`, so arrows stop at the border. */
function clip(a: Pos, b: Pos, s: Size, pad = 3): Pos {
  const dx = b.x - a.x
  const dy = b.y - a.y
  if (dx === 0 && dy === 0) return b
  const t = Math.min((s.w / 2 + pad) / Math.abs(dx || 1e-9), (s.h / 2 + pad) / Math.abs(dy || 1e-9), 1)
  return { x: b.x - dx * t, y: b.y - dy * t }
}

// ---------- Component ----------

export function GraphCanvas({
  nodes,
  edges,
  focusId,
  selectedId,
  pathNodeIds,
  pathEdgeKeys,
  onSelect,
  onFocus,
  overlay,
}: Props) {
  const svgRef = useRef<SVGSVGElement>(null)
  const positions = useRef(new Map<string, Pos>())
  const [, setVersion] = useState(0)
  const redraw = () => setVersion((v) => v + 1)
  const [view, setView] = useState({ x: 0, y: 0, k: 1 })
  const [hovered, setHovered] = useState<string | null>(null)

  const sizes = useMemo(() => new Map(nodes.map((n) => [n.id, sizeOf(n, focusId)])), [nodes, focusId])

  // Recompute the layout when the data changes (positions of nodes that stay are the starting point).
  const dataKey = useMemo(
    () => nodes.map((n) => n.id).join(',') + '#' + edges.length + '#' + focusId,
    [nodes, edges, focusId],
  )
  useEffect(() => {
    const prev = positions.current
    // A new focus re-centers: forget old positions so the new focus is in the middle.
    const keep = prev.get(focusId)?.x === 0 && prev.get(focusId)?.y === 0 ? prev : new Map<string, Pos>()
    stopLive()
    pinned.current = new Set()
    positions.current = layout(nodes, edges, focusId, sizes, keep)
    fit()
    redraw()
  }, [dataKey]) // eslint-disable-line react-hooks/exhaustive-deps

  function fit() {
    const svg = svgRef.current
    if (!svg || positions.current.size === 0) return
    let minX = Infinity
    let minY = Infinity
    let maxX = -Infinity
    let maxY = -Infinity
    positions.current.forEach((p, id) => {
      const s = sizes.get(id) ?? { w: 20, h: 20 }
      minX = Math.min(minX, p.x - s.w / 2)
      maxX = Math.max(maxX, p.x + s.w / 2)
      minY = Math.min(minY, p.y - s.h / 2)
      maxY = Math.max(maxY, p.y + s.h / 2)
    })
    const { width, height } = svg.getBoundingClientRect()
    const pad = 40
    const k = Math.min(
      1.4,
      Math.max(0.15, Math.min((width - pad * 2) / (maxX - minX || 1), (height - pad * 2) / (maxY - minY || 1))),
    )
    setView({ k, x: width / 2 - ((minX + maxX) / 2) * k, y: height / 2 - ((minY + maxY) / 2) * k })
  }

  const zoomAt = (factor: number, cx?: number, cy?: number) =>
    setView((v) => {
      const rect = svgRef.current?.getBoundingClientRect()
      const px = cx ?? (rect ? rect.width / 2 : 0)
      const py = cy ?? (rect ? rect.height / 2 : 0)
      const k = Math.min(3, Math.max(0.1, v.k * factor))
      return { k, x: px - ((px - v.x) * k) / v.k, y: py - ((py - v.y) * k) / v.k }
    })

  // Wheel zoom needs a non-passive listener to stop the page from scrolling.
  useEffect(() => {
    const svg = svgRef.current
    if (!svg) return
    const onWheel = (e: WheelEvent) => {
      e.preventDefault()
      const rect = svg.getBoundingClientRect()
      zoomAt(Math.exp(-e.deltaY * 0.0015), e.clientX - rect.left, e.clientY - rect.top)
    }
    svg.addEventListener('wheel', onWheel, { passive: false })
    return () => svg.removeEventListener('wheel', onWheel)
  }, [])

  // Live simulation for the magnetic drag. It lives in refs (not state): it changes every frame.
  const pinned = useRef(new Set<string>())
  const live = useRef<{ sim: Sim; alpha: number; frame: number } | null>(null)
  function stopLive() {
    if (live.current) cancelAnimationFrame(live.current.frame)
    live.current = null
  }
  useEffect(() => stopLive, [])

  /** Starts (or re-heats) the simulation from the current positions; returns it. */
  function heatLive(): Sim {
    if (!live.current) {
      const ids = nodes.map((n) => n.id).filter((id) => positions.current.has(id))
      const sim = createSim(ids, edges, sizes, positions.current, new Set([focusId, ...pinned.current]))
      live.current = { sim, alpha: LIVE.dragAlpha, frame: requestAnimationFrame(step) }
    }
    live.current.alpha = LIVE.dragAlpha
    return live.current.sim
  }
  function step() {
    const l = live.current
    if (!l) return
    liveTick(l.sim, l.alpha)
    l.sim.ids.forEach((id, i) => positions.current.set(id, { x: l.sim.xs[i], y: l.sim.ys[i] }))
    redraw()
    // Stay hot while a node is held; cool down after the release and stop once it has settled.
    if (!drag.current?.id) l.alpha *= 1 - LIVE.decay
    if (l.alpha < LIVE.stopBelow) live.current = null
    else l.frame = requestAnimationFrame(step)
  }

  // Dragging: the background pans, a node moves (and pulls its neighbours). A press that hardly moves is a click.
  const drag = useRef<{ id: string | null; sx: number; sy: number; ox: number; oy: number; moved: boolean } | null>(
    null,
  )
  const onPointerDown = (e: ReactPointerEvent, id: string | null) => {
    e.stopPropagation()
    ;(e.currentTarget as Element).setPointerCapture?.(e.pointerId)
    const p = id ? positions.current.get(id) : null
    drag.current = { id, sx: e.clientX, sy: e.clientY, ox: p ? p.x : view.x, oy: p ? p.y : view.y, moved: false }
  }
  const onPointerMove = (e: ReactPointerEvent) => {
    const d = drag.current
    if (!d) return
    const mx = e.clientX - d.sx
    const my = e.clientY - d.sy
    if (!d.moved && Math.abs(mx) + Math.abs(my) < 4) return
    d.moved = true
    if (d.id) {
      const sim = heatLive()
      const i = sim.index.get(d.id)
      if (i == null) return
      // The held node follows the pointer exactly; the simulation moves everything else.
      sim.fixed[i] = 1
      sim.xs[i] = d.ox + mx / view.k
      sim.ys[i] = d.oy + my / view.k
      positions.current.set(d.id, { x: sim.xs[i], y: sim.ys[i] })
      redraw()
    } else {
      setView((v) => ({ ...v, x: d.ox + mx, y: d.oy + my }))
    }
  }
  const onPointerUp = () => {
    const d = drag.current
    drag.current = null
    if (d?.id && !d.moved) onSelect(d.id)
    // A dropped node stays where it was put (like the Neo4j Browser); the rest keeps settling around it.
    if (d?.id && d.moved) pinned.current.add(d.id)
  }

  // Hover highlights the node's direct neighbours.
  const hoverSet = useMemo(() => {
    if (!hovered) return null
    const s = new Set([hovered])
    edges.forEach((e) => {
      if (e.from === hovered) s.add(e.to)
      if (e.to === hovered) s.add(e.from)
    })
    return s
  }, [hovered, edges])

  const pathActive = !!pathNodeIds && pathNodeIds.size > 0
  const nodeFaded = (id: string) => (pathActive ? !pathNodeIds!.has(id) : hoverSet ? !hoverSet.has(id) : false)
  const edgeFaded = (e: GraphEdge) =>
    pathActive ? !pathEdgeKeys!.has(edgeKey(e)) : hoverSet ? !(e.from === hovered || e.to === hovered) : false
  const showEdgeLabels = edges.length <= 60

  const pos = positions.current
  return (
    <div className="relative h-full w-full">
      <svg
        ref={svgRef}
        className="h-full w-full cursor-grab touch-none select-none active:cursor-grabbing"
        onPointerDown={(e) => onPointerDown(e, null)}
        onPointerMove={onPointerMove}
        onPointerUp={onPointerUp}
        onPointerLeave={() => setHovered(null)}
      >
        <defs>
          {(['ink', 'muted', 'brand'] as const).map((c) => (
            <marker
              key={c}
              id={`arrow-${c}`}
              viewBox="0 0 10 10"
              refX="9"
              refY="5"
              markerWidth="7"
              markerHeight="7"
              orient="auto-start-reverse"
            >
              <path d="M0 0 10 5 0 10z" fill={c === 'ink' ? C.ink : c === 'brand' ? C.brand : '#94a3b8'} />
            </marker>
          ))}
        </defs>
        <g transform={`translate(${view.x},${view.y}) scale(${view.k})`}>
          {edges.map((e) => {
            const a = pos.get(e.from)
            const b = pos.get(e.to)
            if (!a || !b) return null
            const st = edgeStyle(e)
            const onPath = pathActive && pathEdgeKeys!.has(edgeKey(e))
            const faded = edgeFaded(e)
            const end = clip(a, b, sizes.get(e.to)!)
            const hot = hovered != null && (e.from === hovered || e.to === hovered)
            const labelled = onPath || hot || (showEdgeLabels && !faded && e.type !== 'TOOK')
            return (
              <g key={edgeKey(e)} opacity={faded ? 0.12 : (st.opacity ?? 1)}>
                <line
                  x1={a.x}
                  y1={a.y}
                  x2={end.x}
                  y2={end.y}
                  stroke={onPath ? C.brand : st.color}
                  strokeWidth={onPath ? 3 : st.width}
                  strokeDasharray={onPath ? undefined : st.dash}
                  markerEnd={
                    e.type === 'TOOK'
                      ? undefined
                      : `url(#arrow-${onPath ? 'brand' : e.type === 'REQUIRES' ? 'ink' : 'muted'})`
                  }
                />
                {/* Wide invisible line: easier to hover for the tooltip. */}
                <line x1={a.x} y1={a.y} x2={b.x} y2={b.y} stroke="transparent" strokeWidth={10}>
                  <title>{edgeText(e)}</title>
                </line>
                {labelled && (
                  <text
                    x={(a.x + b.x) / 2}
                    y={(a.y + b.y) / 2 - 3}
                    textAnchor="middle"
                    className="pointer-events-none"
                    fontSize={8.5}
                    letterSpacing={0.4}
                    fill={onPath ? C.brand : C.muted}
                    stroke="#fafbfc"
                    strokeWidth={3}
                    paintOrder="stroke"
                  >
                    {e.type}
                  </text>
                )}
              </g>
            )
          })}
          {nodes.map((n) => {
            const p = pos.get(n.id)
            if (!p) return null
            const s = sizes.get(n.id)!
            const isFocus = n.id === focusId
            const isSel = n.id === selectedId
            const onPath = pathActive && pathNodeIds!.has(n.id)
            return (
              <g
                key={n.id}
                transform={`translate(${p.x},${p.y})`}
                opacity={nodeFaded(n.id) ? 0.2 : 1}
                className="cursor-pointer"
                onPointerDown={(e) => onPointerDown(e, n.id)}
                onDoubleClick={(e) => {
                  e.stopPropagation()
                  onFocus(n.id)
                }}
                onPointerEnter={() => !drag.current && setHovered(n.id)}
                onPointerLeave={() => !drag.current && setHovered(null)}
              >
                <title>{`${n.label}: ${n.name}${isFocus ? ' (focus)' : ''}\nClick to select, double-click to focus`}</title>
                <NodeShape label={n.label} size={s} focus={isFocus} selected={isSel} onPath={onPath} />
                {s.h > 12 && (
                  <text
                    textAnchor="middle"
                    dominantBaseline="central"
                    fontSize={11.5}
                    fontWeight={isFocus ? 600 : 500}
                    fill={isFocus ? '#fff' : C.ink}
                    className="pointer-events-none"
                  >
                    {shortName(n.name)}
                  </text>
                )}
              </g>
            )
          })}
        </g>
      </svg>

      {overlay}
      <div className="absolute right-3 bottom-3 flex flex-col rounded-control border border-line bg-surface shadow-card">
        <IconButton icon="plus" label="Zoom in" onClick={() => zoomAt(1.25)} />
        <IconButton icon="minus" label="Zoom out" onClick={() => zoomAt(0.8)} />
        <IconButton icon="expand" label="Fit to view" onClick={fit} />
      </div>
    </div>
  )
}

/** Course = pill, Professor = box, Program = dashed azure pill, Student = dot. The focus is filled azure. */
function NodeShape({
  label,
  size,
  focus,
  selected,
  onPath,
}: {
  label: GraphLabel
  size: Size
  focus: boolean
  selected: boolean
  onPath: boolean
}) {
  const { w, h } = size
  const stroke = focus
    ? C.brand
    : selected || onPath
      ? C.brand
      : label === 'Program'
        ? C.brand
        : label === 'Professor'
          ? '#94a3b8'
          : C.line
  const fill = focus ? C.brand : label === 'Program' ? C.brandSoft : label === 'Student' ? '#cbd5e1' : '#fff'
  const strokeWidth = selected ? 2.5 : onPath ? 2 : 1.2
  const common = { fill, stroke, strokeWidth, strokeDasharray: label === 'Program' && !focus ? '4 3' : undefined }
  const ring =
    selected && !focus ? (
      <rect
        x={-w / 2 - 4}
        y={-h / 2 - 4}
        width={w + 8}
        height={h + 8}
        rx={label === 'Professor' ? 7 : (h + 8) / 2}
        fill="none"
        stroke={C.brandLine}
        strokeWidth={1}
      />
    ) : null
  if (label === 'Student' && h <= 12) {
    return (
      <>
        <circle r={w / 2} {...common} />
        {selected && <circle r={w / 2 + 4} fill="none" stroke={C.brandLine} />}
      </>
    )
  }
  return (
    <>
      {ring}
      <rect x={-w / 2} y={-h / 2} width={w} height={h} rx={label === 'Professor' ? 4 : h / 2} {...common} />
    </>
  )
}
