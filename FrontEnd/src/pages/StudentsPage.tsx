import { useState, type ReactNode } from 'react'
import type { EligibleCourse, Page, Program, Student, StudentDetails, TranscriptEntry } from '../api/types'
import { LevelBadge } from '../components/LevelBadge'
import { formatEcts, includeTone } from '../format'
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
  MultiSelect,
  PageHeader,
  Pagination,
  SearchInput,
  Section,
  type Column,
  type OutlineItem,
  type SortState,
  type Tone,
} from '../ui'

/**
 * Students: list (MongoDB) -> click a row -> details modal (MongoDB + Neo4j) -> "Open as page" -> /students/{id}.
 *
 * GET /api/students?q=&program=&status=&page=&size=&sort=&order=  ->  Page<Student> with ECTS passed and average grade
 *                                                                    ($filter/$sum/$avg over the embedded courses)
 * GET /api/students/{id}  ->  StudentDetails: the record, the transcript ($unwind), results per semester ($group),
 *                             and from Neo4j the classmates (shared TOOK courses) and the courses to take next.
 *
 * The open modal is in the URL (?open=12), so Back closes it and a link to it can be shared.
 * Students are generated data; the UI is read-only.
 */

type StatusFilter = 'all' | 'active' | 'graduated'
const DEFAULT_SORT: SortState = { key: 'name', dir: 'asc' }

const statusTone = (s: string | null | undefined): Tone => (s === 'graduated' ? 'success' : 'brand')
const capitalize = (s: string | null | undefined) => (s ? s[0].toUpperCase() + s.slice(1) : '-')
/** "First Last", same as the professors. */
const fullName = (s: Pick<Student, 'firstName' | 'lastName'>) => `${s.firstName} ${s.lastName}`
/** 5.1666 -> "5.17" */
const grade = (g: number | null | undefined) => (g == null ? '-' : g.toFixed(2))
/** "2025-fall" -> "Fall 2025", "2026-spring" -> "Spring 2026". */
const semesterName = (s: string) => {
  const [year, term] = s.split('-')
  return term ? `${capitalize(term)} ${year}` : s
}
const gradeClass = (g: number | null | undefined) => (g == null ? '' : g < 4 ? 'text-danger' : 'text-ink')

/** "Master of Science in Artificial Intelligence" -> "MSc Artificial Intelligence" */
const shortProgram = (name: string | null | undefined) =>
  name ? name.replace('Master of Science in', 'MSc').replace('Bachelor of Science in', 'BSc') : '-'

/**
 * One dropdown entry per program name: programs that share a name (the Bachelor and the Master of Informatics) are one
 * entry whose value is their ids joined by commas, which the API reads as "any of these programs".
 */
function programOptions(programs: Program[]) {
  const byName = new Map<string, string[]>()
  for (const p of programs) byName.set(p.name, [...(byName.get(p.name) ?? []), p.id])
  return [...byName.entries()].map(([name, ids]) => ({ value: ids.join(','), label: name }))
}

/** ECTS gained next to what the program requires, with a thin progress bar. */
function EctsProgress({ s, wide = false }: { s: Student; wide?: boolean }) {
  const passed = s.ectsPassed ?? 0
  const total = s.programEcts ?? 0
  const pct = total > 0 ? Math.min(100, (passed / total) * 100) : 0
  return (
    <div className={wide ? 'w-full' : 'w-20'} title={`${formatEcts(passed)} of ${total} ECTS passed${s.ectsEnrolled ? ` · ${formatEcts(s.ectsEnrolled)} running` : ''}`}>
      <div className="text-xs tabular-nums">
        <span className="font-medium">{formatEcts(passed)}</span>
        <span className="text-muted"> / {total || '-'}</span>
      </div>
      <div className="mt-1 h-1.5 overflow-hidden rounded-full bg-slate-100" aria-hidden>
        <div className="h-full rounded-full bg-brand-500" style={{ width: `${pct}%` }} />
      </div>
    </div>
  )
}

const columns: Column<Student>[] = [
  { header: 'Student', sortKey: 'name', cell: (s) => <span className="font-medium whitespace-nowrap">{fullName(s)}</span> },
  { header: 'Level', sortKey: 'level', cell: (s) => <LevelBadge level={s.programLevel} /> },
  { header: 'Program', sortKey: 'program', cell: (s) => <span className="whitespace-nowrap" title={s.programName ?? undefined}>{shortProgram(s.programName)}</span> },
  { header: 'Matriculation', sortKey: 'matriculation', cell: (s) => <span className="font-mono text-xs">{s.matriculationNumber ?? '-'}</span> },
  { header: 'Start', sortKey: 'start', align: 'right', cell: (s) => <span className="tabular-nums">{s.startYear ?? '-'}</span> },
  { header: 'Status', cell: (s) => <Badge tone={statusTone(s.programStatus)}>{capitalize(s.programStatus)}</Badge> },
  { header: 'ECTS', sortKey: 'ects', cell: (s) => <EctsProgress s={s} /> },
  {
    header: 'Average',
    sortKey: 'average',
    align: 'right',
    cell: (s) => <span className={`tabular-nums ${gradeClass(s.averageGrade)}`}>{grade(s.averageGrade)}</span>,
  },
]

