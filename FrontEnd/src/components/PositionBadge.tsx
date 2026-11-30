import { SENIORITY_LEVELS, seniorityRank } from '../format'
import { cx } from '../ui'

// Full class names (not built from strings) so Tailwind finds them when it scans the code.
const heat = [
  'bg-slate-100 text-slate-600', // 0: unknown
  'bg-heat-1-soft text-heat-1',
  'bg-heat-2-soft text-heat-2',
  'bg-heat-3-soft text-heat-3',
  'bg-heat-4-soft text-heat-4',
  'bg-heat-5-soft text-heat-5',
  'bg-heat-6-soft text-heat-6',
  'bg-heat-7-soft text-heat-7',
]
const dots = ['bg-slate-300', 'bg-heat-1', 'bg-heat-2', 'bg-heat-3', 'bg-heat-4', 'bg-heat-5', 'bg-heat-6', 'bg-heat-7']

/**
 * A professor's position as a badge colored by seniority, from cold (PhD student) to hot (full professor).
 * The text always names the position, so the color is a second cue, never the only one.
 */
export function PositionBadge({ position, className }: { position: string | null | undefined; className?: string }) {
  const rank = seniorityRank(position)
  return (
    <span
      title={rank ? `Seniority ${rank} of 7` : 'Position not listed'}
      className={cx('inline-flex items-center gap-1.5 rounded-full px-2 py-0.5 text-xs font-medium whitespace-nowrap', heat[rank], className)}
    >
      <span className={cx('size-1.5 rounded-full', dots[rank])} />
      {position || 'Not listed'}
    </span>
  )
}

/** The cold-to-hot scale as a strip of 7 swatches with end labels, for an info hint or legend. */
export function SeniorityScale() {
  return (
    <span className="block">
      <span className="flex gap-0.5">
        {SENIORITY_LEVELS.map((l) => (
          <span key={l.rank} title={l.label} className={cx('h-2 flex-1 first:rounded-l-full last:rounded-r-full', dots[l.rank])} />
        ))}
      </span>
      <span className="mt-1 flex justify-between text-[11px]">
        <span>PhD student</span>
        <span>Full professor</span>
      </span>
    </span>
  )
}
