import { useEffect, useRef } from 'react'
import { useLocation, useNavigate, useNavigationType } from 'react-router-dom'
import { App as CapacitorApp } from '@capacitor/app'
import { Capacitor, type PluginListenerHandle } from '@capacitor/core'

/** Makes the Android back button walk the in-app history and leave the app from its first screen. */
export function useNativeBackButton() {
  const navigate = useNavigate()
  const location = useLocation()
  const navigationType = useNavigationType()
  const history = useRef<string[]>([location.key])

  useEffect(() => {
    const current = history.current
    if (current[current.length - 1] === location.key) {
      return
    }

    if (navigationType === 'REPLACE') {
      history.current = [location.key]
      return
    }

    if (navigationType === 'POP') {
      const index = current.indexOf(location.key)
      history.current = index >= 0 ? current.slice(0, index + 1) : [...current, location.key]
      return
    }

    history.current = [...current, location.key]
  }, [location.key, navigationType])

  useEffect(() => {
    if (!Capacitor.isNativePlatform()) {
      return
    }

    let listener: PluginListenerHandle | undefined
    let disposed = false

    void CapacitorApp.addListener('backButton', ({ canGoBack }) => {
      if (canGoBack || history.current.length > 1) {
        navigate(-1)
        return
      }
      void CapacitorApp.exitApp()
    }).then((handle) => {
      if (disposed) {
        void handle.remove()
        return
      }
      listener = handle
    })

    return () => {
      disposed = true
      void listener?.remove()
    }
  }, [navigate])
}
