import { useState } from 'react'
import { tenantApi } from '../api/endpoints'
import { useLoader } from '../hooks/useLoader'
import { useToast } from '../components/Toast'
import { ErrorState, LoadingState, PageHeader, StatusBadge } from '../components/ui'
import { formatDateTime } from '../utils/format'

export default function OrganizationProfilePage() {
  const { data, error, loading, reload } = useLoader(() => tenantApi.organization(), [])

  return (
    <>
      <PageHeader title="Organization" description="How your organization appears on the platform." />
      {loading && !data && <LoadingState />}
      {error && <ErrorState error={error} onRetry={reload} />}
      {data && <OrganizationDetails organization={data} onSaved={reload} />}
    </>
  )
}

function OrganizationDetails({ organization, onSaved }) {
  const toast = useToast()
  const [name, setName] = useState(organization.name)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  async function submit(event) {
    event.preventDefault()
    setBusy(true)
    setError('')
    try {
      await tenantApi.renameOrganization(name.trim())
      toast.success('Name saved', name.trim())
      onSaved()
    } catch (caught) {
      setError(caught.message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="two-columns">
      <section className="panel">
        <h2>Display name</h2>
        <form className="form" onSubmit={submit}>
          <label className="field">
            <span>Name</span>
            <input value={name} onChange={(event) => setName(event.target.value)} maxLength={150} required />
          </label>
          {error && (
            <p className="form-error" role="alert">
              {error}
            </p>
          )}
          <div className="form-actions form-actions-start">
            <button type="submit" className="button button-primary" disabled={busy || name.trim() === organization.name}>
              Save name
            </button>
          </div>
        </form>
      </section>

      <section className="panel">
        <h2>Details</h2>
        <dl className="details">
          <div>
            <dt>Path prefix</dt>
            <dd>
              <code>/{organization.slug}/</code>
              <small>Set by the platform admin. Every route path starts with it.</small>
            </dd>
          </div>
          <div>
            <dt>Status</dt>
            <dd>
              <StatusBadge tone={organization.status === 'ACTIVE' ? 'good' : 'warn'}>{organization.status.toLowerCase()}</StatusBadge>
            </dd>
          </div>
          <div>
            <dt>Created</dt>
            <dd>{formatDateTime(organization.createdAt)}</dd>
          </div>
          <div>
            <dt>Last changed</dt>
            <dd>{formatDateTime(organization.updatedAt)}</dd>
          </div>
        </dl>
      </section>
    </div>
  )
}
