import type { ReactNode } from 'react'
import type { GraphLabel, GraphRel } from '../api/types'
import { usePersistentState } from '../hooks/usePersistentState'
import { Icons, InfoHint, cx } from '../ui'
import { C } from './GraphCanvas'

/**
 * The legend is also the filter: every node type and relationship type is a row you can click to show or hide it
 * (at least one of each stays on). Sits in the bottom-left corner of the canvas behind a "Legend" toggle button.
 */

const nodeShapes: Record<GraphLabel, ReactNode> = {
  Course: <rect x="1" y="3" width="20" height="10" rx="5" fill="#fff" stroke="#94a3b8" />,
  Professor: <rect x="3" y="3" width="16" height="10" rx="2" fill="#fff" stroke="#94a3b8" />,
  Program: <rect x="1" y="3" width="20" height="10" rx="5" fill={C.brandSoft} stroke={C.brand} strokeDasharray="3 2" />,
  Student: <circle cx="11" cy="8" r="5" fill="#cbd5e1" stroke={C.line} />,
}

const relShapes: Record<GraphRel, ReactNode> = {
  REQUIRES: <line x1="0" y1="8" x2="22" y2="8" stroke={C.ink} strokeWidth="1.8" />,
  TEACHES: <line x1="0" y1="8" x2="22" y2="8" stroke="#94a3b8" strokeWidth="1.5" />,
  // Two halves: compulsory (red) and elective (azure).
  INCLUDES: (
    <>
      <line x1="0" y1="8" x2="11" y2="8" stroke={C.danger} strokeWidth="1.8" />
      <line x1="11" y1="8" x2="22" y2="8" stroke={C.brandLine} strokeWidth="1.8" />
    </>
  ),
  ENROLLED_IN: <line x1="0" y1="8" x2="22" y2="8" stroke="#a78bfa" strokeWidth="1.5" strokeDasharray="2 3" />,
  TOOK: (
    <>
      <line x1="0" y1="8" x2="11" y2="8" stroke={C.success} strokeWidth="1.5" />
      <line x1="11" y1="8" x2="22" y2="8" stroke={C.danger} strokeWidth="1.5" />
    </>
  ),
}

const relNames: Record<GraphRel, string> = {
  REQUIRES: 'Requires',
  TEACHES: 'Teaches',
  INCLUDES: 'Includes',
  ENROLLED_IN: 'Enrolled in',
  TOOK: 'Took',
}

interface Props {
  labels: GraphLabel[]
  rels: GraphRel[]
  allLabels: GraphLabel[]
  allRels: GraphRel[]
  onToggleLabel: (l: GraphLabel) => void
  onToggleRel: (r: GraphRel) => void
  /** Totals in the whole graph, from the overview. */
  count: (kind: 'labels' | 'relationships', name: string) => number | undefined
  relHints: Record<GraphRel, string>
}

export function GraphLegend(props: Props) {
  const [open, setOpen] = usePersistentState('graph.legendFilterOpen', true)
  const hidden = props.allLabels.length - props.labels.length + props.allRels.length - props.rels.length
  return (
    <div className="absolute bottom-3 left-3 flex flex-col items-start gap-2">
      {open && <LegendPanel {...props} />}
      <button
        type="button"
        onClick={() => setOpen(!open)}
        aria-pressed={open}
        title={open ? 'Hide legend' : 'Show legend and filters'}
        className={cx(
          'inline-flex h-8 items-center gap-1.5 rounded-control border px-2.5 text-xs font-medium shadow-card transition-colors',
          open
            ? 'border-brand-600 bg-brand-50 text-brand-700'
            : 'border-line bg-surface text-muted hover:border-brand-300 hover:text-brand-700',
        )}
      >
        <Icons.legend className="size-4" />
        Legend
        {hidden > 0 && <span className="text-muted">· {hidden} hidden</span>}
      </button>
    </div>
  )
}

function LegendPanel({ labels, rels, allLabels, allRels, onToggleLabel, onToggleRel, count, relHints }: Props) {
  return (
    <div className="rounded-card border border-line bg-surface/95 p-2 text-xs shadow-card backdrop-blur-sm">
      <div className="flex items-center gap-1.5 px-1.5 pb-1.5 text-[11px] font-semibold tracking-wide text-muted uppercase">
        Legend
        <InfoHint title="Legend = filter">
          Click a node or relationship type to hide it from the graph, click again to show it. Students and the TOOK
          relationship (thousands of grades) are hidden at first. The numbers are totals in the whole database.
        </InfoHint>
      </div>
      <div className="grid grid-cols-2 gap-x-2">
        <div>
          {allLabels.map((l) => (
            <Row
              key={l}
              on={labels.includes(l)}
              onClick={() => onToggleLabel(l)}
              shape={nodeShapes[l]}
              text={l}
              count={count('labels', l)}
              title={labels.includes(l) ? `Hide ${l} nodes` : `Show ${l} nodes`}
            />
          ))}
        </div>
        <div>
          {allRels.map((r) => (
            <Row
              key={r}
              on={rels.includes(r)}
              onClick={() => onToggleRel(r)}
              shape={relShapes[r]}
              text={relNames[r]}
              count={count('relationships', r)}
              title={relHints[r]}
            />
          ))}
        </div>
      </div>
    </div>
  )
}

function Row({
  on,
  onClick,
  shape,
  text,
  count,
  title,
}: {
  on: boolean
  onClick: () => void
  shape: ReactNode
  text: string
  count?: number
  title?: string
}) {
  return (
    <button
      type="button"
      role="switch"
      aria-checked={on}
      onClick={onClick}
      title={title}
      className={cx(
        'flex w-full items-center gap-2 rounded-control px-1.5 py-1 text-left transition-colors hover:bg-brand-50',
        on ? 'text-ink' : 'text-muted',
      )}
    >
      <svg viewBox="0 0 22 16" className={cx('h-3 w-[22px] shrink-0 transition-opacity', !on && 'opacity-30')}>
        {shape}
      </svg>
      <span className={cx('flex-1 whitespace-nowrap', !on && 'line-through decoration-slate-400')}>{text}</span>
      {count != null && <span className="pl-2 text-[11px] text-muted tabular-nums">{count.toLocaleString()}</span>}
    </button>
  )
}
