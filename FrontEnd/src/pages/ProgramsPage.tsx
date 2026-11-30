import { useState, type ReactNode } from 'react'
import type { Page, Program, ProgramCourse, ProgramDetails, ProgramPrerequisite } from '../api/types'
import { CohortChart } from '../components/CohortChart'
import { ChartTitle } from '../components/ChartTitle'
import { GradeChart, medianGrade } from '../components/GradeChart'
import { formatEcts, includeTone, languageInfo, languageLabel, roleTone, semesterInfo, semesterLabel } from '../format'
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
  InfoHint,
  Modal,
  PageHeader,
  Pagination,
  SearchInput,
  Section,
  Tabs,
  type Column,
  type OutlineItem,
  type SortState,
  type Tone,
} from '../ui'

/**
 * Programs: list (MongoDB) -> click a row -> details modal (MongoDB + Neo4j) -> "Open as page" -> /programs/{id}.
 *
 * GET /api/programs?q=&level=&page=&size=&sort=&order=  ->  Page<Program> with course and student counts
 *                                                           ($size/$filter over the embedded courses, $lookup count of students)
 * GET /api/programs/{id}  ->  ProgramDetails: the record, the curriculum (from the courses side), the students' results
 *                             ($facet), and from Neo4j the prerequisite edges, the teaching staff and the overlapping programs.
 *
 * The open modal is in the URL (?open=54), so Back closes it and a link to it can be shared.
 */

type LevelFilter = 'all' | 'bachelor' | 'master'
const DEFAULT_SORT: SortState = { key: 'name', dir: 'asc' }

const levelTone = (level: string | null | undefined): Tone => (level === 'master' ? 'brand' : 'neutral')
const capitalize = (s: string | null | undefined) => (s ? s[0].toUpperCase() + s.slice(1) : '-')

/** 4 semesters -> "2 years"; 3 -> "1.5 years". */
function durationLabel(semesters: number | null | undefined) {
  if (semesters == null) return '-'
  const years = semesters / 2
  return `${years} ${years === 1 ? 'year' : 'years'}`
}

/** Course count with the compulsory / elective split one hover away. */
function CourseCount({ p }: { p: Program }) {
  return (
    <span className="tabular-nums" title={`${p.compulsoryCount ?? 0} compulsory · ${p.electiveCount ?? 0} elective`}>
      {p.courseCount ?? '-'}
    </span>
  )
}

const columns: Column<Program>[] = [
  { header: 'Program', sortKey: 'name', cell: (p) => <span className="font-medium">{p.name}</span> },
  { header: 'Level', sortKey: 'level', cell: (p) => <Badge tone={levelTone(p.level)}>{capitalize(p.level)}</Badge> },
  {
    header: 'Duration',
    sortKey: 'duration',
    cell: (p) => <span title={`${p.durationSemesters ?? '-'} semesters`}>{durationLabel(p.durationSemesters)}</span>,
  },
  { header: 'ECTS', sortKey: 'ects', align: 'right', cell: (p) => <span className="tabular-nums">{p.ects ?? '-'}</span> },
  {
    header: 'Lang',
    cell: (p) => (
      <span title={languageInfo(p.language).name} className="text-base leading-none">
        {languageInfo(p.language).flag}
      </span>
    ),
  },
  { header: 'Courses', sortKey: 'courses', align: 'right', cell: (p) => <CourseCount p={p} /> },
  { header: 'Students', sortKey: 'students', align: 'right', cell: (p) => <span className="tabular-nums">{p.studentCount ?? '-'}</span> },
]

