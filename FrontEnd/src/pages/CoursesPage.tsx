import { useState, type ReactNode } from 'react'
import type { Course, CourseDetails, Page, Program } from '../api/types'
import { CourseChain, chainSummary } from '../components/CourseChain'
import { ChartTitle } from '../components/ChartTitle'
import { GradeChart, medianGrade } from '../components/GradeChart'
import { PositionBadge } from '../components/PositionBadge'
import {
  formatEcts,
  includeTone,
  languageInfo,
  languageLabel,
  levelsLabel,
  programLabel,
  roleTone,
  semesterInfo,
  semesterLabel,
} from '../format'
import { useApi, useDebounced } from '../hooks/useApi'
import { usePersistentState } from '../hooks/usePersistentState'
import { Link, navigate, useLocation, withQueryParam } from '../router'
import { entityPath, fullId, shortId } from '../routes'
import {
  ALL_ROWS,
  Alert,
  Badge,
  DataTable,
  DbBadge,
  DEFAULT_PAGE_SIZE,
  EntityPage,
  FactGrid,
  FilterChips,
  Icons,
  InfoHint,
  Modal,
  PageHeader,
  Pagination,
  SearchInput,
  Section,
  Select,
  type Column,
  type SortState,
} from '../ui'

/**
 * Courses: list (MongoDB) -> click a row -> details modal (MongoDB + Neo4j) -> "Open as page" -> /courses/{id}.
 *
 * GET /api/courses?q=&fullText=&semester=&programId=&page=&size=&sort=&order=  ->  Page<Course>
 * GET /api/courses/{id}  ->  CourseDetails: the record ($lookup of program levels), the prerequisite chain and
 *                            what it unlocks (Neo4j REQUIRES*1..10), and the students' results (Mongo $unwind/$group/$bucket).
 * GET /api/programs?size=0  ->  the Program filter options.
 *
 * The open modal is in the URL (?open=35265626), so Back closes it and a link to it can be shared.
 */

type SemesterFilter = 'all' | 'fall' | 'spring'
const DEFAULT_SORT: SortState = { key: 'title', dir: 'asc' }

const columns: Column<Course>[] = [
  { header: 'Course', sortKey: 'title', cell: (c) => <span className="font-medium">{c.title}</span> },
  {
    header: 'Semester',
    sortKey: 'semester',
    cell: (c) => (
      <span className="text-base leading-none" title={semesterInfo(c.semester).hint} aria-label={semesterInfo(c.semester).label}>
        {semesterLabel(c.semester)}
      </span>
    ),
  },
  { header: 'ECTS', sortKey: 'ects', align: 'right', cell: (c) => <span className="tabular-nums">{formatEcts(c.ects)}</span> },
  {
    header: 'Lang',
    sortKey: 'language',
    cell: (c) => (
      <span title={languageInfo(c.language).name} className="text-base leading-none">
        {languageInfo(c.language).flag}
      </span>
    ),
  },
  {
    header: 'Professors',
    sortKey: 'professors',
    cell: (c) =>
      c.professors.length === 0 ? (
        <span className="text-muted">-</span>
      ) : (
        <span className="block max-w-xs truncate text-muted" title={c.professors.map((p) => p.name).join(', ')}>
          {c.professors[0].name}
          {c.professors.length > 1 && <span className="text-slate-400"> +{c.professors.length - 1}</span>}
        </span>
      ),
  },
]

