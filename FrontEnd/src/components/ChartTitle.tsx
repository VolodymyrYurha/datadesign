/** Title row above a chart: what it shows, plus a muted line with the totals. */
export function ChartTitle({ title, subtitle }: { title: string; subtitle?: string }) {
  return (
    <div className="mb-1 flex flex-wrap items-baseline gap-x-2">
      <h4 className="text-sm font-semibold text-ink">{title}</h4>
      {subtitle && <span className="text-xs text-muted">{subtitle}</span>}
    </div>
  )
}