export function ProgramsPage() {
  const location = useLocation()
  const [query, setQuery] = useState('')
  const [level, setLevel] = usePersistentState<LevelFilter>('programs.level', 'all')
  const [page, setPage] = useState(1)
  const [size, setSize] = usePersistentState('programs.pageSize', DEFAULT_PAGE_SIZE)
  const [sort, setSort] = usePersistentState<SortState>('programs.sort', DEFAULT_SORT)

  const openShort = location.query.get('open')
  const openId = openShort ? fullId('programs', openShort) : null

  const q = useDebounced(query.trim())
  const params = new URLSearchParams({ page: String(page), size: String(size), sort: sort.key, order: sort.dir })
  if (q) params.set('q', q)
  if (level !== 'all') params.set('level', level)
  const list = useApi<Page<Program>>(`/api/programs?${params}`)
  const result = list.data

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
        title="Programs"
        meta={
          <>
            <DbBadge db="mongodb" />
            <span>{result ? `${result.total} found` : 'Loading…'}</span>
          </>
        }
        actions={
          <div className="w-full max-w-md min-w-48">
            <SearchInput value={query} onChange={refilter(setQuery)} placeholder="Search by name" />
          </div>
        }
      />

      <FilterChips<LevelFilter>
        label="Level"
        value={level}
        onChange={refilter(setLevel)}
        options={[
          { key: 'all', label: 'All levels' },
          { key: 'bachelor', label: 'Bachelor' },
          { key: 'master', label: 'Master' },
        ]}
      />

      {list.error && <Alert tone="danger">Backend error: {list.error}</Alert>}

      <DataTable
        columns={columns}
        rows={list.error ? [] : (result?.items ?? null)}
        rowKey={(p) => p.id}
        selectedKey={openId}
        onRowClick={(p) => navigate(withQueryParam('open', shortId('programs', p.id)))}
        empty="No programs match these filters"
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

      <ProgramModal id={openId} />
    </section>
  )
}

/** Loads GET /api/programs/{id}; returns null until the data for this id has arrived. */
function useProgram(id: string | null) {
  const details = useApi<ProgramDetails>(id ? `/api/programs/${encodeURIComponent(id).replace('%3A', ':')}` : null)
  const data = details.data && details.data.program.id === id ? details.data : null
  return { data, error: details.error }
}

/** "Master · 2 years · 120 ECTS · 🇬🇧 English" */
function programSubtitle(p: Program) {
  return [capitalize(p.level), durationLabel(p.durationSemesters), `${p.ects ?? '-'} ECTS`, languageLabel(p.language)].join(' · ')
}

const badges = (
  <>
    <DbBadge db="mongodb" />
    <DbBadge db="neo4j" />
  </>
)

/** Peek view over the list. Close = remove ?open from the URL; expand = go to the program page. */
function ProgramModal({ id }: { id: string | null }) {
  const { data, error } = useProgram(id)
  return (
    <Modal
      open={id != null}
      size="lg"
      onClose={() => navigate(withQueryParam('open', null))}
      onExpand={id ? () => navigate(entityPath('programs', id)) : undefined}
      title={data ? data.program.name : 'Loading…'}
      subtitle={data ? programSubtitle(data.program) : undefined}
      badge={badges}
    >
      {error && <Alert tone="danger">Backend error: {error}</Alert>}
      {data && <ProgramBody d={data} />}
    </Modal>
  )
}

/** /programs/{id}: the same content as the modal, as a page of its own. */
export function ProgramPage({ id }: { id: string }) {
  const programId = fullId('programs', id)
  const { data, error } = useProgram(programId)
  return (
    <EntityPage
      outline={data ? programOutline(data) : undefined}
      back={{ to: '/programs', label: 'Programs' }}
      title={data ? data.program.name : error ? 'Program not found' : 'Loading…'}
      subtitle={data ? programSubtitle(data.program) : undefined}
      badge={badges}
    >
      {error && <Alert tone="danger">Backend error: {error}</Alert>}
      {data && <ProgramBody d={data} full />}
    </EntityPage>
  )
}

/** The sections of ProgramBody, in order, for the outline on the left of the program page. */
function programOutline(d: ProgramDetails): OutlineItem[] {
  return [
    { id: 'details', label: 'Details' },
    ...(d.program.description ? [{ id: 'about', label: 'About' }] : []),
    { id: 'students', label: 'Students' },
    { id: 'curriculum', label: 'Curriculum' },
    { id: 'prerequisites', label: 'Prerequisites' },
    { id: 'staff', label: 'Teaching staff' },
    { id: 'overlaps', label: 'Shared courses' },
  ]
}

