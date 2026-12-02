import type { Tone } from './ui'

// Display helpers shared by pages: emoji for semesters and languages, badge tones for relationship types.

/** USI's fall semester is the winter one (Sep to Dec), spring is the summer one (Feb to May). */
const semesters: Record<string, { emoji: string; label: string; hint: string }> = {
  fall: { emoji: '❄️', label: 'Fall', hint: 'Fall (winter) semester, September to December' },
  spring: { emoji: '☀️', label: 'Spring', hint: 'Spring (summer) semester, February to May' },
}

export function semesterInfo(semester: string | null | undefined) {
  return semesters[semester ?? ''] ?? { emoji: '', label: semester ?? '-', hint: '' }
}

/** Just the emoji ("❄️"); show semesterInfo(...).hint as its tooltip so the name is still one hover away. */
export const semesterLabel = (semester: string | null | undefined) => {
  const s = semesterInfo(semester)
  return s.emoji || s.label
}

const languages: Record<string, { flag: string; name: string }> = {
  en: { flag: '🇬🇧', name: 'English' },
  it: { flag: '🇮🇹', name: 'Italian' },
  de: { flag: '🇩🇪', name: 'German' },
  fr: { flag: '🇫🇷', name: 'French' },
}

export function languageInfo(code: string | null | undefined) {
  return languages[(code ?? '').toLowerCase()] ?? { flag: '🌐', name: code ? code.toUpperCase() : 'Unknown' }
}

/** "🇬🇧 English" */
export const languageLabel = (code: string | null | undefined) => {
  const l = languageInfo(code)
  return `${l.flag} ${l.name}`
}

/** Compulsory = red, elective = azure (the brand color). */
export const includeTone = (type: string | null | undefined): Tone => (type === 'compulsory' ? 'danger' : 'brand')

/** Director = azure, assistant = gray. */
export const roleTone = (role: string | null | undefined): Tone => (role === 'director' ? 'brand' : 'neutral')

/** 6 -> "6", 4.5 -> "4.5", null -> "-" */
export const formatEcts = (ects: number | null | undefined) =>
  ects == null ? '-' : Number.isInteger(ects) ? String(ects) : String(ects)

/**
 * Program names are stored without the degree ("Informatics"), and the bachelor and master in Informatics share
 * that name, so any list that mixes programs adds the level: "Informatics (Master)".
 */
export function programLabel(name: string, level: string | null | undefined): string {
  return level ? `${name} (${level[0].toUpperCase()}${level.slice(1)})` : name
}

/** "Master", or "Bachelor / Master" when the course is in programs of both levels. */
export function levelsLabel(levels: Array<string | null | undefined>): string {
  const unique = [...new Set(levels.filter(Boolean) as string[])].sort()
  return unique.length ? unique.map((l) => l[0].toUpperCase() + l.slice(1)).join(' / ') : '-'
}

/**
 * Seniority ladder for professor positions, from 1 (cold) to 7 (hot); 0 = unknown.
 * Same ladder as the backend's position sort (MongoProfessorRepository.SENIORITY).
 */
export const SENIORITY_LEVELS = [
  { rank: 1, label: 'PhD / assistant' },
  { rank: 2, label: 'Post-doc / researcher' },
  { rank: 3, label: 'Lecturer' },
  { rank: 4, label: 'Adjunct professor' },
  { rank: 5, label: 'Assistant professor' },
  { rank: 6, label: 'Associate professor' },
  { rank: 7, label: 'Full professor' },
] as const

export function seniorityRank(position: string | null | undefined): number {
  const p = (position ?? '').toLowerCase()
  if (/^full professor/.test(p)) return 7
  if (/^associate professor/.test(p)) return 6
  if (/^assistant professor/.test(p)) return 5
  if (/professor/.test(p)) return 4
  if (/lecturer/.test(p)) return 3
  if (/post-?doc|researcher/.test(p)) return 2
  if (/ph.?d|assistant/.test(p)) return 1
  return 0
}
