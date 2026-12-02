/** Study level as a badge: Bachelor = yellow, Master = orange. */
export function LevelBadge({ level }: { level: string | null | undefined }) {
  const color = level === 'master' ? 'bg-orange-100 text-orange-800' : level === 'bachelor' ? 'bg-yellow-100 text-yellow-800' : 'bg-slate-100 text-slate-700'
  const label = level ? level[0].toUpperCase() + level.slice(1) : '-'
  return <span className={`inline-flex items-center rounded-full px-2 py-0.5 text-xs font-medium ${color}`}>{label}</span>
}
