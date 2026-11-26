import { useMemo, useState } from 'react'
import { Plus, Search, Trash2 } from 'lucide-react'
import { GATEWAY_URL } from '../api/client'
import { tenantApi } from '../api/endpoints'
import { useLoader } from '../hooks/useLoader'
import Modal from '../components/Modal'
import RouteStrip, { routeSteps, routeTarget } from '../components/RouteStrip'
import { useToast } from '../components/Toast'
import { EmptyState, ErrorState, LoadingState, PageHeader, StatusBadge, Switch } from '../components/ui'
import { buildTargetUrl, examplePath, formatDateTime, humanize, remainingOf } from '../utils/format'

const METHODS = ['GET', 'POST', 'PUT', 'PATCH', 'DELETE', 'HEAD', 'OPTIONS']

export default function RoutesPage() {
  const toast = useToast()
  const { data, error, loading, reload } = useLoader(
    () => Promise.all([tenantApi.routes(), tenantApi.organization()]),
    [],
  )
  const [search, setSearch] = useState('')
  const [editing, setEditing] = useState(null)
  const [historyOf, setHistoryOf] = useState(null)

  const routes = useMemo(() => {
    const text = search.trim().toLowerCase()
    return (data?.[0] ?? [])
      .filter(
        (route) =>
          !text ||
          route.name.toLowerCase().includes(text) ||
          route.routeId.toLowerCase().includes(text) ||
          route.pathPattern.toLowerCase().includes(text),
      )
      .sort((a, b) => a.pathPattern.localeCompare(b.pathPattern))
  }, [data, search])

  async function toggle(route) {
    try {
      await tenantApi.setRouteActive(route.id, !route.active)
      toast.success(route.active ? 'Route turned off' : 'Route turned on', `${route.routeId}: the gateway picks this up within seconds.`)
      reload()
    } catch (caught) {
      toast.error('Route not changed', caught.message)
    }
  }

  async function remove(route) {
    if (!window.confirm(`Delete route ${route.routeId}? Requests to ${route.pathPattern} will get 404. Its history is kept.`)) return
    try {
      await tenantApi.deleteRoute(route.id)
      toast.success('Route deleted', route.routeId)
      reload()
    } catch (caught) {
      toast.error('Route not deleted', caught.message)
    }
  }

  const organization = data?.[1]

  return (
    <>
      <PageHeader
        title="Routes"
        description="A route connects a public path on the gateway to one of your services, and sets the checks every request must pass."
        actions={
          <button type="button" className="button button-primary" onClick={() => setEditing({})} disabled={!organization}>
            <Plus size={16} aria-hidden="true" />
            New route
          </button>
        }
      />

      {loading && !data && <LoadingState />}
      {error && <ErrorState error={error} onRetry={reload} />}

      {data && (
        <>
          {data[0].length > 0 && (
            <label className="search search-standalone">
              <Search size={16} aria-hidden="true" />
              <input value={search} onChange={(event) => setSearch(event.target.value)} placeholder="Search by name, ID or path" aria-label="Search routes" />
            </label>
          )}

          {routes.length === 0 ? (
            <section className="panel">
              <EmptyState
                title={data[0].length ? 'No route matches your search' : 'No routes yet'}
                action={
                  !data[0].length && (
                    <button type="button" className="button button-primary" onClick={() => setEditing({})}>
                      Create your first route
                    </button>
                  )
                }
              >
                {data[0].length
                  ? 'Try a different name or path.'
                  : `Paths must start with /${organization.slug}/, for example /${organization.slug}/orders/**.`}
              </EmptyState>
            </section>
          ) : (
            <ul className="route-list">
              {routes.map((route) => (
                <li key={route.id} className={route.active ? 'route-card' : 'route-card route-card-off'}>
                  <div className="route-card-head">
                    <div className="route-title">
                      <h2>{route.name}</h2>
                      <StatusBadge tone={route.active ? 'good' : 'neutral'}>{route.active ? 'Live' : 'Off'}</StatusBadge>
                    </div>
                    <div className="row-actions">
                      <button type="button" className="button button-small" onClick={() => toggle(route)}>
                        {route.active ? 'Turn off' : 'Turn on'}
                      </button>
                      <button type="button" className="button button-small" onClick={() => setEditing(route)}>
                        Edit
                      </button>
                      <button type="button" className="button button-small" onClick={() => setHistoryOf(route)}>
                        History
                      </button>
                      <button type="button" className="button button-small button-danger" onClick={() => remove(route)}>
                        Delete
                      </button>
                    </div>
                  </div>
                  <p className="route-meta">
                    <code>{route.routeId}</code>
                    <span>Version {route.configurationVersion}</span>
                    <span className="methods">
                      {[...route.allowedMethods].sort().map((method) => (
                        <span key={method} className="method">
                          {method}
                        </span>
                      ))}
                    </span>
                  </p>
                  <RouteStrip path={route.pathPattern} steps={routeSteps(route)} target={routeTarget(route)} />
                </li>
              ))}
            </ul>
          )}
        </>
      )}

      {editing && organization && (
        <RouteFormModal
          route={editing.id ? editing : null}
          slug={organization.slug}
          onClose={() => setEditing(null)}
          onSaved={() => {
            setEditing(null)
            reload()
          }}
        />
      )}
      {historyOf && <RouteHistoryModal route={historyOf} onClose={() => setHistoryOf(null)} />}
    </>
  )
}

