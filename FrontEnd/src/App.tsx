import { useState, type ComponentType } from 'react'
import { QueryInspector } from './components/QueryInspector'
import { useApiCalls } from './inspector/InspectorContext'
import { ProfessorsPage } from './pages/ProfessorsPage'
import { StatusPage } from './pages/StatusPage'
import { UiKitPage } from './pages/UiKitPage'
import { cx } from './ui'

interface PageDef {
  label: string
  group: 'Browse' | 'System'
  component: ComponentType
}

// Add a new feature page here (one line), see ADDING-A-FEATURE.md.
const pages = {
  professors: { label: 'Professors', group: 'Browse', component: ProfessorsPage },
  status: { label: 'Status', group: 'System', component: StatusPage },
  uikit: { label: 'UI kit', group: 'System', component: UiKitPage },
} satisfies Record<string, PageDef>

type PageKey = keyof typeof pages
const groups = ['Browse', 'System'] as const

export default function App() {
  const [page, setPage] = useState<PageKey>('professors')
  const [inspectorOpen, setInspectorOpen] = useState(true)
  const calls = useApiCalls()
  const Page = pages[page].component

  return (
    <div
      className={cx(
        'grid h-screen overflow-hidden',
        inspectorOpen ? 'grid-cols-[220px_1fr_400px]' : 'grid-cols-[220px_1fr]',
      )}
    >
      <nav className="flex flex-col border-r border-line bg-surface">
        <div className="flex items-center gap-2 px-4 py-4">
          <span className="grid size-7 place-items-center rounded-control bg-brand-600 text-xs font-bold text-white">U</span>
          <span className="text-sm font-semibold">USI Study System</span>
        </div>
        <div className="flex-1 space-y-4 px-2 py-2">
          {groups.map((g) => (
            <div key={g}>
              <div className="px-2 pb-1 text-[11px] font-semibold tracking-wide text-muted uppercase">{g}</div>
              {(Object.keys(pages) as PageKey[])
                .filter((k) => pages[k].group === g)
                .map((key) => (
                  <button
                    key={key}
                    onClick={() => setPage(key)}
                    className={cx(
                      'flex w-full items-center rounded-control px-2 py-1.5 text-sm transition-colors',
                      key === page ? 'bg-brand-50 font-medium text-brand-700' : 'text-slate-600 hover:bg-slate-50 hover:text-ink',
                    )}
                  >
                    {pages[key].label}
                  </button>
                ))}
            </div>
          ))}
        </div>
        <div className="space-y-2 border-t border-line p-3 text-xs">
          {!inspectorOpen && (
            <button onClick={() => setInspectorOpen(true)} className="font-medium text-brand-700 hover:underline">
              Show query inspector ({calls.length})
            </button>
          )}
          <a
            href={import.meta.env.VITE_API_DOCS_URL ?? 'http://localhost:8080/scalar'}
            target="_blank"
            rel="noreferrer"
            className="block text-muted hover:text-brand-700"
          >
            API docs ↗
          </a>
          <div className="text-muted">Read-only UI</div>
        </div>
      </nav>

      <main className="overflow-y-auto p-6">
        <Page />
      </main>

      {inspectorOpen && <QueryInspector onCollapse={() => setInspectorOpen(false)} />}
    </div>
  )
}
