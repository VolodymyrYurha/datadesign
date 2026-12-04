import { useState } from 'react'
import type { Page, Professor } from '../api/types'
import { PositionBadge, SeniorityScale } from '../components/PositionBadge'
import { roleTone } from '../format'
import { useApi, useDebounced } from '../hooks/useApi'
import { usePersistentState } from '../hooks/usePersistentState'
import { Link, navigate, useLocation, withQueryParam } from '../router'
import { entityPath, fullId, shortId } from '../routes'
import {
  Alert,
  Badge,
  DataTable,
  DbBadge,
  ALL_ROWS,
  DEFAULT_PAGE_SIZE,
  EntityPage,
  FactGrid,
  InfoHint,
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
 * The open modal is in the URL (?open=<id>), and its "Open as page" button goes to /professors/<id> (ProfessorPage below).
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
    cell: (p) => <PositionBadge position={p.position} />,
  },
  { header: 'Courses', sortKey: 'courses', align: 'right', cell: (p) => p.courses.length },
]

export function ProfessorsPage() {
  const [query, setQuery] = useState('')
  const [page, setPage] = useState(1)
  const [size, setSize] = usePersistentState('professors.pageSize', DEFAULT_PAGE_SIZE)
  const [sort, setSort] = usePersistentState<SortState>('professors.sort', DEFAULT_SORT)
  const openShort = useLocation().query.get('open')
  const selectedId = openShort ? fullId('professors', openShort) : null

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
            <InfoHint title="Position colors">
              Positions are colored by seniority, from cold to hot. Sorting by Position follows the same ladder.
              <span className="mt-2 block">
                <SeniorityScale />
              </span>
            </InfoHint>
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
        onRowClick={(p) => navigate(withQueryParam('open', shortId('professors', p.id)))}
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

      <ProfessorModal id={selectedId} />
    </section>
  )
}

/** Loads GET /api/professors/{id}; returns null until the data for this id has arrived. */
function useProfessor(id: string | null) {
  const details = useApi<Professor>(id ? `/api/professors/${encodeURIComponent(id).replace("%3A", ":")}` : null)
  return { data: details.data && details.data.id === id ? details.data : null, error: details.error }
}

/** Peek view over the list. Close = remove ?open from the URL; expand = go to the professor page. */
function ProfessorModal({ id }: { id: string | null }) {
  const { data: p, error } = useProfessor(id)
  return (
    <Modal
      open={id != null}
      size="lg"
      onClose={() => navigate(withQueryParam('open', null))}
      onExpand={id ? () => navigate(entityPath('professors', id)) : undefined}
      title={p ? fullName(p) : 'Loading…'}
      subtitle={p?.position || (p ? 'No position listed' : undefined)}
      badge={<DbBadge db="mongodb" />}
    >
      {error && <Alert tone="danger">Backend error: {error}</Alert>}
      {p && <ProfessorBody p={p} />}
    </Modal>
  )
}

/** /professors/{id}: the same content as the modal, as a page of its own. */
export function ProfessorPage({ id }: { id: string }) {
  const { data: p, error } = useProfessor(fullId('professors', id))
  return (
    <EntityPage
      back={{ to: '/professors', label: 'Professors' }}
      title={p ? fullName(p) : error ? 'Professor not found' : 'Loading…'}
      subtitle={p?.position || (p ? 'No position listed' : undefined)}
      badge={<DbBadge db="mongodb" />}
    >
      {error && <Alert tone="danger">Backend error: {error}</Alert>}
      {p && <ProfessorBody p={p} />}
    </EntityPage>
  )
}

/** Everything we know about one professor. Each course links to its course page. */
function ProfessorBody({ p }: { p: Professor }) {
  return (
    <>
      <Section title="Details">
        <FactGrid
          items={[
            ['First name', p.firstName],
            ['Last name', p.lastName],
            ['Position', <PositionBadge position={p.position} />],
            ['Courses', p.courses.length],
            ['Professor ID', <span className="font-mono text-xs">{p.id}</span>],
            [
              'Link',
              p.profileUrl ? (
                <a href={p.profileUrl} target="_blank" rel="noreferrer" className="font-medium text-brand-700 hover:underline">
                  USI profile ↗
                </a>
              ) : (
                '-'
              ),
            ],
          ]}
        />
      </Section>

      <Section title={`Teaches (${p.courses.length})`}>
        {p.courses.length === 0 ? (
          <span className="text-muted">No courses this year</span>
        ) : (
          <ul className="divide-y divide-line rounded-control border border-line">
            {p.courses.map((c) => (
              <li key={c.courseId} className="flex items-center gap-3 px-3 py-2">
                <Link to={entityPath('courses', c.courseId)} className="flex-1 hover:text-brand-700 hover:underline">
                  {c.title}
                </Link>
                <span className="font-mono text-xs text-muted">{c.courseId}</span>
                <Badge tone={roleTone(c.role)}>{c.role}</Badge>
              </li>
            ))}
          </ul>
        )}
      </Section>
    </>
  )
}