export function StudentsPage() {
  const location = useLocation()
  const [query, setQuery] = useState('')
  const [status, setStatus] = usePersistentState<StatusFilter>('students.status', 'all')
  // Each entry is one dropdown option: the ids of one program name joined by commas (see programOptions).
  const [programGroups, setProgramGroups] = usePersistentState<string[]>('students.programGroups', [])
  const [page, setPage] = useState(1)
  const [size, setSize] = usePersistentState('students.pageSize', DEFAULT_PAGE_SIZE)
  const [sort, setSort] = usePersistentState<SortState>('students.sort', DEFAULT_SORT)

  const openShort = location.query.get('open')
  const openId = openShort ? fullId('students', openShort) : null

  const q = useDebounced(query.trim())
  const params = new URLSearchParams({ page: String(page), size: String(size), sort: sort.key, order: sort.dir })
  if (q) params.set('q', q)
  if (status !== 'all') params.set('status', status)
  if (programGroups.length) params.set('program', programGroups.join(','))
  const list = useApi<Page<Student>>(`/api/students?${params}`)
  const programs = useApi<Page<Program>>('/api/programs?size=0')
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
        title="Students"
        meta={
          <>
            <DbBadge db="mongodb" />
            <span>{result ? `${result.total} found` : 'Loading…'}</span>
          </>
        }
        actions={
          <div className="w-full max-w-md min-w-48">
            <SearchInput value={query} onChange={refilter(setQuery)} placeholder="Search by name or matriculation number" />
          </div>
        }
      />

      <div className="flex flex-wrap items-center gap-x-4 gap-y-2">
        <FilterChips<StatusFilter>
          label="Status"
          value={status}
          onChange={refilter(setStatus)}
          options={[
            { key: 'all', label: 'All students' },
            { key: 'active', label: 'Active' },
            { key: 'graduated', label: 'Graduated' },
          ]}
        />
        <MultiSelect
          label="Program"
          allLabel="All programs"
          className="max-w-lg"
          values={programGroups}
          onChange={refilter(setProgramGroups)}
          options={programOptions(programs.data?.items ?? [])}
        />
      </div>

      {list.error && <Alert tone="danger">Backend error: {list.error}</Alert>}

      <DataTable
        columns={columns}
        rows={list.error ? [] : (result?.items ?? null)}
        rowKey={(s) => s.id}
        selectedKey={openId}
        onRowClick={(s) => navigate(withQueryParam('open', shortId('students', s.id)))}
        empty="No students match these filters"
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

      <StudentModal id={openId} />
    </section>
  )
}

/** Loads GET /api/students/{id}; returns null until the data for this id has arrived. */
function useStudent(id: string | null) {
  const details = useApi<StudentDetails>(id ? `/api/students/${encodeURIComponent(id).replace('%3A', ':')}` : null)
  const data = details.data && details.data.student.id === id ? details.data : null
  return { data, error: details.error }
}

/** "MSc in AI · Started 2024 · 24-912-345" */
const studentSubtitle = (s: Student) => [s.programName, s.startYear ? `Started ${s.startYear}` : null, s.matriculationNumber].filter(Boolean).join(' · ')

const badges = (
  <>
    <DbBadge db="mongodb" />
    <DbBadge db="neo4j" />
  </>
)

/** Peek view over the list. Close = remove ?open from the URL; expand = go to the student page. */
function StudentModal({ id }: { id: string | null }) {
  const { data, error } = useStudent(id)
  return (
    <Modal
      open={id != null}
      size="lg"
      onClose={() => navigate(withQueryParam('open', null))}
      onExpand={id ? () => navigate(entityPath('students', id)) : undefined}
      title={data ? fullName(data.student) : 'Loading…'}
      subtitle={data ? studentSubtitle(data.student) : undefined}
      badge={badges}
    >
      {error && <Alert tone="danger">Backend error: {error}</Alert>}
      {data && <StudentBody d={data} />}
    </Modal>
  )
}

