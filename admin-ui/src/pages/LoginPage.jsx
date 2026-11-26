import { useState } from 'react'
import { Navigate, useLocation, useNavigate } from 'react-router-dom'
import { Eye, EyeOff } from 'lucide-react'
import { useAuth } from '../auth/AuthContext'
import RouteStrip from '../components/RouteStrip'
import { GateMark } from '../components/ui'

const DEMO_ACCOUNTS = [
  { label: 'Platform admin', username: 'platform-admin', password: 'platform123' },
  { label: 'FoodFast admin', username: 'foodfast-admin', password: 'foodfast123' },
]

export default function LoginPage() {
  const { session, login } = useAuth()
  const location = useLocation()
  const navigate = useNavigate()
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [showPassword, setShowPassword] = useState(false)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  if (session) return <Navigate to="/overview" replace />

  async function submit(event) {
    event.preventDefault()
    setBusy(true)
    setError('')
    try {
      await login(username.trim(), password)
      navigate('/overview', { replace: true })
    } catch (caught) {
      setError(caught.message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="login">
      <section className="login-intro">
        <div className="brand brand-large">
          <GateMark size={28} />
          RouteWarden
        </div>
        <div className="login-story">
          <h1>Every API call passes one gate.</h1>
          <p>
            Connect your services to a single gateway, give each client an API key, set rate limits and see every
            request that comes through.
          </p>
          <figure className="login-figure">
            <figcaption>What happens to a request on its way to your service</figcaption>
            <RouteStrip
              vertical
              path="GET /foodfast/orders/42"
              steps={[
                { label: 'API key' },
                { label: '60/min' },
                { label: 'Safe retries' },
                { label: '2 header rules' },
                { label: '3000 ms' },
              ]}
              target="orders-service/v1/orders/42"
            />
          </figure>
        </div>
      </section>

      <section className="login-panel">
        <form className="login-form" onSubmit={submit}>
          <h2>Sign in</h2>
          {location.state?.reason === 'expired' && (
            <p className="notice">Your session ended. Sign in again to continue.</p>
          )}

          <label className="field">
            <span>Username</span>
            <input
              value={username}
              onChange={(event) => setUsername(event.target.value)}
              autoComplete="username"
              required
              autoFocus
            />
          </label>

          <label className="field">
            <span>Password</span>
            <span className="input-with-action">
              <input
                type={showPassword ? 'text' : 'password'}
                value={password}
                onChange={(event) => setPassword(event.target.value)}
                autoComplete="current-password"
                required
              />
              <button
                type="button"
                className="icon-button"
                onClick={() => setShowPassword((value) => !value)}
                aria-label={showPassword ? 'Hide password' : 'Show password'}
              >
                {showPassword ? <EyeOff size={16} /> : <Eye size={16} />}
              </button>
            </span>
          </label>

          {error && (
            <p className="form-error" role="alert">
              {error}
            </p>
          )}

          <button type="submit" className="button button-primary button-block" disabled={busy}>
            {busy ? 'Signing in…' : 'Sign in'}
          </button>

          <div className="demo-accounts">
            <p>Try a demo account</p>
            <div>
              {DEMO_ACCOUNTS.map((account) => (
                <button
                  key={account.username}
                  type="button"
                  className="button button-secondary"
                  onClick={() => {
                    setUsername(account.username)
                    setPassword(account.password)
                  }}
                >
                  {account.label}
                </button>
              ))}
            </div>
          </div>
        </form>
      </section>
    </div>
  )
}
