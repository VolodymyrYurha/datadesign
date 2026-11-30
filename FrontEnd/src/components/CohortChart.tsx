import { useState, type MouseEvent } from 'react'
import type { ProgramStats } from '../api/types'
import { cx } from '../ui'
import { monotonePath, niceMax, ticks } from './GradeChart'

/**
 * Students per start year, in the same style as the grade chart: a smooth azure line with a light area under it,
 * one point per year, hover for the exact count.
 */
const W = 712
const H = 180
const PAD = { l: 34, r: 24, t: 14, b: 26 }
const PW = W - PAD.l - PAD.r
const PH = H - PAD.t - PAD.b

export function CohortChart({ cohorts }: { cohorts: ProgramStats['cohorts'] }) {
  const n = cohorts.length
  const total = cohorts.reduce((s, c) => s + c.students, 0)
  const x = (i: number) => (n === 1 ? PAD.l + PW / 2 : PAD.l + (i / (n - 1)) * PW)
  const yMax = niceMax(Math.max(1, ...cohorts.map((c) => c.students)))
  const y = (v: number) => PAD.t + PH - (v / yMax) * PH
  const xy = cohorts.map((c, i) => [x(i), y(c.students)] as const)
  const line = n > 1 ? monotonePath(xy) : ''
  const area = n > 1 ? `${line} L${x(n - 1)} ${y(0)} L${x(0)} ${y(0)} Z` : ''

  const [hover, setHover] = useState<number | null>(null)
  const onMove = (e: MouseEvent<SVGSVGElement>) => {
    const box = e.currentTarget.getBoundingClientRect()
    const vx = ((e.clientX - box.left) / box.width) * W
    setHover(n === 1 ? 0 : Math.min(n - 1, Math.max(0, Math.round(((vx - PAD.l) / PW) * (n - 1)))))
  }
  const h = hover == null ? null : cohorts[hover]

  return (
    <div className="relative">
      <svg
        viewBox={`0 0 ${W} ${H}`}
        className="block w-full select-none"
        role="img"
        aria-label={`Students per start year, ${total} in total`}
        onMouseMove={onMove}
        onMouseLeave={() => setHover(null)}
      >
        {ticks(yMax).map((t) => (
          <g key={t}>
            <line x1={PAD.l} x2={W - PAD.r} y1={y(t)} y2={y(t)} className={cx('stroke-line', t > 0 && 'opacity-60')} />
            <text x={PAD.l - 8} y={y(t) + 4} textAnchor="end" className="fill-muted text-[11px]">
              {t}
            </text>
          </g>
        ))}
        {cohorts.map((c, i) => (
          <g key={c.startYear}>
            <line x1={x(i)} x2={x(i)} y1={y(0)} y2={y(0) + 6} className="stroke-muted opacity-60" />
            <text x={x(i)} y={H - 6} textAnchor="middle" className="fill-muted text-[11px]">
              {c.startYear}
            </text>
          </g>
        ))}
        {area && <path d={area} className="fill-brand-600/15" />}
        {line && <path d={line} fill="none" strokeWidth={2} strokeLinecap="round" className="stroke-brand-600" />}
        {cohorts.map((c, i) => (
          <circle key={c.startYear} cx={x(i)} cy={y(c.students)} r={3} className="fill-brand-600" />
        ))}
        {h && hover != null && (
          <g pointerEvents="none">
            <line x1={x(hover)} x2={x(hover)} y1={PAD.t} y2={y(0)} className="stroke-muted opacity-60" />
            <circle cx={x(hover)} cy={y(h.students)} r={5} strokeWidth={2} className="fill-brand-600 stroke-surface" />
          </g>
        )}
        <rect x={PAD.l} y={PAD.t} width={PW} height={PH} fill="transparent" />
      </svg>

      {h && hover != null && (
        <div
          className="pointer-events-none absolute z-10 rounded-control border border-line bg-surface px-2.5 py-1.5 text-xs whitespace-nowrap shadow-pop"
          style={{
            left: `${(x(hover) / W) * 100}%`,
            top: `${(y(h.students) / H) * 100}%`,
            transform: `translate(${hover > (n - 1) / 2 ? 'calc(-100% - 12px)' : '12px'}, -50%)`,
          }}
        >
          <div className="font-semibold text-ink">Started in {h.startYear}</div>
          <div className="text-muted">
            {h.students} {h.students === 1 ? 'student' : 'students'}
            {total > 0 && ` · ${Math.round((h.students / total) * 100)}% of the program`}
          </div>
        </div>
      )}
    </div>
  )
}