/** /students/{id}: the same content as the modal, as a page of its own. */
export function StudentPage({ id }: { id: string }) {
  const studentId = fullId('students', id)
  const { data, error } = useStudent(studentId)
  return (
    <EntityPage
      outline={data ? studentOutline() : undefined}
      back={{ to: '/students', label: 'Students' }}
      title={data ? fullName(data.student) : error ? 'Student not found' : 'Loading…'}
      subtitle={data ? studentSubtitle(data.student) : undefined}
      badge={badges}
    >
      {error && <Alert tone="danger">Backend error: {error}</Alert>}
      {data && <StudentBody d={data} full />}
    </EntityPage>
  )
}

function studentOutline(): OutlineItem[] {
  return [
    { id: 'details', label: 'Details' },
    { id: 'progress', label: 'Progress' },
    { id: 'transcript', label: 'Transcript' },
    { id: 'next', label: 'Can take next' },
    { id: 'classmates', label: 'Classmates' },
  ]
}

/** How many transcript rows / next courses the modal lists before pointing to the full page. */
const PREVIEW = 8

function StudentBody({ d, full = false }: { d: StudentDetails; full?: boolean }) {
  const s = d.student
  const transcript = full ? d.transcript : d.transcript.slice(-PREVIEW).reverse()
  const eligible = full ? d.eligible : d.eligible.slice(0, PREVIEW)
  return (
    <>
      <Section id="details" title="Details">
        <FactGrid
          items={[
            [
              'Program',
              s.programId ? (
                <Link to={entityPath('programs', s.programId)} className="hover:text-brand-700 hover:underline">
                  {s.programName}
                </Link>
              ) : (
                '-'
              ),
            ],
            ['Status', <Badge tone={statusTone(s.programStatus)}>{capitalize(s.programStatus)}</Badge>],
            ['Start year', s.startYear ?? '-'],
            ['Matriculation', <span className="font-mono text-xs">{s.matriculationNumber ?? '-'}</span>],
            ['Email', <span className="text-xs">{s.email ?? '-'}</span>],
            ['Student ID', <span className="font-mono text-xs">{s.id}</span>],
          ]}
        />
      </Section>

      <Section
        id="progress"
        title="Progress"
        badge={
          <span className="flex items-center gap-2">
            <DbBadge db="mongodb" />
            <InfoHint title="How to read this">
              ECTS of the passed courses against the ECTS the program requires, the mean grade of all graded exams (Swiss
              scale 1 to 6, 4.0 is the lowest pass) and the results per semester. MongoDB: $filter / $sum / $avg over the
              student's embedded courses, a $lookup into programs, and a $group per semester.
            </InfoHint>
          </span>
        }
      >
        <div className="space-y-4">
          <div className="grid gap-3 sm:grid-cols-3">
            <StatTile label="ECTS passed" value={<EctsProgress s={s} wide />} hint={s.ectsEnrolled ? `${formatEcts(s.ectsEnrolled)} ECTS running now` : undefined} />
            <StatTile
              label="Average grade"
              value={<span className={gradeClass(s.averageGrade)}>{grade(s.averageGrade)}</span>}
              hint={`${s.coursesPassed ?? 0} passed · ${s.coursesFailed ?? 0} failed`}
            />
            <StatTile label="Courses" value={s.coursesTaken ?? 0} hint="incl. the ones running" />
          </div>
          <SemesterTable d={d} />
        </div>
      </Section>

      <Section id="transcript" title={`Transcript (${d.transcript.length})`} badge={<DbBadge db="mongodb" />}>
        <Transcript entries={transcript} />
        {!full && d.transcript.length > PREVIEW && (
          <Link to={entityPath('students', s.id)} className="mt-2 inline-block text-xs font-medium text-brand-700 hover:underline">
            +{d.transcript.length - PREVIEW} older entries on the student page →
          </Link>
        )}
      </Section>

      <Section
        id="next"
        title={`Can take next (${d.eligible.length})`}
        badge={
          <span className="flex items-center gap-2">
            <DbBadge db="neo4j" />
            <InfoHint title="Can take next">
              Courses of the student's program they have not taken yet and whose prerequisites they have all passed.
              Neo4j: (Student)-[:ENROLLED_IN]-&gt;(Program)-[:INCLUDES]-&gt;(Course), with NOT EXISTS on TOOK and on a REQUIRES
              edge to a course that was not passed.
            </InfoHint>
          </span>
        }
      >
        <NextCourses courses={eligible} />
        {!full && d.eligible.length > PREVIEW && (
          <Link to={entityPath('students', s.id)} className="mt-2 inline-block text-xs font-medium text-brand-700 hover:underline">
            +{d.eligible.length - PREVIEW} more on the student page →
          </Link>
        )}
      </Section>

      <Section
        id="classmates"
        title="Classmates"
        badge={
          <span className="flex items-center gap-2">
            <DbBadge db="neo4j" />
            <InfoHint title="Classmates">
              The students who took the most courses in common with this one. Neo4j: shared neighbours,
              (Student)-[:TOOK]-&gt;(Course)&lt;-[:TOOK]-(Student), counted per student.
            </InfoHint>
          </span>
        }
      >
        {d.classmates.length === 0 ? (
          <span className="text-muted">No shared courses</span>
        ) : (
          <ul className="grid overflow-hidden rounded-control border border-line sm:grid-cols-2">
            {d.classmates.map((c) => (
              <li key={c.studentId} className="flex items-center gap-2 border-b border-line px-3 py-2">
                <Link to={entityPath('students', c.studentId)} className="min-w-0 flex-1 truncate hover:text-brand-700 hover:underline">
                  {c.name}
                </Link>
                <span className="text-xs text-muted tabular-nums">{c.sharedCourses} shared</span>
              </li>
            ))}
          </ul>
        )}
      </Section>
    </>
  )
}

