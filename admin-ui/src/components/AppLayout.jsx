import { Link, NavLink, Navigate, Outlet } from 'react-router-dom'
import { Activity, Building2, History, KeyRound, LayoutDashboard, LogOut, Route } from 'lucide-react'
import { useAuth } from '../auth/AuthContext'
import { GateMark } from './ui'

const PLATFORM_NAV = [
  { to: '/overview', label: 'Overview', icon: LayoutDashboard },
  { to: '/organizations', label: 'Organizations', icon: Building2 },
  { to: '/analytics', label: 'Traffic', icon: Activity },
]

const TENANT_NAV = [
  { to: '/overview', label: 'Overview', icon: LayoutDashboard },
  { to: '/routes', label: 'Routes', icon: Route },
  { to: '/api-keys', label: 'API keys', icon: KeyRound },
  { to: '/analytics', label: 'Traffic', icon: Activity },
  { to: '/audit', label: 'Activity log', icon: History },
  { to: '/organization', label: 'Organization', icon: Building2 },
]

export default function AppLayout() {
  const { session, logout, isPlatformAdmin } = useAuth()
  const items = isPlatformAdmin ? PLATFORM_NAV : TENANT_NAV

  return (
    <div className="shell">
      <a className="skip-link" href="#main">
        Skip to content
      </a>
      <header className="topbar">
        <div className="topbar-inner">
          <Link to="/overview" className="brand">
            <GateMark />
            RouteWarden
          </Link>
          <nav className="main-nav" aria-label="Main">
            {items.map(({ to, label, icon: Icon }) => (
              <NavLink key={to} to={to}>
                <Icon size={16} aria-hidden="true" />
                {label}
              </NavLink>
            ))}
          </nav>
          <div className="account">
            <div className="account-name">
              <strong>{session.username}</strong>
              <span>{isPlatformAdmin ? 'Platform admin' : 'Organization admin'}</span>
            </div>
            <button type="button" className="button button-on-dark" onClick={() => logout()}>
              <LogOut size={16} aria-hidden="true" />
              Sign out
            </button>
          </div>
        </div>
      </header>
      <main id="main" className="page">
        <Outlet />
      </main>
    </div>
  )
}

export function RequireAuth({ children }) {
  const { session } = useAuth()
  return session ? children : <Navigate to="/login" replace />
}

export function RequireRole({ role, children }) {
  const { session } = useAuth()
  return session?.role === role ? children : <Navigate to="/overview" replace />
}
