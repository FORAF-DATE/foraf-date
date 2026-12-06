import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import App from './App'
import './assets/styles.css'

if ('serviceWorker' in navigator && import.meta.env.PROD && window.isSecureContext) {
  window.addEventListener('load', () => {
    void navigator.serviceWorker.register(`${import.meta.env.BASE_URL}sw.js`).catch(() => undefined)
  })
}

// Remove the legacy credential left by versions that stored it in browser storage.
try {
  sessionStorage.removeItem('foraf-date.patient.token')
  localStorage.removeItem('foraf-date.patient.token')
} catch {
  // Some browser contexts disable storage.
}

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <App />
  </StrictMode>,
)