/** Results per semester: one row each, with the mean grade. */
function SemesterTable({ d }: { d: StudentDetails }) {
  if (d.semesters.length === 0) return <span className="text-muted">No courses yet</span>
  const cols: Column<StudentDetails['semesters'][number]>[] = [
    { header: 'Semester', cell: (r) => <span className="font-medium">{semesterName(r.semester)}</span> },
    { header: 'Courses', align: 'right', cell: (r) => <span className="tabular-nums">{r.courses}</span> },
    { header: 'ECTS passed', align: 'right', cell: (r) => <span className="tabular-nums">{formatEcts(r.ectsPassed)}</span> },
    {
      header: 'Average',
      align: 'right',
      cell: (r) => <span className={`tabular-nums ${gradeClass(r.averageGrade)}`}>{grade(r.averageGrade)}</span>,
    },
  ]
  return <DataTable columns={cols} rows={d.semesters} rowKey={(r) => r.semester} empty="No courses yet" />
}

const entryTone = (status: string): Tone => (status === 'passed' ? 'success' : status === 'failed' ? 'danger' : 'neutral')

function Transcript({ entries }: { entries: TranscriptEntry[] }) {
  if (entries.length === 0) return <span className="text-muted">No courses yet</span>
  const cols: Column<TranscriptEntry>[] = [
    { header: 'Semester', cell: (e) => <span className="text-xs whitespace-nowrap text-muted">{semesterName(e.semester)}</span> },
    {
      header: 'Course',
      cell: (e) => (
        <Link to={entityPath('courses', e.courseId)} className="font-medium hover:text-brand-700 hover:underline">
          {e.title}
        </Link>
      ),
    },
    { header: 'ECTS', align: 'right', cell: (e) => formatEcts(e.ects) },
    { header: 'Status', cell: (e) => <Badge tone={entryTone(e.status)}>{capitalize(e.status)}</Badge> },
    { header: 'Grade', align: 'right', cell: (e) => <span className={`tabular-nums ${gradeClass(e.grade)}`}>{e.grade == null ? '-' : e.grade.toFixed(2)}</span> },
  ]
  return <DataTable columns={cols} rows={entries} rowKey={(e) => `${e.semester}:${e.courseId}`} empty="No courses yet" />
}

function NextCourses({ courses }: { courses: EligibleCourse[] }) {
  if (courses.length === 0) return <span className="text-muted">Nothing left in the program, or the prerequisites are still open</span>
  return (
    <ul className="divide-y divide-line rounded-control border border-line">
      {courses.map((c) => (
        <li key={c.courseId} className="flex items-center gap-3 px-3 py-2">
          <Link to={entityPath('courses', c.courseId)} className="min-w-0 flex-1 truncate font-medium hover:text-brand-700 hover:underline">
            {c.title}
          </Link>
          {c.type && <Badge tone={includeTone(c.type)}>{c.type}</Badge>}
          {c.studyYear != null && <span className="w-12 text-right text-xs text-muted">Year {c.studyYear}</span>}
        </li>
      ))}
    </ul>
  )
}

/** Small stat tile: label, big value, muted hint (same look as the program page). */
function StatTile({ label, value, hint }: { label: string; value: ReactNode; hint?: string }) {
  return (
    <div className="rounded-control bg-canvas px-3 py-2.5">
      <div className="text-xs text-muted">{label}</div>
      <div className="text-lg font-semibold tabular-nums">{value}</div>
      {hint && <div className="text-xs text-muted">{hint}</div>}
    </div>
  )
}
