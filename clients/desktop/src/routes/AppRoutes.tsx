import { Navigate, Outlet, Route, Routes } from 'react-router-dom'
import CatalogPage from '../pages/catalog/CatalogPage'
import StaffDashboardPage from '../pages/staff/StaffDashboardPage'
import StaffLayout from '../pages/staff/StaffLayout'
import StaffSignInPage from '../pages/staff/StaffSignInPage'

/** Centers the sign-in card; signed-in pages use the full-width shell instead. */
function AuthFrame() {
  return (
    <main className="page">
      <Outlet />
    </main>
  )
}

export function AppRoutes() {
  return (
    <Routes>
      <Route path="/" element={<Navigate to="/panel" replace />} />
      <Route element={<AuthFrame />}>
        <Route path="/iniciar-sesion" element={<StaffSignInPage />} />
      </Route>
      <Route element={<StaffLayout />}>
        <Route path="/panel" element={<StaffDashboardPage />} />
        <Route path="/catalogo" element={<CatalogPage />} />
      </Route>
      <Route path="*" element={<Navigate to="/iniciar-sesion" replace />} />
    </Routes>
  )
}

export default AppRoutes
