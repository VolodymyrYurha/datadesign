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

// Mirrors domain.program.Program.
export interface Program {
  id: string
  name: string
  level: 'bachelor' | 'master'
  ects: number | null
  durationSemesters: number | null
  language: string | null
}
