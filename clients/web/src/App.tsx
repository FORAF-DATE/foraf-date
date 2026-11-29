import { useEffect, useState } from 'react'
import { BrowserRouter, Navigate, Route, Routes, useNavigate } from 'react-router-dom'
import NativeBackButton from './NativeBackButton'
import ProtectedRoute from './ProtectedRoute'
import RegisterPage from './views/RegisterPage'
import SignInPage from './views/SignInPage'
import WelcomePage from './views/WelcomePage'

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
      {showSuccess && (
        <div className="notice" role="status">
          Cuenta creada
        </div>
      )}
      <Routes>
        <Route path="/" element={<Navigate to="/iniciar-sesion" replace />} />
        <Route path="/registro" element={<RegisterPage onRegistered={handleRegistered} />} />
        <Route path="/iniciar-sesion" element={<SignInPage />} />
        <Route path="/bienvenida" element={<ProtectedRoute><WelcomePage /></ProtectedRoute>} />
        <Route path="*" element={<Navigate to="/iniciar-sesion" replace />} />
      </Routes>
    </main>
  )
}

export default function App() {
  return (
    <BrowserRouter>
      <AppRoutes />
    </BrowserRouter>
  )
}
