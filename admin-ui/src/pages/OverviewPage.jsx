import { Link } from 'react-router-dom'
import { CheckCircle2, Circle } from 'lucide-react'
import { GATEWAY_URL } from '../api/client'
import { analyticsApi, platformApi, tenantApi } from '../api/endpoints'
import { useAuth } from '../auth/AuthContext'
import { useLoader } from '../hooks/useLoader'
import { CodeBlock, ErrorState, LoadingState, PageHeader, StatusBadge } from '../components/ui'
import { formatDateTime, formatNumber } from '../utils/format'

const STATUS_TONE = { ACTIVE: 'good', PENDING: 'warn', SUSPENDED: 'bad' }

/** Traffic is optional on the overview: if analytics-service is down, the page still works. */
function lastDayTraffic(params = {}) {
  const to = new Date()
  const from = new Date(to.getTime() - 24 * 3600 * 1000)
  return analyticsApi.summary({ ...params, from: from.toISOString(), to: to.toISOString() }).catch(() => null)
}

export default function OverviewPage() {
  const { isPlatformAdmin } = useAuth()
  return isPlatformAdmin ? <PlatformOverview /> : <TenantOverview />
}

function TrafficLine({ traffic }) {
  if (!traffic) {
    return <p className="muted">Traffic numbers appear here once analytics-service is running.</p>
  }
  return (
    <dl className="figures">
      <div>
        <dt>Requests in the last 24 hours</dt>
        <dd>{formatNumber(traffic.totalRequests)}</dd>
      </div>
      <div>
        <dt>Answered successfully</dt>
        <dd>{traffic.totalRequests ? `${traffic.successRate}%` : '—'}</dd>
      </div>
      <div>
        <dt>Average response time</dt>
        <dd>{traffic.totalRequests ? `${traffic.averageDurationMs} ms` : '—'}</dd>
      </div>
    </dl>
  )
}

function PlatformOverview() {
  const { data, error, loading, reload } = useLoader(
    () => Promise.all([platformApi.organizations(), lastDayTraffic()]),
    [],
  )
  if (loading && !data) return <LoadingState />
  if (error) return <ErrorState error={error} onRetry={reload} />

  const [organizations, traffic] = data
  const count = (status) => organizations.filter((organization) => organization.status === status).length
  const needsAttention = organizations.filter((organization) => organization.status !== 'ACTIVE')

  return (
    <>
      <PageHeader title="Overview" description="Organizations on the platform and the traffic they send through the gateway." />

      <section className="panel">
        <div className="panel-header">
          <h2>Organizations</h2>
          <Link to="/organizations" className="text-link">
            Manage organizations
          </Link>
        </div>
        <dl className="figures">
          <div>
            <dt>Active</dt>
            <dd>{count('ACTIVE')}</dd>
          </div>
          <div>
            <dt>Waiting for activation</dt>
            <dd>{count('PENDING')}</dd>
          </div>
          <div>
            <dt>Suspended</dt>
            <dd>{count('SUSPENDED')}</dd>
          </div>
        </dl>
        {needsAttention.length > 0 && (
          <ul className="plain-list">
            {needsAttention.map((organization) => (
              <li key={organization.id}>
                <span>
                  <strong>{organization.name}</strong>
                  <span className="muted"> created {formatDateTime(organization.createdAt)}</span>
                </span>
                <StatusBadge tone={STATUS_TONE[organization.status]}>{organization.status.toLowerCase()}</StatusBadge>
              </li>
            ))}
          </ul>
        )}
      </section>

      <section className="panel">
        <div className="panel-header">
          <h2>Gateway traffic</h2>
          <Link to="/analytics" className="text-link">
            Open traffic
          </Link>
        </div>
        <TrafficLine traffic={traffic} />
      </section>
    </>
  )
}

function TenantOverview() {
  const { data, error, loading, reload } = useLoader(
    () => Promise.all([tenantApi.organization(), tenantApi.routes(), tenantApi.apiKeys(), lastDayTraffic()]),
    [],
  )
  if (loading && !data) return <LoadingState />
  if (error) return <ErrorState error={error} onRetry={reload} />

  const [organization, routes, apiKeys, traffic] = data
  const liveRoutes = routes.filter((route) => route.active)
  const activeKeys = apiKeys.filter((key) => key.active)
  // Best example: a live route that needs an API key and accepts GET (so the curl command below works).
  const firstRoute =
    liveRoutes.find((route) => route.apiKeyRequired && route.allowedMethods.includes('GET')) ??
    liveRoutes.find((route) => route.allowedMethods.includes('GET')) ??
    liveRoutes[0]
  const examplePath = firstRoute ? firstRoute.pathPattern.replace(/\/\*\*$/, '/42') : `/${organization.slug}/orders/42`

  const steps = [
    { done: routes.length > 0, title: 'Create a route', text: 'Connect a public path to one of your services.', to: '/routes' },
    { done: activeKeys.length > 0, title: 'Create an API key', text: 'Give it to the application that will call your API.', to: '/api-keys' },
    { done: (traffic?.totalRequests ?? 0) > 0, title: 'Send a request through the gateway', text: 'Use the command below with your key.', to: '/analytics' },
  ]

  return (
    <>
      <PageHeader title={organization.name} description={`Your gateway path prefix is /${organization.slug}/`} />

      {steps.some((step) => !step.done) && (
        <section className="panel">
          <h2>Get your first API online</h2>
          <ol className="checklist">
            {steps.map((step) => (
              <li key={step.title} className={step.done ? 'done' : undefined}>
                {step.done ? <CheckCircle2 size={20} aria-hidden="true" /> : <Circle size={20} aria-hidden="true" />}
                <div>
                  <Link to={step.to}>{step.title}</Link>
                  <p>{step.text}</p>
                </div>
              </li>
            ))}
          </ol>
        </section>
      )}

      <section className="panel">
        <div className="panel-header">
          <h2>Your gateway</h2>
        </div>
        <dl className="figures">
          <div>
            <dt>Live routes</dt>
            <dd>
              {liveRoutes.length}
              <small> of {routes.length}</small>
            </dd>
          </div>
          <div>
            <dt>Active API keys</dt>
            <dd>{activeKeys.length}</dd>
          </div>
          <div>
            <dt>Requests in the last 24 hours</dt>
            <dd>{traffic ? formatNumber(traffic.totalRequests) : '—'}</dd>
          </div>
        </dl>
      </section>

      <section className="panel">
        <h2>Call your API</h2>
        <p className="muted">Replace the key with one from the API keys page.</p>
        <CodeBlock>{`curl ${GATEWAY_URL}${examplePath} \\\n  -H "X-API-Key: gk_your_key"`}</CodeBlock>
      </section>
    </>
  )
}
