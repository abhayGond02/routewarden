import { useState } from 'react'
import { RefreshCw } from 'lucide-react'
import { GATEWAY_URL } from '../api/client'
import { analyticsApi, platformApi } from '../api/endpoints'
import { useAuth } from '../auth/AuthContext'
import { useLoader } from '../hooks/useLoader'
import TrafficChart, { SERIES } from '../components/TrafficChart'
import { CodeBlock, EmptyState, ErrorState, LoadingState, PageHeader, StatusBadge } from '../components/ui'
import { formatDateTime, formatNumber, formatTime, OUTCOME_LABELS } from '../utils/format'

const RANGES = [
  { hours: 1, label: 'Last hour' },
  { hours: 24, label: 'Last 24 hours' },
  { hours: 168, label: 'Last 7 days' },
]

function statusTone(code) {
  if (code >= 500) return 'bad'
  if (code >= 400) return 'warn'
  return 'good'
}

export default function TrafficPage() {
  const { isPlatformAdmin } = useAuth()
  const [hours, setHours] = useState(24)
  const [organizationId, setOrganizationId] = useState('')
  const [refreshedAt, setRefreshedAt] = useState(() => Date.now())

  const organizations = useLoader(() => (isPlatformAdmin ? platformApi.organizations() : Promise.resolve([])), [isPlatformAdmin])

  const { data, error, loading, reload } = useLoader(() => {
    const to = new Date()
    const from = new Date(to.getTime() - hours * 3600 * 1000)
    const range = { organizationId, from: from.toISOString(), to: to.toISOString() }
    return Promise.all([
      analyticsApi.summary(range),
      analyticsApi.routes(range),
      analyticsApi.timeline({ organizationId, minutes: 60 }),
      analyticsApi.events({ organizationId, limit: 25 }),
    ])
  }, [hours, organizationId, refreshedAt])

  const organizationName = (id) => {
    if (id === null || id === undefined) return 'No matching route'
    return organizations.data?.find((organization) => organization.id === id)?.name ?? `#${id}`
  }

  return (
    <>
      <PageHeader
        title="Traffic"
        description={
          isPlatformAdmin
            ? 'Every request the gateway handled, across all organizations.'
            : "Every request the gateway handled for your organization's routes."
        }
      />

      <div className="filters">
        {isPlatformAdmin && (
          <label className="field field-inline">
            <span>Organization</span>
            <select value={organizationId} onChange={(event) => setOrganizationId(event.target.value)}>
              <option value="">All organizations</option>
              {(organizations.data ?? []).map((organization) => (
                <option key={organization.id} value={organization.id}>
                  {organization.name}
                </option>
              ))}
            </select>
          </label>
        )}
        <div className="segmented" role="group" aria-label="Time range">
          {RANGES.map((range) => (
            <button key={range.hours} type="button" aria-pressed={hours === range.hours} onClick={() => setHours(range.hours)}>
              {range.label}
            </button>
          ))}
        </div>
        <button type="button" className="button" onClick={() => setRefreshedAt(Date.now())} disabled={loading}>
          <RefreshCw size={15} aria-hidden="true" className={loading ? 'spin' : undefined} />
          Refresh
        </button>
      </div>

      {loading && !data && <LoadingState label="Loading traffic…" />}
      {error && <ErrorState error={error} onRetry={reload} />}
      {data && <TrafficContent data={data} hours={hours} organizationName={organizationName} showOrganization={isPlatformAdmin} />}
    </>
  )
}

