import { useState, type ChangeEvent, type FormEvent } from 'react'
import { useLocation, useNavigate } from 'react-router-dom'
import { PATHS } from '../config/paths'
import { signInStaff } from '../services/authService'
import type { StaffSignInField } from '../types/staff'
import { ApiConnectionError, ApiRequestError } from '../utils/errors'
import { describeSignInError, validateSignIn, type SignInErrors, type SignInValues } from '../utils/staffSignIn'

/** The staff sign-in form: values, errors, the submit and retrying after a lost connection. */
export function useStaffSignIn() {
  const navigate = useNavigate()
  const location = useLocation()
  const [values, setValues] = useState<SignInValues>({ username: '', password: '' })
  const [fieldErrors, setFieldErrors] = useState<SignInErrors>({})
  const [formError, setFormError] = useState<string | null>(() => {
    const state = location.state as { message?: unknown } | null
    return typeof state?.message === 'string' ? state.message : null
  })
  const [connectionFailed, setConnectionFailed] = useState(false)
  const [isSubmitting, setIsSubmitting] = useState(false)

  function change(event: ChangeEvent<HTMLInputElement>) {
    const field = event.target.name as StaffSignInField
    const value = event.target.value
    setValues((current) => ({ ...current, [field]: value }))
    setFieldErrors((current) => {
      const next = { ...current }
      delete next[field]
      return next
    })
    setFormError(null)
    setConnectionFailed(false)
  }

  async function signIn() {
    setConnectionFailed(false)
    const errors = validateSignIn(values)
    if (Object.keys(errors).length > 0) {
      setFieldErrors(errors)
      setFormError(null)
      return
    }

    setIsSubmitting(true)
    setFieldErrors({})
    setFormError(null)

    try {
      await signInStaff(values)
      navigate(PATHS.panel, { replace: true })
    } catch (error) {
      if (error instanceof ApiRequestError) {
        const described = describeSignInError(error.code, error.field)
        if (described.field) setFieldErrors({ [described.field]: described.message })
        else setFormError(described.message)
      } else if (error instanceof ApiConnectionError) {
        setFormError(error.message)
        setConnectionFailed(true)
      } else {
        setFormError('No pudimos iniciar sesión. Inténtalo de nuevo.')
      }
    } finally {
      setIsSubmitting(false)
    }
  }

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    void signIn()
  }

  return { values, fieldErrors, formError, connectionFailed, isSubmitting, change, submit, retry: () => void signIn() }
}
