// Small fetch wrapper shared by every API call in the app.
// It adds the JWT, turns error responses into readable messages,
// and signs the user out when a token is rejected (401).

const SESSION_KEY = 'routewarden-admin-session'
const { protocol, hostname } = window.location

/** The gateway itself (used in the "how to call your API" examples). */
export const GATEWAY_URL = `${protocol}//${hostname}:8080`

/** analytics-service: proxied in development, called directly on :8082 in production. */
export const ANALYTICS_URL = import.meta.env.DEV ? '/analytics-api' : `${protocol}//${hostname}:8082`

let token = null
let onUnauthorized = () => {}

export function setToken(value) {
  token = value
}

export function setUnauthorizedHandler(handler) {
  onUnauthorized = handler
}

export class ApiError extends Error {
  constructor(message, status) {
    super(message)
    this.status = status
  }
}

function correlationId() {
  return window.crypto?.randomUUID ? window.crypto.randomUUID() : `ui-${Date.now()}-${Math.random().toString(16).slice(2)}`
}

export async function request(url, { method = 'GET', body, allow404 = false, anonymous = false } = {}) {
  const headers = { Accept: 'application/json' }
  if (body !== undefined) headers['Content-Type'] = 'application/json'
  if (!anonymous && token) headers.Authorization = `Bearer ${token}`
  // Lets a change made here be found in the audit log (X-Correlation-ID column).
  if (method !== 'GET') headers['X-Correlation-ID'] = correlationId()

  let response
  try {
    response = await fetch(url, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) })
  } catch {
    const service = url.startsWith(ANALYTICS_URL) ? 'analytics-service' : 'api-management-service'
    throw new ApiError(`Can't reach ${service}. Check that it is running.`, 0)
  }

  if (response.status === 401 && !anonymous) {
    onUnauthorized()
    throw new ApiError('Your session has ended. Sign in again.', 401)
  }
  if (response.status === 404 && allow404) return null

  const isJson = (response.headers.get('content-type') || '').includes('application/json')
  const data = isJson ? await response.json() : null

  if (!response.ok) {
    let message = data?.message || `Request failed with status ${response.status}`
    if (data?.errors) {
      message += ': ' + Object.entries(data.errors).map(([field, problem]) => `${field} ${problem}`).join('; ')
    }
    throw new ApiError(message, response.status)
  }
  return data
}

export function loadSession() {
  try {
    const saved = JSON.parse(sessionStorage.getItem(SESSION_KEY))
    return saved?.token && saved?.role ? saved : null
  } catch {
    return null
  }
}

export function saveSession(session) {
  sessionStorage.setItem(SESSION_KEY, JSON.stringify(session))
}

export function clearSession() {
  sessionStorage.removeItem(SESSION_KEY)
}