function TrafficContent({ data, hours, organizationName, showOrganization }) {
  const [summary, routes, timeline, events] = data
  const rangeLabel = RANGES.find((range) => range.hours === hours)?.label.toLowerCase()

  if (!summary.totalRequests && !events.length) {
    return (
      <section className="panel">
        <EmptyState title={`No requests in the ${rangeLabel}`}>Send a request through the gateway and refresh this page.</EmptyState>
        <CodeBlock>{`curl ${GATEWAY_URL}/your-prefix/orders/42 -H "X-API-Key: gk_your_key"`}</CodeBlock>
      </section>
    )
  }

  const errors = summary.clientErrors + summary.serverErrors
  const outcomes = Object.entries(summary.outcomes ?? {})
  const largestOutcome = Math.max(1, ...outcomes.map(([, count]) => count))

  return (
    <>
      <dl className="metrics">
        <div>
          <dt>Requests</dt>
          <dd>{formatNumber(summary.totalRequests)}</dd>
          <small>in the {rangeLabel}</small>
        </div>
        <div>
          <dt>Answered successfully</dt>
          <dd>{summary.successRate}%</dd>
          <small>{formatNumber(summary.successfulRequests)} with status below 400</small>
        </div>
        <div>
          <dt>Average response time</dt>
          <dd>{summary.averageDurationMs} ms</dd>
          <small>slowest {formatNumber(summary.maxDurationMs)} ms</small>
        </div>
        <div>
          <dt>Errors</dt>
          <dd>{formatNumber(errors)}</dd>
          <small>
            {summary.clientErrors} client, {summary.serverErrors} server, {summary.rateLimitedRequests} rate limited
          </small>
        </div>
      </dl>

      <section className="panel">
        <div className="panel-header">
          <div>
            <h2>Requests per minute</h2>
            <p className="muted">The last 60 minutes. Point at a column for details.</p>
          </div>
          <ul className="legend">
            <li>
              <i style={{ background: SERIES.success }} />
              Successful
            </li>
            <li>
              <i style={{ background: SERIES.errors }} />
              Errors (status 400 and above)
            </li>
          </ul>
        </div>
        <TrafficChart points={timeline} />
      </section>

      <div className="two-columns">
        <section className="panel">
          <h2>What happened to requests</h2>
          <ul className="outcomes">
            {outcomes.map(([outcome, count]) => (
              <li key={outcome}>
                <span>{OUTCOME_LABELS[outcome] ?? outcome}</span>
                <span className="outcome-bar" aria-hidden="true">
                  <span style={{ width: `${(count / largestOutcome) * 100}%` }} />
                </span>
                <strong>{formatNumber(count)}</strong>
              </li>
            ))}
          </ul>
        </section>

        <section className="table-panel">
          <h2 className="table-title">Busiest routes</h2>
          {routes.length === 0 ? (
            <EmptyState title="No route traffic">Requests in this range did not match any route.</EmptyState>
          ) : (
            <div className="table-scroll">
              <table>
                <thead>
                  <tr>
                    <th scope="col">Route</th>
                    {showOrganization && <th scope="col">Organization</th>}
                    <th scope="col" className="align-right">Requests</th>
                    <th scope="col" className="align-right">Errors</th>
                    <th scope="col" className="align-right">Avg time</th>
                  </tr>
                </thead>
                <tbody>
                  {routes.map((route) => (
                    <tr key={`${route.organizationId}-${route.routeId}`}>
                      <td>
                        <code className="cell-code">{route.routeId}</code>
                      </td>
                      {showOrganization && <td>{organizationName(route.organizationId)}</td>}
                      <td className="align-right">{formatNumber(route.totalRequests)}</td>
                      <td className="align-right">{formatNumber(route.errorRequests)}</td>
                      <td className="align-right">{route.averageDurationMs} ms</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </section>
      </div>

      <section className="table-panel">
        <h2 className="table-title">Latest requests</h2>
        <div className="table-scroll">
          <table>
            <thead>
              <tr>
                <th scope="col">Time</th>
                <th scope="col">Request</th>
                {showOrganization && <th scope="col">Organization</th>}
                <th scope="col">Status</th>
                <th scope="col">What happened</th>
                <th scope="col" className="align-right">Duration</th>
              </tr>
            </thead>
            <tbody>
              {events.map((event) => (
                <tr key={event.eventId}>
                  <td className="cell-muted" title={formatDateTime(event.timestamp)}>
                    {formatTime(event.timestamp)}
                  </td>
                  <td>
                    <code className="cell-code">
                      {event.method} {event.path}
                    </code>
                  </td>
                  {showOrganization && <td>{organizationName(event.organizationId)}</td>}
                  <td>
                    <StatusBadge tone={statusTone(event.statusCode)}>{event.statusCode}</StatusBadge>
                  </td>
                  <td className="cell-muted">{OUTCOME_LABELS[event.outcome] ?? event.outcome}</td>
                  <td className="align-right">{event.durationMs} ms</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>
    </>
  )
}
