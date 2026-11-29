import type { ReactNode } from 'react'

interface AuthCardProps {
  children: ReactNode
  className?: string
}

export default function AuthCard({ children, className }: AuthCardProps) {
  return (
    <section className={className ? `card ${className}` : 'card'}>
      <header className="topbar">
        <span className="brand-badge" aria-hidden="true">
          F
        </span>
        <span className="brand">FORAF-DATE</span>
      </header>

      <div className="card-body">
        <div className="form-container">{children}</div>
      </div>
    </section>
  )
}
