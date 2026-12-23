import React from 'react'
import ReactDOM from 'react-dom/client'
import App from './app/App'
import './assets/styles.css'

// Remove the legacy credential left by versions that stored it in browser storage.
try {
  sessionStorage.removeItem('foraf-date.staff.session')
  localStorage.removeItem('foraf-date.staff.session')
} catch {
  // Some browser contexts disable storage.
}

const rootElement = document.getElementById('root')

if (rootElement) {
  ReactDOM.createRoot(rootElement).render(
    <React.StrictMode>
      <App />
    </React.StrictMode>,
  )
}
