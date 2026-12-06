import type { Db } from '../api/types'
import { useApi } from '../hooks/useApi'
import { Alert, Badge, Button, Card, DbBadge, PageHeader } from '../ui'

interface DbStatus {
  db: Db
  up: boolean
  latencyMs: number
  version: string | null
  detail: string
}

/** Pings all three databases through the backend. */
export function StatusPage() {
  const health = useApi<DbStatus[]>('/api/system/health')

  return (
    <section className="space-y-6">
      <PageHeader
        title="System status"
        actions={
          <Button onClick={health.reload} loading={health.loading}>
            Refresh
          </Button>
        }
      />

      {health.error && <Alert tone="danger">Backend error: {health.error}. Is the API running on port 8080?</Alert>}

      <div className="grid gap-4 sm:grid-cols-3">
        {health.data?.map((s) => (
          <Card key={s.db}>
            <div className="flex items-center justify-between">
              <DbBadge db={s.db} />
              <Badge tone={s.up ? 'success' : 'danger'}>{s.up ? 'UP' : 'DOWN'}</Badge>
            </div>
            <div className="mt-3 text-sm font-medium">{s.version ? `v${s.version}` : '-'}</div>
            <div className="text-xs text-muted">{s.detail}</div>
            <div className="mt-2 text-xs text-muted tabular-nums">{s.latencyMs} ms</div>
          </Card>
        ))}
      </div>
    </section>
  )
}
