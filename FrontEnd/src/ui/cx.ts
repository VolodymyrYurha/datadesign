/** Joins class names and drops falsy ones: cx('a', cond && 'b') -> 'a b'. */
export function cx(...parts: Array<string | false | null | undefined>): string {
  return parts.filter(Boolean).join(' ')
}
