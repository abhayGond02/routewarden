import { useMemo, useState } from 'react'
import { Plus, Search } from 'lucide-react'
import { platformApi } from '../api/endpoints'
import { useLoader } from '../hooks/useLoader'
import Modal from '../components/Modal'
import { useToast } from '../components/Toast'
import { EmptyState, ErrorState, LoadingState, PageHeader, Switch } from '../components/ui'
import { formatDateTime, slugify } from '../utils/format'

const STATUSES = ['PENDING', 'ACTIVE', 'SUSPENDED']

export default function OrganizationsPage() {
  const toast = useToast()
  const { data, error, loading, reload } = useLoader(() => platformApi.organizations(), [])
  const [search, setSearch] = useState('')
  const [editing, setEditing] = useState(null)
  const [adminFor, setAdminFor] = useState(null)

  const organizations = useMemo(() => {
    const text = search.trim().toLowerCase()
    return (data ?? []).filter(
      (organization) => !text || organization.name.toLowerCase().includes(text) || organization.slug.includes(text),
    )
  }, [data, search])

  async function changeStatus(organization, status) {
    try {
      await platformApi.setOrganizationStatus(organization.id, status)
      toast.success('Status changed', `${organization.name} is now ${status.toLowerCase()}.`)
      reload()
    } catch (caught) {
      toast.error('Status not changed', caught.message)
    }
  }

  async function remove(organization) {
    if (!window.confirm(`Delete ${organization.name}? Its admin can no longer sign in and its routes stop working.`)) return
    try {
      await platformApi.deleteOrganization(organization.id)
      toast.success('Organization deleted', organization.name)
      reload()
    } catch (caught) {
      toast.error('Organization not deleted', caught.message)
    }
  }

  return (
    <>
      <PageHeader
        title="Organizations"
        description="Each organization gets its own admin account, routes, API keys and gateway path prefix."
        actions={
          <button type="button" className="button button-primary" onClick={() => setEditing({})}>
            <Plus size={16} aria-hidden="true" />
            New organization
          </button>
        }
      />

      {loading && !data && <LoadingState />}
      {error && <ErrorState error={error} onRetry={reload} />}

      {data && (
        <section className="table-panel">
          <div className="table-tools">
            <label className="search">
              <Search size={16} aria-hidden="true" />
              <input
                value={search}
                onChange={(event) => setSearch(event.target.value)}
                placeholder="Search by name or path prefix"
                aria-label="Search organizations"
              />
            </label>
          </div>
          {organizations.length === 0 ? (
            <EmptyState title={data.length ? 'No organization matches your search' : 'No organizations yet'}>
              {data.length ? 'Try a different name.' : 'Create the first organization, then give it an admin and activate it.'}
            </EmptyState>
          ) : (
            <div className="table-scroll">
              <table>
                <thead>
                  <tr>
                    <th scope="col">Organization</th>
                    <th scope="col">Status</th>
                    <th scope="col">Created</th>
                    <th scope="col" className="align-right">
                      <span className="visually-hidden">Actions</span>
                    </th>
                  </tr>
                </thead>
                <tbody>
                  {organizations.map((organization) => (
                    <tr key={organization.id}>
                      <td>
                        <strong>{organization.name}</strong>
                        <code className="cell-code">/{organization.slug}/</code>
                      </td>
                      <td>
                        <select
                          className={`status-select status-${organization.status.toLowerCase()}`}
                          value={organization.status}
                          onChange={(event) => changeStatus(organization, event.target.value)}
                          aria-label={`Status of ${organization.name}`}
                        >
                          {STATUSES.map((status) => (
                            <option key={status} value={status}>
                              {status.charAt(0) + status.slice(1).toLowerCase()}
                            </option>
                          ))}
                        </select>
                      </td>
                      <td className="cell-muted">{formatDateTime(organization.createdAt)}</td>
                      <td>
                        <div className="row-actions">
                          <button type="button" className="button button-small" onClick={() => setAdminFor(organization)}>
                            Admin account
                          </button>
                          <button type="button" className="button button-small" onClick={() => setEditing(organization)}>
                            Edit
                          </button>
                          <button type="button" className="button button-small button-danger" onClick={() => remove(organization)}>
                            Delete
                          </button>
                        </div>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </section>
      )}

      {editing && (
        <OrganizationModal
          organization={editing.id ? editing : null}
          onClose={() => setEditing(null)}
          onSaved={() => {
            setEditing(null)
            reload()
          }}
        />
      )}
      {adminFor && <TenantAdminModal organization={adminFor} onClose={() => setAdminFor(null)} />}
    </>
  )
}

function OrganizationModal({ organization, onClose, onSaved }) {
  const toast = useToast()
  const [name, setName] = useState(organization?.name ?? '')
  const [slug, setSlug] = useState(organization?.slug ?? '')
  const [slugEdited, setSlugEdited] = useState(Boolean(organization))
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  async function submit(event) {
    event.preventDefault()
    setBusy(true)
    setError('')
    try {
      const body = { name: name.trim(), slug: slug.trim() }
      if (organization) await platformApi.updateOrganization(organization.id, body)
      else await platformApi.createOrganization(body)
      toast.success(organization ? 'Organization saved' : 'Organization created', organization ? body.name : `${body.name} is waiting for activation.`)
      onSaved()
    } catch (caught) {
      setError(caught.message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <Modal title={organization ? 'Edit organization' : 'New organization'} onClose={onClose}>
      <form className="form" onSubmit={submit}>
        <label className="field">
          <span>Name</span>
          <input
            value={name}
            maxLength={150}
            required
            autoFocus
            onChange={(event) => {
              setName(event.target.value)
              if (!slugEdited) setSlug(slugify(event.target.value))
            }}
          />
        </label>
        <label className="field">
          <span>Path prefix</span>
          <input
            value={slug}
            maxLength={100}
            required
            pattern="[a-z0-9]+(-[a-z0-9]+)*"
            onChange={(event) => {
              setSlug(event.target.value)
              setSlugEdited(true)
            }}
          />
          <small>
            Lowercase letters, numbers and hyphens. All of this organization&apos;s routes start with <code>/{slug || 'prefix'}/</code>.
          </small>
        </label>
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
            {organization ? 'Save organization' : 'Create organization'}
          </button>
        </div>
      </form>
    </Modal>
  )
}

function TenantAdminModal({ organization, onClose }) {
  const toast = useToast()
  const { data: admin, loading, error: loadError } = useLoader(() => platformApi.tenantAdmin(organization.id), [organization.id])
  const [form, setForm] = useState(null)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  const values = form ?? {
    username: admin?.username ?? `${organization.slug}-admin`,
    password: '',
    enabled: admin?.enabled ?? true,
  }
  const update = (field, value) => setForm({ ...values, [field]: value })

  async function submit(event) {
    event.preventDefault()
    setBusy(true)
    setError('')
    try {
      await platformApi.saveTenantAdmin(organization.id, { ...values, username: values.username.trim() }, Boolean(admin))
      toast.success(admin ? 'Admin account saved' : 'Admin account created', `${values.username} can sign in once ${organization.name} is active.`)
      onClose()
    } catch (caught) {
      setError(caught.message)
    } finally {
      setBusy(false)
    }
  }

  async function remove() {
    if (!window.confirm(`Delete ${admin.username}? This cannot be undone.`)) return
    try {
      await platformApi.deleteTenantAdmin(organization.id)
      toast.success('Admin account deleted', admin.username)
      onClose()
    } catch (caught) {
      setError(caught.message)
    }
  }

  return (
    <Modal title="Admin account" description={`The person who manages ${organization.name}'s routes and keys.`} onClose={onClose}>
      {loading ? (
        <LoadingState />
      ) : loadError ? (
        <p className="form-error">{loadError.message}</p>
      ) : (
        <form className="form" onSubmit={submit}>
          <label className="field">
            <span>Username</span>
            <input value={values.username} maxLength={100} required onChange={(event) => update('username', event.target.value)} />
          </label>
          <label className="field">
            <span>{admin ? 'New password' : 'Password'}</span>
            <input
              type="password"
              value={values.password}
              minLength={8}
              maxLength={100}
              required
              autoComplete="new-password"
              onChange={(event) => update('password', event.target.value)}
            />
            <small>At least 8 characters.{admin ? ' Saving always sets a new password.' : ''}</small>
          </label>
          <Switch
            id="admin-enabled"
            label="Can sign in"
            hint="Turn off to block this account without deleting it."
            checked={values.enabled}
            onChange={(event) => update('enabled', event.target.checked)}
          />
          {error && (
            <p className="form-error" role="alert">
              {error}
            </p>
          )}
          <div className="form-actions">
            {admin && (
              <button type="button" className="button button-danger push-left" onClick={remove}>
                Delete account
              </button>
            )}
            <button type="button" className="button" onClick={onClose}>
              Cancel
            </button>
            <button type="submit" className="button button-primary" disabled={busy}>
              {admin ? 'Save account' : 'Create account'}
            </button>
          </div>
        </form>
      )}
    </Modal>
  )
}
