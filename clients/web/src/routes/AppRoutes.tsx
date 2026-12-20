import { useEffect, useState } from 'react'
import { Navigate, Route, Routes, useNavigate } from 'react-router-dom'
import Notice from '../components/Notice'
import NativeBackButton from '../components/native/NativeBackButton'
import NotFoundPage from '../pages/patient/NotFoundPage'
import RegisterPage from '../pages/patient/RegisterPage'
import SignInPage from '../pages/patient/SignInPage'
import WelcomePage from '../pages/patient/WelcomePage'

export function AppRoutes() {
  const navigate = useNavigate()
  const [showSuccess, setShowSuccess] = useState(false)

  useEffect(() => {
    if (!showSuccess) {
      return
    }
    const timer = window.setTimeout(() => setShowSuccess(false), 4000)
    return () => window.clearTimeout(timer)
  }, [showSuccess])

  function handleRegistered() {
    setShowSuccess(true)
    navigate('/iniciar-sesion')
  }

  return (
    <main className="page">
      <NativeBackButton />
      {showSuccess && <Notice>Cuenta creada</Notice>}
      <Routes>
        <Route path="/" element={<Navigate to="/bienvenida" replace />} />
        <Route path="/registro" element={<RegisterPage onRegistered={handleRegistered} />} />
        <Route path="/iniciar-sesion" element={<SignInPage />} />
        <Route path="/bienvenida" element={<WelcomePage />} />
        <Route path="*" element={<NotFoundPage />} />
      </Routes>
    </main>
  )
}

export default AppRoutes