export function CoursesPage() {
  const location = useLocation()
  const [query, setQuery] = useState('')
  const [fullText, setFullText] = usePersistentState('courses.fullText', false)
  const [semester, setSemester] = usePersistentState<SemesterFilter>('courses.semester', 'all')
  const [programId, setProgramId] = usePersistentState('courses.programId', '')
  const [page, setPage] = useState(1)
  const [size, setSize] = usePersistentState('courses.pageSize', DEFAULT_PAGE_SIZE)
  const [sort, setSort] = usePersistentState<SortState>('courses.sort', DEFAULT_SORT)

  const openShort = location.query.get('open')
  const openId = openShort ? fullId('courses', openShort) : null

  const q = useDebounced(query.trim())
  const params = new URLSearchParams({ page: String(page), size: String(size), sort: sort.key, order: sort.dir })
  if (q) params.set('q', q)
  if (q && fullText) params.set('fullText', 'true')
  if (semester !== 'all') params.set('semester', semester)
  if (programId) params.set('programId', programId)
  const list = useApi<Page<Course>>(`/api/courses?${params}`)
  const programs = useApi<Page<Program>>('/api/programs?size=0')
  const result = list.data

  // Any filter change starts again from page 1.
  const refilter = <T,>(set: (v: T) => void) => (v: T) => {
    set(v)
    setPage(1)
  }
  const goTo = (value: number) => {
    setPage(value)
    document.querySelector('main')?.scrollTo({ top: 0 })
  }

  return (
    <section className="flex h-full flex-col gap-4">
      <PageHeader
        title="Courses"
        meta={
          <>
            <DbBadge db="mongodb" />
            <span>{result ? `${result.total} found` : 'Loading…'}</span>
          </>
        }
        actions={
          <div className="w-full max-w-md min-w-48">
            <SearchInput
              value={query}
              onChange={refilter(setQuery)}
              placeholder={fullText ? 'Search titles, descriptions and objectives' : 'Search by title'}
              toggles={[
                {
                  icon: <Icons.description className="size-4" />,
                  label: 'Also search descriptions and objectives (MongoDB $text)',
                  active: fullText,
                  onChange: refilter(setFullText),
                },
              ]}
            />
          </div>
        }
      />

      <div className="flex flex-wrap items-center gap-3">
        <FilterChips<SemesterFilter>
          label="Semester"
          value={semester}
          onChange={refilter(setSemester)}
          options={[
            { key: 'all', label: 'All semesters' },
            { key: 'fall', label: semesterLabel('fall'), title: semesterInfo('fall').hint },
            { key: 'spring', label: semesterLabel('spring'), title: semesterInfo('spring').hint },
          ]}
        />
        <Select
          className="ml-auto w-full max-w-80"
          label="Program"
          value={programId}
          onChange={refilter(setProgramId)}
          options={[
            { value: '', label: 'All programs' },
            ...(programs.data?.items ?? []).map((p) => ({ value: p.id, label: programLabel(p.name, p.level) })),
          ]}
        />
      </div>

      {list.error && <Alert tone="danger">Backend error: {list.error}</Alert>}

      <DataTable
        columns={columns}
        rows={list.error ? [] : (result?.items ?? null)}
        rowKey={(c) => c.id}
        selectedKey={openId}
        onRowClick={(c) => navigate(withQueryParam('open', shortId('courses', c.id)))}
        empty="No courses match these filters"
        fill
        fitRows={size === ALL_ROWS ? DEFAULT_PAGE_SIZE : Math.min(size, DEFAULT_PAGE_SIZE)}
        sort={sort}
        onSortChange={refilter(setSort)}
        footer={
          result && result.total > 0 ? (
            <Pagination
              page={result.page}
              size={result.size}
              total={result.total}
              totalPages={result.totalPages}
              onPageChange={goTo}
              onSizeChange={refilter(setSize)}
            />
          ) : undefined
        }
      />

      <CourseModal id={openId} />
    </section>
  )
}

/** Loads GET /api/courses/{id}; returns null until the data for this id has arrived. */
function useCourse(id: string | null) {
  const details = useApi<CourseDetails>(id ? `/api/courses/${encodeURIComponent(id).replace("%3A", ":")}` : null)
  const data = details.data && details.data.course.id === id ? details.data : null
  return { data, error: details.error }
}

/** "6 ECTS · ❄️ Fall · 🇬🇧 English · Master" */
function courseSubtitle(d: CourseDetails) {
  const c = d.course
  return [`${formatEcts(c.ects)} ECTS`, semesterLabel(c.semester), languageLabel(c.language), levelsLabel(c.programs.map((p) => p.level))].join(' · ')
}

const badges = (
  <>
    <DbBadge db="mongodb" />
    <DbBadge db="neo4j" />
  </>
)

/** Peek view over the list. Close = remove ?open from the URL; expand = go to the course page. */
function CourseModal({ id }: { id: string | null }) {
  const { data, error } = useCourse(id)
  return (
    <Modal
      open={id != null}
      size="lg"
      onClose={() => navigate(withQueryParam('open', null))}
      onExpand={id ? () => navigate(entityPath('courses', id)) : undefined}
      title={data ? data.course.title : 'Loading…'}
      subtitle={data ? courseSubtitle(data) : undefined}
      badge={badges}
    >
      {error && <Alert tone="danger">Backend error: {error}</Alert>}
      {data && <CourseBody d={data} />}
    </Modal>
  )
}

/** /courses/{id}: the same content as the modal, as a page of its own. */
export function CoursePage({ id }: { id: string }) {
  const courseId = fullId('courses', id)
  const { data, error } = useCourse(courseId)
  return (
    <EntityPage
      back={{ to: '/courses', label: 'Courses' }}
      title={data ? data.course.title : error ? 'Course not found' : 'Loading…'}
      subtitle={data ? courseSubtitle(data) : undefined}
      badge={badges}
    >
      {error && <Alert tone="danger">Backend error: {error}</Alert>}
      {data && <CourseBody d={data} full />}
    </EntityPage>
  )
}

