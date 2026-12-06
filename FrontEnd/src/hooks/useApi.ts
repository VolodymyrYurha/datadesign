import { useCallback, useEffect, useState } from 'react'
import { apiGet } from '../api/client'

export interface ApiState<T> {
  data: T | null
  error: string | null
  loading: boolean
  reload: () => void
}

/**
 * Loads `path` with apiGet and re-runs when the path changes (like a small React Query).
 * Pass null to skip the call, e.g. while nothing is selected.
 * Every call still goes through apiGet, so it shows up in the query inspector.
 */
export function useApi<T>(path: string | null): ApiState<T> {
  const [data, setData] = useState<T | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [loading, setLoading] = useState(false)
  const [tick, setTick] = useState(0)

  useEffect(() => {
    if (path == null) {
      setData(null)
      return
    }
    let cancelled = false
    setLoading(true)
    apiGet<T>(path)
      .then((res) => {
        if (cancelled) return
        setData(res.data)
        setError(res.data == null ? (res.error?.message ?? 'Unknown error') : null)
      })
      .catch((e: Error) => !cancelled && setError(e.message))
      .finally(() => !cancelled && setLoading(false))
    return () => {
      cancelled = true
    }
  }, [path, tick])

  const reload = useCallback(() => setTick((t) => t + 1), [])
  return { data, error, loading, reload }
}

/** Returns `value` once it has stopped changing for `ms` (for search boxes). */
export function useDebounced<T>(value: T, ms = 300): T {
  const [debounced, setDebounced] = useState(value)
  useEffect(() => {
    const t = setTimeout(() => setDebounced(value), ms)
    return () => clearTimeout(t)
  }, [value, ms])
  return debounced
}
