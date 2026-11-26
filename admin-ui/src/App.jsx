import { Navigate, Route, Routes } from 'react-router-dom'
import AppLayout, { RequireAuth, RequireRole } from './components/AppLayout'
import LoginPage from './pages/LoginPage'
import OverviewPage from './pages/OverviewPage'
import OrganizationsPage from './pages/OrganizationsPage'
import RoutesPage from './pages/RoutesPage'
import ApiKeysPage from './pages/ApiKeysPage'
import TrafficPage from './pages/TrafficPage'
import OrganizationProfilePage from './pages/OrganizationProfilePage'
import ActivityLogPage from './pages/ActivityLogPage'
import NotFoundPage from './pages/NotFoundPage'

// Keep this list in sync with SpaController in api-management-service,
// which serves index.html for these paths when the page is refreshed.
export default function App() {
  return (
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route
        element={
          <RequireAuth>
            <AppLayout />
          </RequireAuth>
        }
      >
        <Route index element={<Navigate to="/overview" replace />} />
        <Route path="/overview" element={<OverviewPage />} />
        <Route path="/analytics" element={<TrafficPage />} />
        <Route
          path="/organizations"
          element={
            <RequireRole role="PLATFORM_ADMIN">
              <OrganizationsPage />
            </RequireRole>
          }
        />
        <Route
          path="/routes"
          element={
            <RequireRole role="TENANT_ADMIN">
              <RoutesPage />
            </RequireRole>
          }
        />
        <Route
          path="/api-keys"
          element={
            <RequireRole role="TENANT_ADMIN">
              <ApiKeysPage />
            </RequireRole>
          }
        />
        <Route
          path="/organization"
          element={
            <RequireRole role="TENANT_ADMIN">
              <OrganizationProfilePage />
            </RequireRole>
          }
        />
        <Route
          path="/audit"
          element={
            <RequireRole role="TENANT_ADMIN">
              <ActivityLogPage />
            </RequireRole>
          }
        />
        <Route path="*" element={<NotFoundPage />} />
      </Route>
    </Routes>
  )
}
