import { useMemo, useState, type MouseEvent } from 'react'
import type { CourseStats } from '../api/types'
import { cx } from '../ui'

/**
 * Grade distribution of a course: one point per possible grade (Swiss scale 1 to 6 in 0.25 steps, 4.0 is the
 * lowest pass), drawn as a smooth line with a light area under it. Hover anywhere to see the exact count of the
 * nearest grade. The curve uses monotone cubic interpolation, so it passes exactly through every count and never
 * dips below 0 or overshoots a peak.
 */
const MIN = 1
const MAX = 6
const STEP = 0.25
const PASS = 4
const W = 712
const H = 220
const PAD = { l: 34, r: 10, t: 12, b: 26 }
const PW = W - PAD.l - PAD.r
const PH = H - PAD.t - PAD.b

const x = (g: number) => PAD.l + ((g - MIN) / (MAX - MIN)) * PW

export function GradeChart({ grades }: { grades: CourseStats['grades'] }) {
  const graded = grades.reduce((sum, g) => sum + g.count, 0)
  const points = useMemo(() => {
    const counts = new Map(grades.map((g) => [Math.round(g.grade / STEP), g.count]))
    const steps = Math.round((MAX - MIN) / STEP)
    return Array.from({ length: steps + 1 }, (_, i) => {
      const grade = MIN + i * STEP
      return { grade, count: counts.get(Math.round(grade / STEP)) ?? 0 }
    })
  }, [grades])

  const yMax = niceMax(Math.max(1, ...points.map((p) => p.count)))
  const yTicks = ticks(yMax)
  const y = (c: number) => PAD.t + PH - (c / yMax) * PH
  const xy = points.map((p) => [x(p.grade), y(p.count)] as const)
  const line = monotonePath(xy)
  const area = `${line} L${x(MAX)} ${y(0)} L${x(MIN)} ${y(0)} Z`

  const [hover, setHover] = useState<number | null>(null)
  const onMove = (e: MouseEvent<SVGSVGElement>) => {
    const box = e.currentTarget.getBoundingClientRect()
    const vx = ((e.clientX - box.left) / box.width) * W
    const g = MIN + ((vx - PAD.l) / PW) * (MAX - MIN)
    setHover(Math.min(points.length - 1, Math.max(0, Math.round((g - MIN) / STEP))))
  }
  const h = hover == null ? null : points[hover]

  return (
    <div className="relative">
      <svg
        viewBox={`0 0 ${W} ${H}`}
        className="block w-full select-none"
        role="img"
        aria-label={`Grade distribution of ${graded} graded students`}
        onMouseMove={onMove}
        onMouseLeave={() => setHover(null)}
      >
        {yTicks.map((t) => (
          <g key={t}>
            <line x1={PAD.l} x2={W - PAD.r} y1={y(t)} y2={y(t)} className={cx('stroke-line', t > 0 && 'opacity-60')} />
            <text x={PAD.l - 8} y={y(t) + 4} textAnchor="end" className="fill-muted text-[11px]">
              {t}
            </text>
          </g>
        ))}
        {points.map((p, i) => {
          const major = i % 2 === 0
          return (
            <g key={p.grade}>
              <line x1={x(p.grade)} x2={x(p.grade)} y1={y(0)} y2={y(0) + (major ? 6 : 3)} className="stroke-muted opacity-60" />
              {major && (
                <text
                  x={x(p.grade)}
                  y={H - 6}
                  textAnchor="middle"
                  className={cx('text-[11px]', p.grade === PASS ? 'fill-danger font-semibold' : 'fill-muted')}
                >
                  {p.grade.toFixed(1)}
                </text>
              )}
            </g>
          )
        })}
        <path d={area} className="fill-brand-600/15" />
        <path d={line} fill="none" strokeWidth={2} strokeLinecap="round" className="stroke-brand-600" />
        <line x1={x(PASS)} x2={x(PASS)} y1={PAD.t} y2={y(0)} strokeWidth={1.5} strokeDasharray="4 4" className="stroke-danger" />
        {h && (
          <g pointerEvents="none">
            <line x1={x(h.grade)} x2={x(h.grade)} y1={PAD.t} y2={y(0)} className="stroke-muted opacity-60" />
            <circle cx={x(h.grade)} cy={y(h.count)} r={5} strokeWidth={2} className="fill-brand-600 stroke-surface" />
          </g>
        )}
        {/* Transparent layer so the whole plot reacts to the mouse, not only the thin line. */}
        <rect x={PAD.l} y={PAD.t} width={PW} height={PH} fill="transparent" />
      </svg>

      {h && (
        <div
          className="pointer-events-none absolute z-10 rounded-control border border-line bg-surface px-2.5 py-1.5 text-xs whitespace-nowrap shadow-pop"
          style={{
            left: `${(x(h.grade) / W) * 100}%`,
            top: `${(y(h.count) / H) * 100}%`,
            // Keep the tooltip inside the chart: on the right half it opens to the left of the point.
            transform: `translate(${h.grade > (MIN + MAX) / 2 ? 'calc(-100% - 12px)' : '12px'}, -50%)`,
          }}
        >
          <div className="font-semibold text-ink">Grade {h.grade.toFixed(2).replace(/0$/, '')}</div>
          <div className="text-muted">
            {h.count} {h.count === 1 ? 'student' : 'students'}
            {graded > 0 && ` · ${Math.round((h.count / graded) * 100)}% of graded`}
          </div>
        </div>
      )}
    </div>
  )
}

