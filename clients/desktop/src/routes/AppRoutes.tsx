import { Navigate, Route, Routes } from 'react-router-dom'
import StaffDashboardPage from '../pages/staff/StaffDashboardPage'
import StaffSignInPage from '../pages/staff/StaffSignInPage'
import ProtectedRoute from './ProtectedRoute'

export function AppRoutes() {
  return (
    <main className="page">
      <Routes>
        <Route path="/" element={<Navigate to="/iniciar-sesion" replace />} />
        <Route path="/iniciar-sesion" element={<StaffSignInPage />} />
        <Route path="/panel" element={<ProtectedRoute><StaffDashboardPage /></ProtectedRoute>} />
        <Route path="*" element={<Navigate to="/iniciar-sesion" replace />} />
      </Routes>
    </main>
  )
}

export default AppRoutes
