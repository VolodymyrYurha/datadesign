/**
 * URLs of entity pages. Ids keep their type prefix everywhere else ("course:35265626"); in the URL the prefix
 * is implied by the path, so links read /courses/35265626, /professors/95ecad00... and /programs/54 and /students/12.
 */
const prefixes = { courses: 'course:', professors: 'prof:', programs: 'program:', students: 'student:' } as const
export type EntityKind = keyof typeof prefixes

/** "course:35265626" -> "35265626" */
export const shortId = (kind: EntityKind, id: string) => (id.startsWith(prefixes[kind]) ? id.slice(prefixes[kind].length) : id)

/** "35265626" -> "course:35265626" */
export const fullId = (kind: EntityKind, short: string) => (short.includes(':') ? short : prefixes[kind] + short)

export const entityPath = (kind: EntityKind, id: string) => `/${kind}/${encodeURIComponent(shortId(kind, id))}`
