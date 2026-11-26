import { tenantApi } from '../api/endpoints'
import { useLoader } from '../hooks/useLoader'
import { EmptyState, ErrorState, LoadingState, PageHeader, StatusBadge } from '../components/ui'
import { formatDateTime, humanize } from '../utils/format'

export default function ActivityLogPage() {
  const { data, error, loading, reload } = useLoader(() => tenantApi.auditRecords(), [])

  return (
    <>
      <PageHeader title="Activity log" description="Every change made to your routes, keys and organization: who did it, and when." />
      {loading && !data && <LoadingState />}
      {error && <ErrorState error={error} onRetry={reload} />}
      {data && (
        <section className="table-panel">
          {data.length === 0 ? (
            <EmptyState title="Nothing has changed yet">Changes to routes and API keys appear here.</EmptyState>
          ) : (
            <div className="table-scroll">
              <table>
                <thead>
                  <tr>
                    <th scope="col">When</th>
                    <th scope="col">Change</th>
                    <th scope="col">What</th>
                    <th scope="col">By</th>
                    <th scope="col">Result</th>
                    <th scope="col">Correlation ID</th>
                  </tr>
                </thead>
                <tbody>
                  {data.map((record) => (
                    <tr key={record.id}>
                      <td className="cell-muted">{formatDateTime(record.createdAt)}</td>
                      <td>
                        <strong>{humanize(record.action)}</strong>
                        {record.details && <span className="cell-note">{record.details}</span>}
                      </td>
                      <td>
                        {humanize(record.resourceType)} <code className="cell-code">{record.resourceId}</code>
                      </td>
                      <td>{record.actor}</td>
                      <td>
                        <StatusBadge tone={record.result === 'SUCCESS' ? 'good' : 'bad'}>{record.result.toLowerCase()}</StatusBadge>
                      </td>
                      <td>
                        <code className="cell-code cell-code-muted">{record.correlationId ?? '—'}</code>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </section>
      )}
    </>
  )
}
