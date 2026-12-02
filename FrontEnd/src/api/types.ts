// Mirrors ch.usi.studysystem.api.dto.ApiResponse on the backend.

export type Db = 'neo4j' | 'mongodb' | 'elasticsearch'

export interface QuerySpan {
  db: Db
  operation: string
  query: string
  params: Record<string, unknown>
  durationMs: number
  rows: number | null
  error: string | null
  startedAt: string // ISO timestamp
}

export interface ApiMeta {
  traceId: string | null
  durationMs: number
  queries: QuerySpan[]
}

export interface ApiResponse<T> {
  data: T | null
  meta: ApiMeta
  error: { code: string; message: string } | null
}

// Mirrors ch.usi.studysystem.domain.professor.Professor.
export interface TaughtCourse {
  courseId: string
  title: string
  role: 'director' | 'assistant'
}

export interface Professor {
  id: string
  firstName: string
  lastName: string
  position: string | null
  profileUrl: string | null
  courses: TaughtCourse[]
}

// Mirrors ch.usi.studysystem.domain.common.Page: one page of a list plus totals for the pager.
export interface Page<T> {
  items: T[]
  page: number // 1-based
  size: number
  total: number // all matches, not just this page
  totalPages: number
}

// Mirrors ch.usi.studysystem.domain.course.Course (MongoDB `courses` document).
export interface CourseTeacher {
  professorId: string
  name: string
  role: 'director' | 'assistant'
  position: string | null // only on the details call ($lookup into professors)
}

export interface CourseProgram {
  programId: string
  name: string
  level: 'bachelor' | 'master' | null // only on the details call ($lookup into programs)
  type: 'compulsory' | 'elective'
  studyYear: number | null
}

export interface Course {
  id: string
  title: string
  semester: 'fall' | 'spring'
  ects: number | null
  language: string | null
  description: string | null // null in lists, to keep them small
  objectives: string | null
  examInfo: string | null
  url: string | null
  professors: CourseTeacher[]
  programs: CourseProgram[]
  prerequisites: Array<{ courseId: string; title: string }> // direct only; the chain comes from Neo4j
}

// Mirrors domain.course.CourseStep: one course in a Neo4j REQUIRES chain.
export interface CourseStep {
  id: string
  title: string
  depth: number // 1 = direct
  links: string[] // chain courses one hop closer to the start that it connects to
}

// Mirrors domain.course.CourseStats (MongoDB aggregation over students).
export interface CourseStats {
  students: number
  passed: number
  failed: number
  enrolled: number
  averageGrade: number | null
  grades: Array<{ grade: number; count: number }> // $bucket lower bounds: 1, 2, ..., 6
}

// Mirrors application.course.CourseDetails: GET /api/courses/{id}.
export interface CourseDetails {
  course: Course
  prerequisites: CourseStep[]
  unlocks: CourseStep[]
  stats: CourseStats
}

// Mirrors domain.program.Program. The counts come from the list/details query ($size + $lookup count).
export interface Program {
  id: string
  name: string
  level: 'bachelor' | 'master'
  ects: number | null
  durationSemesters: number | null
  language: string | null
  description: string | null // null in lists
  courseCount: number | null
  compulsoryCount: number | null
  electiveCount: number | null
  studentCount: number | null
}

// Mirrors domain.program.ProgramCourse: one course of the curriculum (MongoDB, from the courses side).
export interface ProgramCourse {
  courseId: string
  title: string
  type: 'compulsory' | 'elective'
  studyYear: number | null
  semester: 'fall' | 'spring' | null
  ects: number | null
  language: string | null
}

// Mirrors domain.program.ProgramStats (MongoDB $facet over the program's students).
export interface ProgramStats {
  students: number
  active: number
  graduated: number
  passed: number
  failed: number
  averageGrade: number | null
  grades: Array<{ grade: number; count: number }>
  cohorts: Array<{ startYear: number; students: number }>
}

// Mirrors domain.program.ProgramGraphRepository records (Neo4j).
export interface ProgramPrerequisite {
  courseId: string
  title: string
  requiresId: string
  requiresTitle: string
  inProgram: boolean // false: the required course belongs to another program
}

export interface ProgramProfessor {
  professorId: string
  name: string
  courses: number
  roles: Array<'director' | 'assistant'>
}

export interface ProgramOverlap {
  programId: string
  name: string
  sharedCourses: number
}

// Mirrors application.program.ProgramDetails: GET /api/programs/{id}.
export interface ProgramDetails {
  program: Program
  curriculum: ProgramCourse[]
  stats: ProgramStats
  prerequisites: ProgramPrerequisite[]
  professors: ProgramProfessor[]
  overlaps: ProgramOverlap[]
}

