export function formatNumber(value) {
  return new Intl.NumberFormat().format(value ?? 0)
}

export function formatDateTime(value) {
  if (!value) return '—'
  return new Intl.DateTimeFormat(undefined, { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(value))
}

export function formatTime(value) {
  if (!value) return '—'
  return new Intl.DateTimeFormat(undefined, { hour: '2-digit', minute: '2-digit' }).format(new Date(value))
}

/** CREATE_ROUTE -> "Create route" */
export function humanize(code) {
  if (!code) return ''
  const text = code.toLowerCase().replace(/_/g, ' ')
  return text.charAt(0).toUpperCase() + text.slice(1)
}

/** "Food Fast!" -> "food-fast" */
export function slugify(text) {
  return text
    .toLowerCase()
    .trim()
    .replace(/[^a-z0-9]+/g, '-')
    .replace(/^-+|-+$/g, '')
}

/** Same rule as the gateway's TargetUrlBuilder: base + prefix + "/" + rest of the path. */
export function buildTargetUrl(baseUrl, pathPrefix, remainingPath = '') {
  const strip = (value) => (value || '').trim().replace(/\/+$/, '')
  const prefix = strip(pathPrefix)
  const remaining = (remainingPath || '').replace(/^\/+/, '')
  let url = strip(baseUrl) + prefix
  if (remaining) url += `/${remaining}`
  else if (!prefix) url += '/'
  return url
}

/** Example request path for a pattern: "/shop/orders/**" -> "/shop/orders/42". */
export function examplePath(pathPattern) {
  if (!pathPattern) return ''
  return pathPattern.endsWith('/**') ? `${pathPattern.slice(0, -3)}/42` : pathPattern
}

/** The part after the pattern's fixed prefix (what the gateway appends to the target). */
export function remainingOf(pathPattern, requestPath) {
  const prefix = pathPattern.endsWith('/**') ? pathPattern.slice(0, -3) : pathPattern
  return requestPath.startsWith(prefix) ? requestPath.slice(prefix.length) : ''
}

export const OUTCOME_LABELS = {
  FORWARDED: 'Forwarded to the service',
  ROUTE_NOT_FOUND: 'No matching route',
  METHOD_NOT_ALLOWED: 'Method not allowed',
  UNAUTHORIZED: 'Missing or invalid API key',
  RATE_LIMITED: 'Rate limited',
  POLICY_UNAVAILABLE: 'Rate limiter unavailable',
  PAYLOAD_TOO_LARGE: 'Request body too large',
  BAD_REQUEST: 'Bad request',
  IDEMPOTENT_REPLAY: 'Answered from saved response',
  IDEMPOTENCY_IN_PROGRESS: 'Duplicate still in progress',
  IDEMPOTENCY_KEY_REUSED: 'Idempotency key reused',
  TARGET_TIMEOUT: 'Service timed out',
  TARGET_UNAVAILABLE: 'Service unreachable',
  TARGET_ERROR: 'Gateway error',
}