/** Median grade from the per-grade counts, or null when nobody was graded. */
export function medianGrade(grades: CourseStats['grades']): number | null {
  const total = grades.reduce((s, g) => s + g.count, 0)
  if (total === 0) return null
  const sorted = [...grades].sort((a, b) => a.grade - b.grade)
  const at = (k: number) => {
    let seen = 0
    for (const g of sorted) {
      seen += g.count
      if (seen > k) return g.grade
    }
    return sorted[sorted.length - 1].grade
  }
  return total % 2 ? at((total - 1) / 2) : (at(total / 2 - 1) + at(total / 2)) / 2
}

/** 23 -> 25, 7 -> 8: a round axis maximum a bit above the highest count. */
export function niceMax(v: number) {
  const step = v <= 5 ? 1 : v <= 20 ? 5 : v <= 50 ? 10 : v <= 100 ? 20 : 50
  return Math.ceil((v * 1.1) / step) * step
}

export function ticks(max: number) {
  const step = max <= 5 ? 1 : max <= 20 ? 5 : max <= 50 ? 10 : max <= 100 ? 20 : 50
  return Array.from({ length: Math.floor(max / step) + 1 }, (_, i) => i * step)
}

/** Monotone cubic (Fritsch-Carlson) path through the points: smooth, no overshoot. */
export function monotonePath(p: ReadonlyArray<readonly [number, number]>) {
  const n = p.length
  const dx: number[] = []
  const m: number[] = []
  for (let i = 0; i < n - 1; i++) {
    dx[i] = p[i + 1][0] - p[i][0]
    m[i] = (p[i + 1][1] - p[i][1]) / dx[i]
  }
  const t: number[] = [m[0]]
  for (let i = 1; i < n - 1; i++) {
    t[i] = m[i - 1] * m[i] <= 0 ? 0 : (3 * (dx[i - 1] + dx[i])) / ((2 * dx[i] + dx[i - 1]) / m[i - 1] + (dx[i] + 2 * dx[i - 1]) / m[i])
  }
  t[n - 1] = m[n - 2]
  let d = `M${p[0][0].toFixed(1)} ${p[0][1].toFixed(1)}`
  for (let i = 0; i < n - 1; i++) {
    const k = dx[i] / 3
    d += ` C${(p[i][0] + k).toFixed(1)} ${(p[i][1] + t[i] * k).toFixed(1)} ${(p[i + 1][0] - k).toFixed(1)} ${(p[i + 1][1] - t[i + 1] * k).toFixed(1)} ${p[i + 1][0].toFixed(1)} ${p[i + 1][1].toFixed(1)}`
  }
  return d
}