// Mirrors the records of ch.usi.studysystem.domain.graph.GraphRepository and application.graph (GET /api/graph/...).
export type GraphLabel = 'Course' | 'Professor' | 'Program' | 'Student'
export type GraphRel = 'INCLUDES' | 'TEACHES' | 'REQUIRES' | 'ENROLLED_IN' | 'TOOK'

export interface GraphNode {
  id: string
  name: string
  label: GraphLabel
  /** Distance from the focus (0 = the focus). */
  hops: number
}

export interface GraphEdge {
  from: string
  to: string
  type: GraphRel
  /** Relationship properties: role, type (compulsory/elective), studyYear, status, grade, semester... */
  props: Record<string, unknown>
}

export interface GraphView {
  focus: GraphNode
  nodes: GraphNode[]
  edges: GraphEdge[]
  truncated: boolean
}

export interface GraphPath {
  nodes: GraphNode[]
  edges: GraphEdge[]
}

export interface GraphCount {
  name: string
  count: number
}

export interface GraphHub {
  id: string
  name: string
  label: GraphLabel
  degree: number
}

export interface GraphOverview {
  labels: GraphCount[]
  relationships: GraphCount[]
  hubs: GraphHub[]
}

export interface GraphNodeDetails {
  node: GraphNode
  degree: Array<{ type: GraphRel; direction: 'in' | 'out'; count: number }>
  facts: Array<{ key: string; value: string | number }>
}

// Mirrors domain.student.Student. The study figures are computed by the query from the embedded courses.
export interface Student {
  id: string
  firstName: string
  lastName: string
  email: string | null
  matriculationNumber: string | null
  startYear: number | null
  programId: string | null
  programName: string | null
  programStatus: 'active' | 'graduated' | null
  programLevel: 'bachelor' | 'master' | null
  programEcts: number | null // ECTS the program requires
  ectsPassed: number | null
  ectsEnrolled: number | null
  averageGrade: number | null // Swiss 1-6, null without graded exams
  coursesTaken: number | null
  coursesPassed: number | null
  coursesFailed: number | null
}

// Mirrors domain.student.StudentRepository records (MongoDB).
export interface TranscriptEntry {
  courseId: string
  title: string
  ects: number | null
  semester: string
  status: 'enrolled' | 'passed' | 'failed'
  grade: number | null
}
export interface SemesterSummary {
  semester: string
  courses: number
  ectsPassed: number
  averageGrade: number | null
}

// Mirrors domain.student.StudentGraphRepository records (Neo4j).
export interface Classmate {
  studentId: string
  name: string
  sharedCourses: number
}
export interface EligibleCourse {
  courseId: string
  title: string
  type: 'compulsory' | 'elective' | null
  studyYear: number | null
}

// Mirrors application.student.StudentDetails: GET /api/students/{id}.
export interface StudentDetails {
  student: Student
  transcript: TranscriptEntry[]
  semesters: SemesterSummary[]
  classmates: Classmate[]
  eligible: EligibleCourse[]
}

// Mirrors domain.logs.* (Elasticsearch `query-logs`): one document per HTTP request, its DB calls as spans.
export interface LogSpan {
  spanIndex: number
  db: Db
  operation: string | null
  language: 'cypher' | 'mongo' | 'es-dsl' | null
  query: string | null
  params: Record<string, unknown>
  durationMs: number
  rows: number | null
  error: string | null
  startedAt: string | null
}

export interface RequestLog {
  traceId: string
  timestamp: string | null
  method: string | null
  path: string | null
  route: string | null
  query: string | null
  status: number
  durationMs: number
  outcome: 'success' | 'client_error' | 'server_error'
  dbs: Db[]
  spanCount: number
  dbDurationMs: number
  userId: string | null
  userRole: string | null
  errorType: string | null
  errorMessage: string | null
  appVersion: string | null
  /** JSON bodies, cut at 16 KB; null in list results and when there was none. */
  requestBody: string | null
  responseBody: string | null
  /** Empty in list results; GET /api/logs/{traceId} loads them. */
  spans: LogSpan[]
}

export interface LogStatsBucket {
  start: string
  count: number
  clientErrors: number // 4xx
  serverErrors: number // 5xx
}

export interface LogStats {
  requests: number
  p95Ms: number
  errorRate: number // 0..1
  dbCalls: number
  slowestMs: number
  bucketMinutes: number
  buckets: LogStatsBucket[]
}
