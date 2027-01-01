import type { ReactNode } from 'react'
import SidebarLink from './SidebarLink'

export type Section = 'home' | 'booking' | 'appointments' | 'money' | 'history' | 'orders' | 'profile'

interface SidebarProps {
  username: string
  activeSection: Section
  onSelect: (section: Section) => void
  footer: ReactNode
}

export default function Sidebar({ username, activeSection, onSelect, footer }: SidebarProps) {
  return (
    <aside className="patient-sidebar" aria-label="Menú del paciente">
      <div className="patient-sidebar-account">
        <span className="patient-avatar" aria-hidden="true">{username.slice(0, 1).toUpperCase()}</span>
        <div>
          <strong>Paciente</strong>
          <span>{username}</span>
        </div>
      </div>
      <nav className="patient-sidebar-nav">
        <SidebarLink
          active={activeSection === 'home'}
          onClick={() => onSelect('home')}
          icon={<path d="m3 10 9-7 9 7v10a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z" />}
        >
          Inicio
        </SidebarLink>
        <SidebarLink
          active={activeSection === 'booking'}
          onClick={() => onSelect('booking')}
          icon={<><rect x="4" y="5" width="16" height="15" rx="2" /><path d="M8 3v4M16 3v4M4 10h16" /></>}
        >
          Reservar cita
        </SidebarLink>
        <SidebarLink
          active={activeSection === 'appointments'}
          onClick={() => onSelect('appointments')}
          icon={<path d="M8 6h12M8 12h12M8 18h12M4 6h.01M4 12h.01M4 18h.01" />}
        >
          Mis citas
        </SidebarLink>
        <SidebarLink
          active={activeSection === 'money'}
          onClick={() => onSelect('money')}
          icon={<><rect x="3" y="6" width="18" height="12" rx="2" /><circle cx="12" cy="12" r="2.5" /></>}
        >
          Mis movimientos
        </SidebarLink>
        <SidebarLink
          active={activeSection === 'history'}
          onClick={() => onSelect('history')}
          icon={<><path d="M7 3h7l5 5v13H7z" /><path d="M14 3v5h5M10 13h6M10 17h6" /></>}
        >
          Mi historial
        </SidebarLink>
        <SidebarLink
          active={activeSection === 'orders'}
          onClick={() => onSelect('orders')}
          icon={<><rect x="6" y="4" width="12" height="17" rx="2" /><path d="M9 4V3h6v1M9 11l2 2 4-4" /></>}
        >
          Mis órdenes
        </SidebarLink>
        <SidebarLink
          active={activeSection === 'profile'}
          onClick={() => onSelect('profile')}
          icon={<><circle cx="12" cy="8" r="3.5" /><path d="M5 20c0-3.6 3.1-6 7-6s7 2.4 7 6" /></>}
        >
          Mis datos
        </SidebarLink>
      </nav>
      <div className="patient-sidebar-footer">
        {footer}
      </div>
    </aside>
  )
}
