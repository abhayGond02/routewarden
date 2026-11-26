// Every backend endpoint the console uses, in one place.
import { ANALYTICS_URL, request } from './client'

function query(params) {
  const search = new URLSearchParams()
  Object.entries(params).forEach(([key, value]) => {
    if (value !== undefined && value !== null && value !== '') search.set(key, value)
  })
  const text = search.toString()
  return text ? `?${text}` : ''
}

export const authApi = {
  login: (username, password) =>
    request('/api/auth/login', { method: 'POST', body: { username, password }, anonymous: true }),
}

/** Platform admin: organizations and their tenant administrator. */
export const platformApi = {
  organizations: () => request('/api/platform/organizations'),
  createOrganization: (body) => request('/api/platform/organizations', { method: 'POST', body }),
  updateOrganization: (id, body) => request(`/api/platform/organizations/${id}`, { method: 'PUT', body }),
  setOrganizationStatus: (id, status) =>
    request(`/api/platform/organizations/${id}/status`, { method: 'PATCH', body: { status } }),
  deleteOrganization: (id) => request(`/api/platform/organizations/${id}`, { method: 'DELETE' }),
  tenantAdmin: (id) => request(`/api/platform/organizations/${id}/tenant-admin`, { allow404: true }),
  saveTenantAdmin: (id, body, exists) =>
    request(`/api/platform/organizations/${id}/tenant-admin`, { method: exists ? 'PUT' : 'POST', body }),
  deleteTenantAdmin: (id) => request(`/api/platform/organizations/${id}/tenant-admin`, { method: 'DELETE' }),
}

/** Tenant admin: everything inside their own organization. */
export const tenantApi = {
  organization: () => request('/api/tenant/organization'),
  renameOrganization: (name) => request('/api/tenant/organization', { method: 'PUT', body: { name } }),
  routes: () => request('/api/tenant/routes'),
  createRoute: (body) => request('/api/tenant/routes', { method: 'POST', body }),
  updateRoute: (id, body) => request(`/api/tenant/routes/${id}`, { method: 'PUT', body }),
  setRouteActive: (id, active) => request(`/api/tenant/routes/${id}/status`, { method: 'PATCH', body: { active } }),
  deleteRoute: (id) => request(`/api/tenant/routes/${id}`, { method: 'DELETE' }),
  routeVersions: (routeId) => request(`/api/tenant/route-versions/${encodeURIComponent(routeId)}`),
  auditRecords: () => request('/api/tenant/audit-records'),
  apiKeys: () => request('/api/tenant/api-keys'),
  createApiKey: (name) => request('/api/tenant/api-keys', { method: 'POST', body: { name } }),
  revokeApiKey: (id) => request(`/api/tenant/api-keys/${id}`, { method: 'DELETE' }),
}

/** analytics-service (port 8082). Tenants always get their own organization's data. */
export const analyticsApi = {
  summary: (params) => request(`${ANALYTICS_URL}/api/analytics/summary${query(params)}`),
  routes: (params) => request(`${ANALYTICS_URL}/api/analytics/routes${query(params)}`),
  timeline: (params) => request(`${ANALYTICS_URL}/api/analytics/timeline${query(params)}`),
  events: (params) => request(`${ANALYTICS_URL}/api/analytics/events${query(params)}`),
}
