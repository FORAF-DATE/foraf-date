import { useLocation, useNavigate } from 'react-router-dom'
import { PATHS } from '../config/paths'
import AuthCard from '../components/layout/AuthCard'
import Sidebar, { type Section } from '../components/layout/Sidebar'
import Button from '../components/ui/Button'
import FormError from '../components/ui/FormError'
import SignOutButton from '../components/ui/SignOutButton'
import { useCurrentPatient } from '../hooks/useCurrentPatient'
import { useSignOut } from '../hooks/useSignOut'
import AppointmentsPage from './appointments/AppointmentsPage'
import BookingPage from './booking/BookingPage'
import HistoryPage from './history/HistoryPage'
import MoneyPage from './money/MoneyPage'
import OrdersPage from './orders/OrdersPage'
import ProfilePage from './profile/ProfilePage'

/** Each section of the dashboard is a route, so the browser and the Android back button move between them. */
const SECTION_PATHS: Record<Section, string> = { home: PATHS.home, booking: PATHS.booking, appointments: PATHS.appointments,
  money: PATHS.money, history: PATHS.history, orders: PATHS.orders, profile: PATHS.profile }
const SECTIONS = Object.keys(SECTION_PATHS) as Section[]

export default function DashboardPage() {
  const navigate = useNavigate()
  const path = useLocation().pathname.replace(/\/+$/, '')
  const activeSection = SECTIONS.find((section) => SECTION_PATHS[section] === path) ?? 'home'
  const { username, error, isLoading, reload } = useCurrentPatient()
  const session = useSignOut(() => navigate(PATHS.signIn, { replace: true }))

  function goTo(section: Section) {
    navigate(SECTION_PATHS[section])
  }

  const signOutButton = <SignOutButton isSigningOut={session.isSigningOut} onClick={session.signOut} />

  if (isLoading) {
    return (
      <AuthCard wide>
        <h1>Bienvenido/a</h1>
        <p className="subtitle">Cargando tu cuenta…</p>
      </AuthCard>
    )
  }

  if (!username) {
    return (
      <AuthCard wide>
        <h1>Bienvenido/a</h1>
        <p className="subtitle">No pudimos cargar tu cuenta.</p>
        <FormError message={error} />
        <FormError message={session.error} />
        <div className="button-row">
          <Button
            onClick={() => {
              session.clearError()
              reload()
            }}
          >
            Reintentar
          </Button>
          {signOutButton}
        </div>
      </AuthCard>
    )
  }

  return (
    <AuthCard wide>
      <div className="patient-dashboard">
        <Sidebar
          username={username}
          activeSection={activeSection}
          onSelect={goTo}
          footer={<><FormError message={session.error} />{signOutButton}</>}
        />

        <main className="patient-main">
          {activeSection === 'profile' && <ProfilePage />}
          {activeSection === 'booking' && <BookingPage />}
          {activeSection === 'appointments' && <AppointmentsPage />}
          {activeSection === 'money' && <MoneyPage />}
          {activeSection === 'history' && <HistoryPage />}
          {activeSection === 'orders' && <OrdersPage />}
          {activeSection === 'home' && (
            <header className="patient-welcome">
              <h1>Bienvenido/a</h1>
            </header>
          )}
        </main>
      </div>
    </AuthCard>
  )
}
