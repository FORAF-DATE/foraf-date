import type { ReactNode } from 'react'

interface AuthCardProps {
  children: ReactNode
  wide?: boolean
}

export default function AuthCard({ children, wide = false }: AuthCardProps) {
  const classes = ['card', 'card-full-page']
  if (wide) classes.push('card-wide')

  return (
    <section className={classes.join(' ')}>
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