/** How many professors the modal lists before pointing to the full page. */
const STAFF_PREVIEW = 8

/** Everything we know about a program. `full` shows the whole description and the whole teaching staff. */
function ProgramBody({ d, full = false }: { d: ProgramDetails; full?: boolean }) {
  const p = d.program
  const s = d.stats
  const graded = s.passed + s.failed
  const median = medianGrade(s.grades)
  const staff = full ? d.professors : d.professors.slice(0, STAFF_PREVIEW)
  return (
    <>
      <Section id="details" title="Details">
        <FactGrid
          items={[
            ['Level', <Badge tone={levelTone(p.level)}>{capitalize(p.level)}</Badge>],
            ['Duration', `${durationLabel(p.durationSemesters)} · ${p.durationSemesters ?? '-'} semesters`],
            ['ECTS', p.ects ?? '-'],
            ['Language', languageLabel(p.language)],
            [
              'Courses',
              <span className="tabular-nums">
                {p.courseCount ?? 0}
                <span className="ml-1.5 text-xs">
                  <span className="text-danger">{p.compulsoryCount ?? 0} compulsory</span>
                  <span className="text-muted"> · </span>
                  <span className="text-brand-700">{p.electiveCount ?? 0} elective</span>
                </span>
              </span>,
            ],
            ['Program ID', <span className="font-mono text-xs">{p.id}</span>],
          ]}
        />
      </Section>

      {p.description && (
        <Section id="about" title="About">
          <p className={full ? '' : 'line-clamp-4'}>{p.description}</p>
        </Section>
      )}

      <Section
        id="students"
        title="Students"
        badge={
          <span className="flex items-center gap-2">
            <DbBadge db="mongodb" />
            <InfoHint title="How to read this">
              Students enrolled in the program and every graded exam they took (any course). Swiss scale 1 to 6, 4.0 is
              the lowest pass. MongoDB: one $facet over the program's students: status counts, cohorts by start year,
              and $unwind of their courses for the results.
            </InfoHint>
          </span>
        }
      >
        {s.students === 0 ? (
          <span className="text-muted">Nobody is enrolled</span>
        ) : (
          <div className="space-y-4">
            <div className="grid gap-3 sm:grid-cols-3">
              <StatTile label="Students" value={s.students} hint={`${s.active} active · ${s.graduated} graduated`} />
              <StatTile
                label="Pass rate"
                value={graded ? `${Math.round((s.passed / graded) * 100)}%` : '-'}
                hint={`${s.passed} of ${graded} exams`}
              />
              <StatTile
                label="Average grade"
                value={s.averageGrade?.toFixed(2) ?? '-'}
                hint={median != null ? `median ${median.toFixed(2).replace(/0$/, '')}` : undefined}
              />
            </div>
            {s.cohorts.length > 0 && (
              <div>
                <ChartTitle title="Students by start year" subtitle={`${s.cohorts.length} cohorts · ${s.students} students`} />
                <CohortChart cohorts={s.cohorts} />
              </div>
            )}
            {s.grades.length > 0 && (
              <div>
                <ChartTitle title="Grade distribution" subtitle={`${graded} graded exams · dashed line = pass (4.0)`} />
                <GradeChart grades={s.grades} />
              </div>
            )}
          </div>
        )}
      </Section>

      <Section id="curriculum" title={`Curriculum (${d.curriculum.length})`} badge={<DbBadge db="mongodb" />}>
        <Curriculum courses={d.curriculum} />
      </Section>

      <Section
        id="prerequisites"
        title="Prerequisite structure"
        badge={
          <span className="flex items-center gap-2">
            <DbBadge db="neo4j" />
            <InfoHint title="Prerequisite structure">
              Every REQUIRES edge that starts at a course of this program. A gray course is not part of the program: the
              student has to take it elsewhere first. Neo4j: (Program)-[:INCLUDES]-&gt;(Course)-[:REQUIRES]-&gt;(Course),
              with an OPTIONAL MATCH back to the program.
            </InfoHint>
          </span>
        }
      >
        <PrerequisiteList edges={d.prerequisites} courses={d.curriculum.length} />
      </Section>

      <Section
        id="staff"
        title={`Teaching staff (${d.professors.length})`}
        badge={
          <span className="flex items-center gap-2">
            <DbBadge db="neo4j" />
            <InfoHint title="Teaching staff">
              Everyone who teaches at least one course of the program, most courses first. Neo4j:
              (Program)-[:INCLUDES]-&gt;(Course)&lt;-[:TEACHES]-(Professor), grouped per professor.
            </InfoHint>
          </span>
        }
      >
        {d.professors.length === 0 ? (
          <span className="text-muted">Nobody listed this year</span>
        ) : (
          <>
            <ul className="grid overflow-hidden rounded-control border border-line sm:grid-cols-2">
              {staff.map((t) => (
                <li key={t.professorId} className="flex items-center gap-2 border-b border-line px-3 py-2">
                  <Link to={entityPath('professors', t.professorId)} className="min-w-0 flex-1 truncate hover:text-brand-700 hover:underline">
                    {t.name}
                  </Link>
                  {t.roles.map((r) => (
                    <Badge key={r} tone={roleTone(r)}>
                      {r}
                    </Badge>
                  ))}
                  <span className="w-16 text-right text-xs text-muted tabular-nums">
                    {t.courses} {t.courses === 1 ? 'course' : 'courses'}
                  </span>
                </li>
              ))}
            </ul>
            {!full && d.professors.length > STAFF_PREVIEW && (
              <Link to={entityPath('programs', p.id)} className="mt-2 inline-block text-xs font-medium text-brand-700 hover:underline">
                +{d.professors.length - STAFF_PREVIEW} more on the program page →
              </Link>
            )}
          </>
        )}
      </Section>

      <Section
        id="overlaps"
        title="Shares courses with"
        badge={
          <span className="flex items-center gap-2">
            <DbBadge db="neo4j" />
            <InfoHint title="Overlapping programs">
              Other programs that include some of the same courses. Neo4j: (Program)-[:INCLUDES]-&gt;(Course)&lt;-[:INCLUDES]-(other
              Program), counted per program.
            </InfoHint>
          </span>
        }
      >
        {d.overlaps.length === 0 ? (
          <span className="text-muted">No course is shared with another program</span>
        ) : (
          <ul className="divide-y divide-line rounded-control border border-line">
            {d.overlaps.map((o) => (
              <li key={o.programId} className="flex items-center gap-3 px-3 py-2">
                <Link to={entityPath('programs', o.programId)} className="min-w-0 flex-1 truncate hover:text-brand-700 hover:underline">
                  {o.name}
                </Link>
                <div className="hidden h-1.5 w-32 overflow-hidden rounded-full bg-slate-100 sm:block" aria-hidden>
                  <div
                    className="h-full rounded-full bg-brand-500"
                    style={{ width: `${Math.min(100, (o.sharedCourses / Math.max(1, d.curriculum.length)) * 100)}%` }}
                  />
                </div>
                <span className="w-24 text-right text-xs text-muted tabular-nums">
                  {o.sharedCourses} shared
                </span>
              </li>
            ))}
          </ul>
        )}
      </Section>
    </>
  )
}

