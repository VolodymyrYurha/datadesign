import type { CourseStep } from '../api/types'
import { Link } from '../router'
import { entityPath } from '../routes'
import { cx } from '../ui'

/**
 * A prerequisite chain from Neo4j, drawn as columns by depth with arrows between them.
 * - direction "before" (prerequisites): deepest first, ending at the current course:  PF1 → PF2 → PF3 → [This course]
 * - direction "after" (unlocks): starting at the current course:  [This course] → Course A → Course B
 * Several courses at the same depth stack in one column, so a branching graph still reads left to right.
 * Every chip links to that course's page.
 */
export function CourseChain({
  steps,
  current,
  direction,
}: {
  steps: CourseStep[]
  current: { id: string; title: string }
  direction: 'before' | 'after'
}) {
  const maxDepth = Math.max(0, ...steps.map((s) => s.depth))
  const byDepth = Array.from({ length: maxDepth }, (_, i) => steps.filter((s) => s.depth === i + 1))
  const columns = direction === 'before' ? [...byDepth].reverse() : byDepth
  const currentChip = (
    <span key="current" className="rounded-full bg-brand-600 px-3 py-1 text-xs font-medium text-white">
      {current.title}
    </span>
  )
  const cells = columns.map((col, i) => (
    <div key={i} className="flex flex-col items-start gap-1.5">
      {col.map((s) => (
        <Link
          key={s.id}
          to={entityPath('courses', s.id)}
          title={linkHint(s, steps, current, direction)}
          className="rounded-full bg-neo4j-soft px-3 py-1 text-xs font-medium text-neo4j hover:ring-2 hover:ring-neo4j/30"
        >
          {s.title}
        </Link>
      ))}
    </div>
  ))
  const all = direction === 'before' ? [...cells, currentChip] : [currentChip, ...cells]
  return (
    <div className="flex flex-wrap items-center gap-x-2 gap-y-2">
      {all.map((cell, i) => (
        <div key={i} className="flex items-center gap-2">
          {i > 0 && <span className={cx('text-muted')}>→</span>}
          {cell}
        </div>
      ))}
    </div>
  )
}

/** Tooltip naming the courses a chip connects to, e.g. "Required by: Programming Fundamentals 3". */
function linkHint(step: CourseStep, steps: CourseStep[], current: { id: string; title: string }, direction: 'before' | 'after') {
  const title = (id: string) => (id === current.id ? current.title : (steps.find((s) => s.id === id)?.title ?? id))
  return `${direction === 'before' ? 'Required by' : 'Requires'}: ${step.links.map(title).join(', ')}`
}

/** "2 direct, 1 indirect" */
export function chainSummary(steps: CourseStep[]) {
  const direct = steps.filter((s) => s.depth === 1).length
  return `${direct} direct, ${steps.length - direct} indirect`
}
