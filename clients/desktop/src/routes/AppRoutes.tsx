import { Navigate, Route, Routes } from 'react-router-dom'
import StaffDashboardPage from '../pages/staff/StaffDashboardPage'
import StaffSignInPage from '../pages/staff/StaffSignInPage'

export function AppRoutes() {
  return (
    <main className="page">
      <Routes>
        <Route path="/" element={<Navigate to="/panel" replace />} />
        <Route path="/iniciar-sesion" element={<StaffSignInPage />} />
        <Route path="/panel" element={<StaffDashboardPage />} />
        <Route path="*" element={<Navigate to="/iniciar-sesion" replace />} />
      </Routes>
    </main>
  )
}

export default AppRoutes