type TypeFilter = 'all' | 'compulsory' | 'elective'

/** Year tabs + compulsory/elective chips over the course list. Rows link to the course page. */
function Curriculum({ courses }: { courses: ProgramCourse[] }) {
  const years = [...new Set(courses.map((c) => c.studyYear).filter((y): y is number => y != null))].sort()
  const [year, setYear] = useState<string>('all')
  const [type, setType] = useState<TypeFilter>('all')
  const inYear = year === 'all' ? courses : courses.filter((c) => String(c.studyYear) === year)
  const rows = type === 'all' ? inYear : inYear.filter((c) => c.type === type)

  const cols: Column<ProgramCourse>[] = [
    {
      header: 'Course',
      cell: (c) => (
        <Link to={entityPath('courses', c.courseId)} className="font-medium hover:text-brand-700 hover:underline">
          {c.title}
        </Link>
      ),
    },
    { header: 'Type', cell: (c) => <Badge tone={includeTone(c.type)}>{c.type}</Badge> },
    ...(year === 'all' && years.length > 1
      ? [{ header: 'Year', align: 'right' as const, cell: (c: ProgramCourse) => c.studyYear ?? '-' }]
      : []),
    {
      header: 'Sem.',
      cell: (c) => (
        <span className="text-base leading-none" title={semesterInfo(c.semester).hint} aria-label={semesterInfo(c.semester).label}>
          {semesterLabel(c.semester)}
        </span>
      ),
    },
    {
      header: 'Lang',
      cell: (c) => (
        <span title={languageInfo(c.language).name} className="text-base leading-none">
          {languageInfo(c.language).flag}
        </span>
      ),
    },
    { header: 'ECTS', align: 'right', cell: (c) => formatEcts(c.ects) },
  ]

  if (courses.length === 0) return <span className="text-muted">No courses listed</span>
  return (
    <div className="space-y-3">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <Tabs
          items={[
            { key: 'all', label: 'All years', count: courses.length },
            ...years.map((y) => ({ key: String(y), label: `Year ${y}`, count: courses.filter((c) => c.studyYear === y).length })),
          ]}
          active={year}
          onChange={setYear}
        />
        <FilterChips<TypeFilter>
          label="Type"
          value={type}
          onChange={setType}
          options={[
            { key: 'all', label: 'All' },
            { key: 'compulsory', label: 'Compulsory' },
            { key: 'elective', label: 'Elective' },
          ]}
        />
      </div>
      <DataTable
        columns={cols}
        rows={rows}
        rowKey={(c) => c.courseId}
        onRowClick={(c) => navigate(entityPath('courses', c.courseId))}
        empty={`No ${type === 'all' ? '' : type + ' '}courses here`}
      />
    </div>
  )
}

