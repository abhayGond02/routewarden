import { useState } from 'react'
import { Plus } from 'lucide-react'
import { GATEWAY_URL } from '../api/client'
import { tenantApi } from '../api/endpoints'
import { useLoader } from '../hooks/useLoader'
import Modal from '../components/Modal'
import { useToast } from '../components/Toast'
import { CodeBlock, EmptyState, ErrorState, LoadingState, PageHeader, StatusBadge } from '../components/ui'
import { formatDateTime } from '../utils/format'

export default function ApiKeysPage() {
  const toast = useToast()
  const { data, error, loading, reload } = useLoader(
    () => Promise.all([tenantApi.apiKeys(), tenantApi.organization()]),
    [],
  )
  const [creating, setCreating] = useState(false)
  const [newKey, setNewKey] = useState(null)

  async function revoke(key) {
    if (!window.confirm(`Revoke "${key.name}"? Applications using it will get 401 from the gateway within seconds.`)) return
    try {
      await tenantApi.revokeApiKey(key.id)
      toast.success('API key revoked', `${key.name} no longer works.`)
      reload()
    } catch (caught) {
      toast.error('API key not revoked', caught.message)
    }
  }

  const keys = data?.[0] ?? []
  const slug = data?.[1]?.slug ?? 'your-prefix'

  return (
    <>
      <PageHeader
        title="API keys"
        description="Give each application that calls your API its own key, so you can revoke one without affecting the others."
        actions={
          <button type="button" className="button button-primary" onClick={() => setCreating(true)}>
            <Plus size={16} aria-hidden="true" />
            New API key
          </button>
        }
      />

      {loading && !data && <LoadingState />}
      {error && <ErrorState error={error} onRetry={reload} />}

      {data && (
        <section className="table-panel">
          {keys.length === 0 ? (
            <EmptyState
              title="No API keys yet"
              action={
                <button type="button" className="button button-primary" onClick={() => setCreating(true)}>
                  Create an API key
                </button>
              }
            >
              Routes that require an API key reject every request until you create one.
            </EmptyState>
          ) : (
            <div className="table-scroll">
              <table>
                <thead>
                  <tr>
                    <th scope="col">Application</th>
                    <th scope="col">Key starts with</th>
                    <th scope="col">Status</th>
                    <th scope="col">Created</th>
                    <th scope="col" className="align-right">
                      <span className="visually-hidden">Actions</span>
                    </th>
                  </tr>
                </thead>
                <tbody>
                  {keys.map((key) => (
                    <tr key={key.id}>
                      <td>
                        <strong>{key.name}</strong>
                      </td>
                      <td>
                        <code className="cell-code">{key.keyPrefix}…</code>
                      </td>
                      <td>
                        <StatusBadge tone={key.active ? 'good' : 'bad'}>{key.active ? 'Active' : 'Revoked'}</StatusBadge>
                      </td>
                      <td className="cell-muted">
                        {formatDateTime(key.createdAt)}
                        {key.revokedAt && <span className="cell-note">Revoked {formatDateTime(key.revokedAt)}</span>}
                      </td>
                      <td>
                        <div className="row-actions">
                          {key.active && (
                            <button type="button" className="button button-small button-danger" onClick={() => revoke(key)}>
                              Revoke
                            </button>
                          )}
                        </div>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
          <p className="table-footnote">RouteWarden stores only a fingerprint (SHA-256 hash) of each key, so a lost key cannot be shown again. Create a new one instead.</p>
        </section>
      )}

      <section className="panel">
        <h2>Using a key</h2>
        <p className="muted">Send the key in the X-API-Key header. The gateway removes it before the request reaches your service.</p>
        <CodeBlock>{`curl ${GATEWAY_URL}/${slug}/orders/42 \\\n  -H "X-API-Key: gk_your_key"`}</CodeBlock>
      </section>

      {creating && (
        <CreateKeyModal
          onClose={() => setCreating(false)}
          onCreated={(created) => {
            setCreating(false)
            setNewKey(created)
            reload()
          }}
        />
      )}
      {newKey && <NewKeyModal apiKey={newKey} onClose={() => setNewKey(null)} />}
    </>
  )
}

function CreateKeyModal({ onClose, onCreated }) {
  const [name, setName] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  async function submit(event) {
    event.preventDefault()
    setBusy(true)
    setError('')
    try {
      onCreated(await tenantApi.createApiKey(name.trim()))
    } catch (caught) {
      setError(caught.message)
      setBusy(false)
    }
  }

  return (
    <Modal title="New API key" onClose={onClose}>
      <form className="form" onSubmit={submit}>
        <label className="field">
          <span>Which application will use it?</span>
          <input value={name} onChange={(event) => setName(event.target.value)} maxLength={100} required autoFocus placeholder="Mobile app" />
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
            Create key
          </button>
        </div>
      </form>
    </Modal>
  )
}

function NewKeyModal({ apiKey, onClose }) {
  return (
    <Modal title={`Key for ${apiKey.name}`} description="Copy it now. For security it is never shown again." onClose={onClose}>
      <CodeBlock label="Copy key">{apiKey.apiKey}</CodeBlock>
      <div className="form-actions">
        <button type="button" className="button button-primary" onClick={onClose}>
          I have saved it
        </button>
      </div>
    </Modal>
  )
}
