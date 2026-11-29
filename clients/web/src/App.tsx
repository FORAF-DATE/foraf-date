import { useEffect, useState } from 'react'
import RegisterPage from './views/RegisterPage'

export default function App() {
  const [showSuccess, setShowSuccess] = useState(false)

  useEffect(() => {
    if (!showSuccess) {
      return
    }
    const timer = window.setTimeout(() => setShowSuccess(false), 4000)
    return () => window.clearTimeout(timer)
  }, [showSuccess])

  return (
    <main className="page">
      {showSuccess && (
        <div className="notice" role="status">
          Cuenta creada
        </div>
      )}
      <RegisterPage onRegistered={() => setShowSuccess(true)} />
    </main>
  )
}
