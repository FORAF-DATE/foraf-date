import { Navigate, Outlet, Route, Routes } from 'react-router-dom'
import CatalogPage from '../pages/catalog/CatalogPage'
import PricePage from '../pages/catalog/PricePage'
import ProfilePage from '../pages/ophthalmologist/ProfilePage'
import SpecialistsPage from '../pages/specialists/SpecialistsPage'
import StaffAccountsPage from '../pages/staff/StaffAccountsPage'
import StaffDashboardPage from '../pages/StaffDashboardPage'
import StaffLayout from '../components/layout/StaffLayout'
import StaffSignInPage from '../pages/auth/StaffSignInPage'

/** Centers the sign-in card; signed-in pages use the full-width shell instead. */
function AuthFrame() {
  return (
    <main className="page">
      <Outlet />
    </main>
  )
}

export function AppRouter() {
  return (
    <Routes>
      <Route path="/" element={<Navigate to="/panel" replace />} />
      <Route element={<AuthFrame />}>
        <Route path="/iniciar-sesion" element={<StaffSignInPage />} />
      </Route>
      <Route element={<StaffLayout />}>
        <Route path="/panel" element={<StaffDashboardPage />} />
        <Route path="/catalogo" element={<CatalogPage />} />
        <Route path="/precio" element={<PricePage />} />
        <Route path="/especialistas" element={<SpecialistsPage />} />
        <Route path="/personal" element={<StaffAccountsPage />} />
        <Route path="/perfil" element={<ProfilePage />} />
      </Route>
      <Route path="*" element={<Navigate to="/iniciar-sesion" replace />} />
    </Routes>
  )
}

export default AppRouter
