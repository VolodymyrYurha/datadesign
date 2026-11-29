import { useState, type ComponentType } from 'react'
import { QueryInspector } from './components/QueryInspector'
import { usePersistentState } from './hooks/usePersistentState'
import { ProfessorsPage } from './pages/ProfessorsPage'
import { StatusPage } from './pages/StatusPage'
import { UiKitPage } from './pages/UiKitPage'
import { IconButton, Icons, UsiLogo, cx, type IconName } from './ui'

interface PageDef {
  label: string
  group: 'Browse' | 'System'
  icon: IconName
  component: ComponentType
}

// Add a new feature page here (one line), see ADDING-A-FEATURE.md.
const pages = {
  professors: { label: 'Professors', group: 'Browse', icon: 'professors', component: ProfessorsPage },
  status: { label: 'Status', group: 'System', icon: 'status', component: StatusPage },
  uikit: { label: 'UI kit', group: 'System', icon: 'uikit', component: UiKitPage },
} satisfies Record<string, PageDef>

type PageKey = keyof typeof pages
const groups = ['Browse', 'System'] as const
const docsUrl = import.meta.env.VITE_API_DOCS_URL ?? 'http://localhost:8080/scalar'

/**
 * Shell: left sidebar (220px, folds to 64px icons) | page | query inspector (400px, folds to a 48px rail).
 * Both fold states are remembered in localStorage.
 */
export default function App() {
  const [page, setPage] = useState<PageKey>('professors')
  const [navFolded, setNavFolded] = usePersistentState('ui.navFolded', false)
  const [inspectorFolded, setInspectorFolded] = usePersistentState('ui.inspectorFolded', false)
  const Page = pages[page].component

  return (
    <div
      className="grid h-screen overflow-hidden transition-[grid-template-columns] duration-200"
      style={{
        gridTemplateColumns: `${navFolded ? 64 : 220}px minmax(0,1fr) ${inspectorFolded ? 48 : 400}px`,
        // One row exactly the window's height: a long inspector list scrolls inside instead of stretching the page.
        gridTemplateRows: 'minmax(0, 1fr)',
      }}
    >
      <nav className="flex min-w-0 flex-col border-r border-line bg-surface">
        <div className={cx('flex items-center gap-2 py-4', navFolded ? 'justify-center' : 'px-4')}>
          <UsiLogo className="size-8 text-ink" />
          {!navFolded && <span className="truncate text-sm font-semibold">USI Study System</span>}
        </div>

        <div className={cx('flex-1 py-2', navFolded ? 'space-y-2.5 px-3' : 'space-y-4 px-2')}>
          {groups.map((g) => (
            <div key={g} className={cx('space-y-0.5', navFolded && 'flex flex-col items-center')}>
              {navFolded ? (
                <div className="mb-1.5 h-px w-6 bg-line" />
              ) : (
                <div className="px-2 pb-1 text-[11px] font-semibold tracking-wide text-muted uppercase">{g}</div>
              )}
              {(Object.keys(pages) as PageKey[])
                .filter((k) => pages[k].group === g)
                .map((key) => {
                  const Icon = Icons[pages[key].icon]
                  const active = key === page
                  return (
                    <button
                      key={key}
                      onClick={() => setPage(key)}
                      title={navFolded ? pages[key].label : undefined}
                      aria-label={pages[key].label}
                      className={cx(
                        'flex items-center rounded-control text-sm transition-colors',
                        navFolded ? 'size-10 justify-center' : 'w-full gap-2.5 px-2 py-1.5',
                        active ? 'bg-brand-50 font-medium text-brand-700' : 'text-slate-600 hover:bg-slate-50 hover:text-ink',
                      )}
                    >
                      <Icon className={cx('size-[18px]', active ? 'text-brand-700' : 'text-muted')} />
                      {!navFolded && <span className="truncate">{pages[key].label}</span>}
                    </button>
                  )
                })}
            </div>
          ))}
        </div>

        <div
          className={cx(
            'flex items-center gap-2 border-t border-line py-2 text-xs text-muted',
            navFolded ? 'flex-col' : 'pr-2 pl-3',
          )}
        >
          {navFolded ? (
            <a href={docsUrl} target="_blank" rel="noreferrer" title="API docs" className="grid size-8 place-items-center rounded-control hover:bg-brand-50 hover:text-brand-700">
              <Icons.external />
            </a>
          ) : (
            <span className="flex-1 truncate">
              <a href={docsUrl} target="_blank" rel="noreferrer" className="hover:text-brand-700">
                API docs ↗
              </a>
              {' · '}Read-only
            </span>
          )}
          <IconButton
            icon={navFolded ? 'foldRight' : 'foldLeft'}
            label={navFolded ? 'Expand sidebar' : 'Collapse sidebar'}
            onClick={() => setNavFolded(!navFolded)}
          />
        </div>
      </nav>

      <main className="min-w-0 overflow-y-auto p-6">
        <Page />
      </main>

      <QueryInspector folded={inspectorFolded} onToggle={() => setInspectorFolded(!inspectorFolded)} />
    </div>
  )
}
