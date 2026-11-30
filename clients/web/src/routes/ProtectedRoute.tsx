import type { ReactNode } from 'react'
import { Navigate, useLocation } from 'react-router-dom'
import { getToken } from '../services/session'

interface ProtectedRouteProps {
  children: ReactNode
}

export default function ProtectedRoute({ children }: ProtectedRouteProps) {
  const location = useLocation()

  if (!getToken()) {
    return <Navigate to="/iniciar-sesion" replace state={{ from: location.pathname }} />
  }

  return <>{children}</>
}
