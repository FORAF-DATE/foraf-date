import { type ReactNode } from 'react'
import { Navigate } from 'react-router-dom'
import { getStaffSession } from '../services/session'

interface ProtectedRouteProps {
  children: ReactNode
}

export default function ProtectedRoute({ children }: ProtectedRouteProps) {
  const session = getStaffSession()
  if (!session || !session.token) {
    return <Navigate to="/iniciar-sesion" replace />
  }

  return <>{children}</>
}
