import type { ReactNode } from 'react'

interface AuthCardProps {
  children: ReactNode
  wide?: boolean
  fullPage?: boolean
}

export default function AuthCard({ children, wide = false, fullPage = false }: AuthCardProps) {
  const classes = ['card']
  if (wide) classes.push('card-wide')
  if (fullPage) classes.push('card-full-page')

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
