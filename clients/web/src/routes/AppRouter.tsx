import { Navigate, Route, Routes } from 'react-router-dom'
import { PATHS } from '../config/paths'
import { useNativeBackButton } from '../hooks/useNativeBackButton'
import NotFoundPage from '../pages/NotFoundPage'
import RegisterPage from '../pages/auth/RegisterPage'
import SignInPage from '../pages/auth/SignInPage'
import VerifyPage from '../pages/money/VerifyPage'
import VerifyOrderPage from '../pages/orders/VerifyOrderPage'
import DashboardPage from '../pages/DashboardPage'

export default function AppRouter() {
  useNativeBackButton()

  return (
    <main className="page">
      <Routes>
        <Route path={PATHS.root} element={<Navigate to={PATHS.home} replace />} />
        <Route path={PATHS.register} element={<RegisterPage />} />
        <Route path={PATHS.signIn} element={<SignInPage />} />
        <Route path={`${PATHS.verify}/:code`} element={<VerifyPage />} />
        <Route path={`${PATHS.verifyOrder}/:code`} element={<VerifyOrderPage />} />
        <Route path={`${PATHS.home}/*`} element={<DashboardPage />} />
        <Route path="*" element={<NotFoundPage />} />
      </Routes>
    </main>
  )
}