/** Everything we know about a course. `full` adds the long texts (objectives, exam). */
function CourseBody({ d, full = false }: { d: CourseDetails; full?: boolean }) {
  const c = d.course
  const s = d.stats
  const graded = s.passed + s.failed
  const median = medianGrade(s.grades)
  return (
    <>
      <Section title="Details">
        <FactGrid
          items={[
            ['Semester', <span title={semesterInfo(c.semester).hint} aria-label={semesterInfo(c.semester).label}>{semesterLabel(c.semester)}</span>],
            ['ECTS', formatEcts(c.ects)],
            ['Language', languageLabel(c.language)],
            ['Level', levelsLabel(c.programs.map((p) => p.level))],
            ['Course ID', <span className="font-mono text-xs">{c.id}</span>],
            [
              'Link',
              c.url ? (
                <a href={c.url} target="_blank" rel="noreferrer" className="font-medium text-brand-700 hover:underline">
                  search.usi.ch ↗
                </a>
              ) : (
                '-'
              ),
            ],
          ]}
        />
      </Section>

      {c.description && (
        <Section title="About">
          <p className={full ? '' : 'line-clamp-4'}>{c.description}</p>
        </Section>
      )}
      {full && c.objectives && (
        <Section title="Objectives">
          <p>{c.objectives}</p>
        </Section>
      )}
      {full && c.examInfo && (
        <Section title="Exam">
          <p>{c.examInfo}</p>
        </Section>
      )}

      <Section title={`Taught by (${c.professors.length})`}>
        {c.professors.length === 0 ? (
          <span className="text-muted">Nobody listed this year</span>
        ) : (
          <ul className="divide-y divide-line rounded-control border border-line">
            {c.professors.map((p) => (
              <li key={p.professorId} className="flex items-center gap-3 px-3 py-2">
                <Link to={entityPath('professors', p.professorId)} className="flex-1 hover:text-brand-700 hover:underline">
                  {p.name}
                </Link>
                <PositionBadge position={p.position} />
                <Badge tone={roleTone(p.role)}>{p.role}</Badge>
              </li>
            ))}
          </ul>
        )}
      </Section>

      <Section title={`In programs (${c.programs.length})`}>
        <ul className="divide-y divide-line rounded-control border border-line">
          {c.programs.map((p) => (
            <li key={p.programId} className="flex items-center gap-3 px-3 py-2">
              <Link to={entityPath('programs', p.programId)} className="flex-1 hover:text-brand-700 hover:underline">
                {programLabel(p.name, p.level)}
              </Link>
              {p.studyYear != null && <span className="text-xs text-muted">Year {p.studyYear}</span>}
              <Badge tone={includeTone(p.type)}>{p.type}</Badge>
            </li>
          ))}
        </ul>
      </Section>

      <Section title="Prerequisites" badge={<DbBadge db="neo4j" />}>
        {d.prerequisites.length === 0 ? (
          <span className="text-muted">None: it can be taken first</span>
        ) : (
          <>
            <CourseChain steps={d.prerequisites} current={c} direction="before" />
            <p className="mt-2 text-xs text-muted">{chainSummary(d.prerequisites)} · from Neo4j REQUIRES*1..</p>
          </>
        )}
      </Section>

      <Section title="Unlocks" badge={<DbBadge db="neo4j" />}>
        {d.unlocks.length === 0 ? (
          <span className="text-muted">No course requires it</span>
        ) : (
          <>
            <CourseChain steps={d.unlocks} current={c} direction="after" />
            <p className="mt-2 text-xs text-muted">{chainSummary(d.unlocks)} · courses that need it first</p>
          </>
        )}
      </Section>

      <Section
        title="Student results"
        badge={
          <span className="flex items-center gap-2">
            <DbBadge db="mongodb" />
            <InfoHint title="How to read this">
              Swiss scale 1 to 6, in 0.25 steps; 4.0 is the lowest pass. One point per possible grade, hover the chart
              for the exact count. MongoDB: $unwind students.courses, then $group by grade.
            </InfoHint>
          </span>
        }
      >
        {s.students === 0 ? (
          <span className="text-muted">No student has taken it yet</span>
        ) : (
          <div className="space-y-4">
            <div className="grid gap-3 sm:grid-cols-3">
              <StatTile label="Students" value={s.students} hint={`${s.enrolled} enrolled now`} />
              <StatTile
                label="Pass rate"
                value={graded ? `${Math.round((s.passed / graded) * 100)}%` : '-'}
                hint={`${s.passed} of ${graded} graded`}
              />
              <StatTile
                label="Average grade"
                value={s.averageGrade?.toFixed(2) ?? '-'}
                hint={median != null ? `median ${median.toFixed(2).replace(/0$/, '')}` : undefined}
              />
            </div>
            {s.grades.length > 0 && (
              <div>
                <ChartTitle title="Grade distribution" subtitle={`${graded} graded students · dashed line = pass (4.0)`} />
                <GradeChart grades={s.grades} />
              </div>
            )}
          </div>
        )}
      </Section>
    </>
  )
}

/** Small stat tile of the "Student results" section: label, big value, muted hint. */
function StatTile({ label, value, hint }: { label: string; value: ReactNode; hint?: string }) {
  return (
    <div className="rounded-control bg-canvas px-3 py-2.5">
      <div className="text-xs text-muted">{label}</div>
      <div className="text-lg font-semibold tabular-nums">{value}</div>
      {hint && <div className="text-xs text-muted">{hint}</div>}
    </div>
  )
}
