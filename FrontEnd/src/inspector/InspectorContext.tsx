import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react'
import { onApiCall, type ApiCall } from '../api/client'

const MAX_CALLS = 20

interface InspectorState {
  calls: ApiCall[]
  clear: () => void
}

const InspectorContext = createContext<InspectorState>({ calls: [], clear: () => {} })

/** Keeps the most recent API calls so any component can show their DB queries. */
export function InspectorProvider({ children }: { children: ReactNode }) {
  const [calls, setCalls] = useState<ApiCall[]>([])
  useEffect(() => onApiCall((c) => setCalls((prev) => [c, ...prev].slice(0, MAX_CALLS))), [])
  const clear = useCallback(() => setCalls([]), [])
  const value = useMemo(() => ({ calls, clear }), [calls, clear])
  return <InspectorContext.Provider value={value}>{children}</InspectorContext.Provider>
}

export function useApiCalls(): ApiCall[] {
  return useContext(InspectorContext).calls
}

export function useInspector(): InspectorState {
  return useContext(InspectorContext)
}