/** The REQUIRES edges grouped per course: "Deep Learning  needs  Machine Learning, Linear Algebra". */
function PrerequisiteList({ edges, courses }: { edges: ProgramPrerequisite[]; courses: number }) {
  if (edges.length === 0) return <span className="text-muted">No course of the program has prerequisites</span>
  const byCourse = new Map<string, { title: string; needs: ProgramPrerequisite[] }>()
  for (const e of edges) {
    const entry = byCourse.get(e.courseId) ?? { title: e.title, needs: [] }
    entry.needs.push(e)
    byCourse.set(e.courseId, entry)
  }
  const outside = edges.filter((e) => !e.inProgram).length
  return (
    <>
      <ul className="divide-y divide-line rounded-control border border-line">
        {[...byCourse.entries()].map(([id, c]) => (
          <li key={id} className="flex flex-wrap items-center gap-x-2 gap-y-1 px-3 py-2">
            <Link to={entityPath('courses', id)} className="font-medium hover:text-brand-700 hover:underline">
              {c.title}
            </Link>
            <span className="text-xs text-muted">needs</span>
            {c.needs.map((n) => (
              <Link
                key={n.requiresId}
                to={entityPath('courses', n.requiresId)}
                title={n.inProgram ? 'In this program' : 'Not in this program'}
                className={
                  n.inProgram
                    ? 'rounded-full bg-brand-50 px-2 py-0.5 text-xs font-medium text-brand-800 hover:bg-brand-100'
                    : 'rounded-full bg-slate-100 px-2 py-0.5 text-xs font-medium text-slate-600 hover:bg-slate-200'
                }
              >
                {n.requiresTitle}
              </Link>
            ))}
          </li>
        ))}
      </ul>
      <p className="mt-2 text-xs text-muted">
        {byCourse.size} of {courses} courses have prerequisites · {edges.length} REQUIRES edges · {outside} outside the program
      </p>
    </>
  )
}

/** Small stat tile: label, big value, muted hint (same look as the course page). */
function StatTile({ label, value, hint }: { label: string; value: ReactNode; hint?: string }) {
  return (
    <div className="rounded-control bg-canvas px-3 py-2.5">
      <div className="text-xs text-muted">{label}</div>
      <div className="text-lg font-semibold tabular-nums">{value}</div>
      {hint && <div className="text-xs text-muted">{hint}</div>}
    </div>
  )
}
