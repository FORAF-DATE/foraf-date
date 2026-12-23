import { useEffect, useState } from 'react'
import { useLocation, useNavigate } from 'react-router-dom'

/** Shows the "account created" notice for a few seconds after the registration. */
export function useAccountCreatedNotice(created: boolean) {
  const navigate = useNavigate()
  const { pathname } = useLocation()
  const [visible, setVisible] = useState(created)

  useEffect(() => {
    if (!visible) return
    // Drop the navigation state so a page reload does not show the notice again.
    navigate(pathname, { replace: true, state: null })
    const timer = window.setTimeout(() => setVisible(false), 4000)
    return () => window.clearTimeout(timer)
  }, [visible, navigate, pathname])

  return visible
}
