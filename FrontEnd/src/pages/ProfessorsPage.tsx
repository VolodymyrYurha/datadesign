import { useState } from 'react'
import type { Professor } from '../api/types'
import { useApi, useDebounced } from '../hooks/useApi'
import { Alert, Badge, DataTable, DbBadge, DetailsPanel, EmptyState, PageHeader, SearchInput, Section, type Column } from '../ui'

/**
 * Reference feature: copy this page for courses, students, programs.
 * Pattern: PageHeader + SearchInput -> DataTable -> DetailsPanel, all reads through useApi
 * (so the query inspector shows every Mongo query).
 * GET /api/professors?q=...  ->  ProfessorController -> ProfessorService -> MongoProfessorRepository.
 */
const columns: Column<Professor>[] = [
  { header: 'Name', cell: (p) => <span className="font-medium">{p.lastName}, {p.firstName}</span> },
  {
    header: 'Position',
    cell: (p) => (
      <span className="block max-w-xs truncate text-muted" title={p.position ?? ''}>
        {p.position || '-'}
      </span>
    ),
  },
  { header: 'Courses', align: 'right', cell: (p) => p.courses.length },
]

export function ProfessorsPage() {
  const [query, setQuery] = useState('')
  const [selectedId, setSelectedId] = useState<string | null>(null)

  const q = useDebounced(query.trim())
  const list = useApi<Professor[]>(`/api/professors${q ? `?q=${encodeURIComponent(q)}` : ''}`)
  const details = useApi<Professor>(selectedId ? `/api/professors/${encodeURIComponent(selectedId)}` : null)
  const selected = details.data

  return (
    <section className="space-y-4">
      <PageHeader
        title="Professors"
        meta={
          <>
            <DbBadge db="mongodb" />
            <span>{list.data ? `${list.data.length} found` : 'Loading…'}</span>
          </>
        }
      />

      <SearchInput value={query} onChange={setQuery} placeholder="Search by first or last name" />

      {list.error && <Alert tone="danger">Backend error: {list.error}</Alert>}

      <div className="grid gap-6 lg:grid-cols-[1fr_300px]">
        <DataTable
          columns={columns}
          rows={list.error ? [] : list.data}
          rowKey={(p) => p.id}
          selectedKey={selectedId}
          onRowClick={(p) => setSelectedId(p.id)}
          empty="No professors match this search"
        />

        {selected ? (
          <DetailsPanel
            title={`${selected.firstName} ${selected.lastName}`}
            subtitle={selected.position || 'No position listed'}
            badge={<DbBadge db="mongodb" />}
            onClose={() => setSelectedId(null)}
          >
            {selected.profileUrl && (
              <a href={selected.profileUrl} target="_blank" rel="noreferrer" className="inline-block font-medium text-brand-700 hover:underline">
                USI profile ↗
              </a>
            )}
            <Section title={`Teaches (${selected.courses.length})`}>
              <ul className="divide-y divide-line">
                {selected.courses.map((c) => (
                  <li key={c.courseId} className="flex items-center justify-between gap-2 py-1.5">
                    <span>{c.title}</span>
                    <Badge tone={c.role === 'director' ? 'brand' : 'neutral'}>{c.role}</Badge>
                  </li>
                ))}
              </ul>
            </Section>
          </DetailsPanel>
        ) : (
          <div className="h-fit rounded-card border border-dashed border-line bg-surface">
            <EmptyState title="No professor selected">Click a row to see their courses.</EmptyState>
          </div>
        )}
      </div>
    </section>
  )
}
