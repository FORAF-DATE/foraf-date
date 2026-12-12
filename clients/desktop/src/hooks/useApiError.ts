import { useCallback } from 'react'
import { useNavigate } from 'react-router-dom'
import { describeApiError, type DescribedError } from '../utils/apiErrors'

/** Describes a failed call in Spanish and, when the session ended, sends the user back to sign in. */
export function useApiError(): (error: unknown) => DescribedError {
  const navigate = useNavigate()
  return useCallback((error: unknown) => {
    const described = describeApiError(error)
    if (described.sessionExpired) navigate('/iniciar-sesion', { replace: true })
    return described
  }, [navigate])
}
