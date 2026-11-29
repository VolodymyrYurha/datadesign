import { useState } from 'react'
import type { Page, Professor } from '../api/types'
import { useApi, useDebounced } from '../hooks/useApi'
import { usePersistentState } from '../hooks/usePersistentState'
import {
  Alert,
  Badge,
  DataTable,
  DbBadge,
  ALL_ROWS,
  DEFAULT_PAGE_SIZE,
  InfoGrid,
  Modal,
  PageHeader,
  Pagination,
  SearchInput,
  Section,
  type Column,
  type SortState,
} from '../ui'

/**
 * Reference feature: copy this page for courses, students, programs.
 * Pattern: PageHeader (title + SearchInput on one row) -> full-height DataTable with a Pagination footer -> click a row -> details Modal.
 * All reads go through useApi, so the query inspector shows every Mongo query.
 * Click a header to sort (server-side, so it works across pages). size=0 is "All".
 * GET /api/professors?q=...&page=1&size=20&sort=name&order=asc  ->  Page<Professor>  ->  ProfessorController -> ProfessorService -> MongoProfessorRepository.
 */

/** "Marco Brambilla": first name, then last name, no comma. */
const fullName = (p: Professor) => `${p.firstName} ${p.lastName}`.trim()

const DEFAULT_SORT: SortState = { key: 'name', dir: 'asc' }

const columns: Column<Professor>[] = [
  { header: 'Name', sortKey: 'name', cell: (p) => <span className="font-medium">{fullName(p)}</span> },
  {
    header: 'Position',
    sortKey: 'position',
    cell: (p) => (
      <span className="block max-w-md truncate text-muted" title={p.position ?? ''}>
        {p.position || '-'}
      </span>
    ),
  },
  { header: 'Courses', sortKey: 'courses', align: 'right', cell: (p) => p.courses.length },
]

export function ProfessorsPage() {
  const [query, setQuery] = useState('')
  const [page, setPage] = useState(1)
  const [size, setSize] = usePersistentState('professors.pageSize', DEFAULT_PAGE_SIZE)
  const [sort, setSort] = usePersistentState<SortState>('professors.sort', DEFAULT_SORT)
  const [selectedId, setSelectedId] = useState<string | null>(null)

  const q = useDebounced(query.trim())
  const params = new URLSearchParams({ page: String(page), size: String(size), sort: sort.key, order: sort.dir })
  if (q) params.set('q', q)
  const list = useApi<Page<Professor>>(`/api/professors?${params}`)
  const result = list.data

  // A new search or page size starts again from page 1.
  const search = (value: string) => {
    setQuery(value)
    setPage(1)
  }
  const goTo = (value: number) => {
    setPage(value)
    document.querySelector('main')?.scrollTo({ top: 0 })
  }
  const changeSize = (value: number) => {
    setSize(value)
    setPage(1)
  }
  const changeSort = (value: SortState) => {
    setSort(value)
    setPage(1)
  }

  return (
    <section className="flex h-full flex-col gap-4">
      <PageHeader
        title="Professors"
        meta={
          <>
            <DbBadge db="mongodb" />
            <span>{result ? `${result.total} found` : 'Loading…'}</span>
          </>
        }
        actions={
          <div className="w-full max-w-80 min-w-48">
            <SearchInput value={query} onChange={search} placeholder="Search by first or last name" />
          </div>
        }
      />

      {list.error && <Alert tone="danger">Backend error: {list.error}</Alert>}

      <DataTable
        columns={columns}
        rows={list.error ? [] : (result?.items ?? null)}
        rowKey={(p) => p.id}
        selectedKey={selectedId}
        onRowClick={(p) => setSelectedId(p.id)}
        empty="No professors match this search"
        fill
        fitRows={size === ALL_ROWS ? DEFAULT_PAGE_SIZE : Math.min(size, DEFAULT_PAGE_SIZE)}
        sort={sort}
        onSortChange={changeSort}
        footer={
          result && result.total > 0 ? (
            <Pagination
              page={result.page}
              size={result.size}
              total={result.total}
              totalPages={result.totalPages}
              onPageChange={goTo}
              onSizeChange={changeSize}
            />
          ) : undefined
        }
      />

      <ProfessorModal id={selectedId} onClose={() => setSelectedId(null)} />
    </section>
  )
}

/** Everything we know about one professor. Loads GET /api/professors/{id} when opened. */
function ProfessorModal({ id, onClose }: { id: string | null; onClose: () => void }) {
  const details = useApi<Professor>(id ? `/api/professors/${encodeURIComponent(id)}` : null)
  const p = details.data && details.data.id === id ? details.data : null

  return (
    <Modal
      open={id != null}
      size="lg"
      onClose={onClose}
      title={p ? fullName(p) : 'Loading…'}
      subtitle={p?.position || (p ? 'No position listed' : undefined)}
      badge={<DbBadge db="mongodb" />}
    >
      {details.error && <Alert tone="danger">Backend error: {details.error}</Alert>}
      {p && (
        <>
          <Section title="Details">
            <InfoGrid
              items={[
                ['First name', p.firstName],
                ['Last name', p.lastName],
                ['Position', p.position || '-'],
                ['ID', <span className="font-mono text-xs">{p.id}</span>],
              ]}
            />
          </Section>

          <Section title="Links">
            {p.profileUrl ? (
              <a
                href={p.profileUrl}
                target="_blank"
                rel="noreferrer"
                className="inline-flex items-center gap-1 font-medium text-brand-700 hover:underline"
              >
                USI profile ↗
              </a>
            ) : (
              <span className="text-muted">No links yet</span>
            )}
          </Section>

          <Section title={`Teaches (${p.courses.length})`}>
            {p.courses.length === 0 ? (
              <span className="text-muted">No courses this year</span>
            ) : (
              <ul className="divide-y divide-line rounded-control border border-line">
                {p.courses.map((c) => (
                  <li key={c.courseId} className="flex items-center gap-3 px-3 py-2">
                    <span className="flex-1">{c.title}</span>
                    <span className="font-mono text-xs text-muted">{c.courseId}</span>
                    <Badge tone={c.role === 'director' ? 'brand' : 'neutral'}>{c.role}</Badge>
                  </li>
                ))}
              </ul>
            )}
          </Section>
        </>
      )}
    </Modal>
  )
}