function initialForm(route, slug) {
  if (!route) {
    return {
      routeId: '',
      name: '',
      pathPattern: `/${slug}/`,
      targetBaseUrl: '',
      targetPathPrefix: '/',
      requestsPerMinute: '',
      responseTimeoutMs: 3000,
      allowedMethods: ['GET'],
      apiKeyRequired: true,
      idempotencyEnabled: false,
      active: true,
      headerRules: [],
    }
  }
  return {
    ...route,
    requestsPerMinute: route.requestsPerMinute ?? '',
    allowedMethods: [...route.allowedMethods],
    headerRules: route.headerRules.map(({ direction, action, headerName, headerValue }) => ({
      direction,
      action,
      headerName,
      headerValue: headerValue ?? '',
    })),
  }
}

function RouteFormModal({ route, slug, onClose, onSaved }) {
  const toast = useToast()
  const [form, setForm] = useState(() => initialForm(route, slug))
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  const set = (field) => (event) =>
    setForm((current) => ({ ...current, [field]: event.target.type === 'checkbox' ? event.target.checked : event.target.value }))

  const toggleMethod = (method) =>
    setForm((current) => ({
      ...current,
      allowedMethods: current.allowedMethods.includes(method)
        ? current.allowedMethods.filter((value) => value !== method)
        : [...current.allowedMethods, method],
    }))

  const setRule = (index, field, value) =>
    setForm((current) => ({
      ...current,
      headerRules: current.headerRules.map((rule, position) => (position === index ? { ...rule, [field]: value } : rule)),
    }))

  const addRule = () =>
    setForm((current) => ({
      ...current,
      headerRules: [...current.headerRules, { direction: 'REQUEST', action: 'ADD', headerName: '', headerValue: '' }],
    }))

  const removeRule = (index) =>
    setForm((current) => ({ ...current, headerRules: current.headerRules.filter((_, position) => position !== index) }))

  const samplePath = examplePath(form.pathPattern.trim())
  const preview = form.targetBaseUrl.trim()
    ? buildTargetUrl(form.targetBaseUrl, form.targetPathPrefix, remainingOf(form.pathPattern.trim(), samplePath))
    : null

  async function submit(event) {
    event.preventDefault()
    if (!form.allowedMethods.length) {
      setError('Choose at least one HTTP method.')
      return
    }
    setBusy(true)
    setError('')
    const body = {
      routeId: form.routeId.trim(),
      name: form.name.trim(),
      pathPattern: form.pathPattern.trim(),
      targetBaseUrl: form.targetBaseUrl.trim(),
      targetPathPrefix: form.targetPathPrefix.trim() || '/',
      requestsPerMinute: form.requestsPerMinute === '' ? null : Number(form.requestsPerMinute),
      responseTimeoutMs: Number(form.responseTimeoutMs),
      allowedMethods: form.allowedMethods,
      apiKeyRequired: form.apiKeyRequired,
      idempotencyEnabled: form.idempotencyEnabled,
      active: form.active,
      headerRules: form.headerRules.map((rule) => ({
        ...rule,
        headerName: rule.headerName.trim(),
        headerValue: rule.action === 'REMOVE' ? null : rule.headerValue.trim(),
      })),
    }
    try {
      const saved = route ? await tenantApi.updateRoute(route.id, body) : await tenantApi.createRoute(body)
      toast.success(route ? 'Route saved' : 'Route created', `${saved.routeId} is now at version ${saved.configurationVersion}.`)
      onSaved()
    } catch (caught) {
      setError(caught.message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <Modal title={route ? `Edit ${route.name}` : 'New route'} onClose={onClose} size="wide">
      <form className="form" onSubmit={submit}>
        <fieldset className="form-section">
          <legend>Where requests come in and where they go</legend>
          <div className="form-grid">
            <label className="field">
              <span>Name</span>
              <input value={form.name} onChange={set('name')} maxLength={200} required autoFocus={!route} placeholder="Orders API" />
            </label>
            <label className="field">
              <span>Route ID</span>
              <input value={form.routeId} onChange={set('routeId')} maxLength={100} required disabled={Boolean(route)} placeholder="orders" />
              <small>{route ? 'Fixed after the route is created.' : 'Short name used in history and traffic.'}</small>
            </label>
            <label className="field span-2">
              <span>Public path</span>
              <input value={form.pathPattern} onChange={set('pathPattern')} maxLength={500} required className="mono" />
              <small>
                Must start with <code>/{slug}/</code>. End with <code>/**</code> to match everything below it.
              </small>
            </label>
            <label className="field">
              <span>Service URL</span>
              <input value={form.targetBaseUrl} onChange={set('targetBaseUrl')} type="url" maxLength={1000} required placeholder="http://localhost:9090" className="mono" />
            </label>
            <label className="field">
              <span>Service path prefix</span>
              <input value={form.targetPathPrefix} onChange={set('targetPathPrefix')} maxLength={500} required className="mono" />
            </label>
          </div>
          {preview && (
            <p className="preview">
              A request to <code>{GATEWAY_URL}{samplePath}</code> is sent to <code>{preview}</code>
            </p>
          )}
        </fieldset>

        <fieldset className="form-section">
          <legend>Checks</legend>
          <div className="field">
            <span id="methods-label">Allowed methods</span>
            <div className="method-picker" role="group" aria-labelledby="methods-label">
              {METHODS.map((method) => (
                <button
                  key={method}
                  type="button"
                  className={form.allowedMethods.includes(method) ? 'method-toggle selected' : 'method-toggle'}
                  aria-pressed={form.allowedMethods.includes(method)}
                  onClick={() => toggleMethod(method)}
                >
                  {method}
                </button>
              ))}
            </div>
          </div>
          <div className="form-grid">
            <label className="field">
              <span>Rate limit (requests per minute)</span>
              <input value={form.requestsPerMinute} onChange={set('requestsPerMinute')} type="number" min="1" placeholder="No limit" />
            </label>
            <label className="field">
              <span>Timeout (milliseconds)</span>
              <input value={form.responseTimeoutMs} onChange={set('responseTimeoutMs')} type="number" min="1" required />
            </label>
          </div>
          <div className="switch-grid">
            <Switch id="route-key" label="Require an API key" hint="Callers send X-API-Key." checked={form.apiKeyRequired} onChange={set('apiKeyRequired')} />
            <Switch id="route-idem" label="Safe retries" hint="A repeated POST with the same Idempotency-Key runs once." checked={form.idempotencyEnabled} onChange={set('idempotencyEnabled')} />
            <Switch id="route-active" label="Live" hint="Off routes answer 404." checked={form.active} onChange={set('active')} />
          </div>
        </fieldset>

        <fieldset className="form-section">
          <legend>Header rules</legend>
          <p className="muted">Add or remove headers on the way to your service, or on the way back to the caller.</p>
          {form.headerRules.map((rule, index) => (
            <div className="rule-row" key={index}>
              <select value={rule.direction} onChange={(event) => setRule(index, 'direction', event.target.value)} aria-label="Applies to">
                <option value="REQUEST">Request</option>
                <option value="RESPONSE">Response</option>
              </select>
              <select value={rule.action} onChange={(event) => setRule(index, 'action', event.target.value)} aria-label="Action">
                <option value="ADD">Set</option>
                <option value="REMOVE">Remove</option>
              </select>
              <input value={rule.headerName} onChange={(event) => setRule(index, 'headerName', event.target.value)} placeholder="Header name" required maxLength={200} aria-label="Header name" className="mono" />
              <input
                value={rule.headerValue}
                onChange={(event) => setRule(index, 'headerValue', event.target.value)}
                placeholder={rule.action === 'REMOVE' ? 'Not needed' : 'Value'}
                disabled={rule.action === 'REMOVE'}
                required={rule.action === 'ADD'}
                maxLength={2000}
                aria-label="Header value"
                className="mono"
              />
              <button type="button" className="icon-button" onClick={() => removeRule(index)} aria-label="Remove rule">
                <Trash2 size={16} />
              </button>
            </div>
          ))}
          <button type="button" className="button button-small" onClick={addRule}>
            <Plus size={14} aria-hidden="true" />
            Add header rule
          </button>
        </fieldset>

        {error && (
          <p className="form-error" role="alert">
            {error}
          </p>
        )}
        <div className="form-actions">
          <button type="button" className="button" onClick={onClose}>
            Cancel
          </button>
          <button type="submit" className="button button-primary" disabled={busy}>
            {route ? 'Save route' : 'Create route'}
          </button>
        </div>
      </form>
    </Modal>
  )
}

function RouteHistoryModal({ route, onClose }) {
  const { data, error, loading } = useLoader(() => tenantApi.routeVersions(route.routeId), [route.routeId])

  return (
    <Modal title={`History of ${route.routeId}`} description="Every change creates a new version. Saved configurations are kept even after deletion." onClose={onClose} size="wide">
      {loading && <LoadingState />}
      {error && <p className="form-error">{error.message}</p>}
      {data && (
        <ol className="history">
          {data.map((version) => (
            <li key={version.id ?? version.versionNumber}>
              <div className="history-head">
                <strong>Version {version.versionNumber}</strong>
                <span>{humanize(version.changeType)}</span>
                <span className="muted">{formatDateTime(version.createdAt)}</span>
              </div>
              <details>
                <summary>Show saved configuration</summary>
                <pre>{prettyJson(version.configurationSnapshot)}</pre>
              </details>
            </li>
          ))}
        </ol>
      )}
    </Modal>
  )
}

function prettyJson(text) {
  try {
    return JSON.stringify(JSON.parse(text), null, 2)
  } catch {
    return text
  }
}
