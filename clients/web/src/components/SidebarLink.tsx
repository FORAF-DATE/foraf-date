import type { ReactNode } from 'react'

interface SidebarLinkProps {
  active: boolean
  onClick: () => void
  icon: ReactNode
  children: ReactNode
}

export default function SidebarLink({ active, onClick, icon, children }: SidebarLinkProps) {
  return (
    <button
      type="button"
      className={`patient-sidebar-link${active ? ' is-active' : ''}`}
      aria-current={active ? 'page' : undefined}
      onClick={onClick}
    >
      <svg viewBox="0 0 24 24" aria-hidden="true">{icon}</svg>
      {children}
    </button>
  )
}
