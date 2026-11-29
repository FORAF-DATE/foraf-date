import { HashRouter, Navigate, Route, Routes } from 'react-router-dom'
import ProtectedRoute from './ProtectedRoute'
import StaffDashboardPage from './views/StaffDashboardPage'
import StaffSignInPage from './views/StaffSignInPage'

export function AppRoutes() {
  return (
    <main className="page">
      <Routes>
        <Route path="/" element={<Navigate to="/iniciar-sesion" replace />} />
        <Route path="/iniciar-sesion" element={<StaffSignInPage />} />
        <Route
          path="/panel"
          element={
            <ProtectedRoute>
              <StaffDashboardPage />
            </ProtectedRoute>
          }
        />
        <Route path="*" element={<Navigate to="/iniciar-sesion" replace />} />
      </Routes>
    </main>
  )
}

export default function App() {
  return (
    <HashRouter>
      <AppRoutes />
    </HashRouter>
  )
}
