import { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { clearSession, loadSession, saveSession, setToken, setUnauthorizedHandler } from '../api/client'
import { authApi } from '../api/endpoints'

const AuthContext = createContext(null)

/**
 * Keeps the signed-in user (JWT, username, role, organizationId) for the whole app.
 * The session lives in sessionStorage, so it ends when the browser tab is closed.
 */
export function AuthProvider({ children }) {
  const navigate = useNavigate()
  const [session, setSession] = useState(() => {
    const saved = loadSession()
    setToken(saved?.token ?? null)
    return saved
  })

  const logout = useCallback(
    (reason) => {
      clearSession()
      setToken(null)
      setSession(null)
      navigate('/login', { replace: true, state: reason ? { reason } : undefined })
    },
    [navigate],
  )

  useEffect(() => {
    setUnauthorizedHandler(() => logout('expired'))
  }, [logout])

  const login = useCallback(async (username, password) => {
    const response = await authApi.login(username, password)
    if (response.role !== 'PLATFORM_ADMIN' && response.role !== 'TENANT_ADMIN') {
      throw new Error('This is the gateway service account. Sign in with a platform or organization admin.')
    }
    const next = { token: response.token, username, role: response.role, organizationId: response.organizationId }
    saveSession(next)
    setToken(next.token)
    setSession(next)
    return next
  }, [])

  const value = useMemo(
    () => ({ session, login, logout, isPlatformAdmin: session?.role === 'PLATFORM_ADMIN' }),
    [session, login, logout],
  )

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export function useAuth() {
  return useContext(AuthContext)
}
