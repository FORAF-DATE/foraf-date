import { Navigate, Route, Routes } from 'react-router-dom'
import NativeBackButton from '../components/NativeBackButton/NativeBackButton'
import NotFoundPage from '../pages/NotFoundPage/NotFoundPage'
import RegisterPage from '../pages/RegisterPage/RegisterPage'
import SignInPage from '../pages/SignInPage/SignInPage'
import WelcomePage from '../pages/WelcomePage/WelcomePage'

export function AppRoutes() {
  return (
    <main className="page">
      <NativeBackButton />
      <Routes>
        <Route path="/" element={<Navigate to="/bienvenida" replace />} />
        <Route path="/registro" element={<RegisterPage />} />
        <Route path="/iniciar-sesion" element={<SignInPage />} />
        <Route path="/bienvenida" element={<WelcomePage />} />
        <Route path="*" element={<NotFoundPage />} />
      </Routes>
    </main>
  )
}

export default AppRoutes
