import { Navigate, Route, Routes } from 'react-router-dom'
import AuthFrame from '../components/layout/AuthFrame'
import { PATHS } from '../config/paths'
import AgendaPage from '../pages/agenda/AgendaPage'
import StaffSignInPage from '../pages/auth/StaffSignInPage'
import CatalogPage from '../pages/catalog/CatalogPage'
import PricePage from '../pages/catalog/PricePage'
import AuthorizationsPage from '../pages/cash/AuthorizationsPage'
import CashDeskPage from '../pages/cash/CashDeskPage'
import HistoryPage from '../pages/ophthalmologist/HistoryPage'
import PendingOrdersPage from '../pages/ophthalmologist/PendingOrdersPage'
import ProfilePage from '../pages/ophthalmologist/ProfilePage'
import ReceptionPage from '../pages/reception/ReceptionPage'
import RulesPage from '../pages/rules/RulesPage'
import SpecialistsPage from '../pages/specialists/SpecialistsPage'
import StaffAccountsPage from '../pages/staff/StaffAccountsPage'
import StaffDashboardPage from '../pages/StaffDashboardPage'
import { canManageAppointments, canReadCatalog, canSeeAgenda, canUseCashDesk, isAdministrator, isOphthalmologist } from '../utils/roles'
import RoleGuard from './RoleGuard'
import StaffLayout from './StaffLayout'

export default function AppRouter() {
  return (
    <Routes>
      <Route path={PATHS.root} element={<Navigate to={PATHS.panel} replace />} />
      <Route element={<AuthFrame />}>
        <Route path={PATHS.signIn} element={<StaffSignInPage />} />
      </Route>
      <Route element={<StaffLayout />}>
        <Route path={PATHS.panel} element={<StaffDashboardPage />} />
        <Route element={<RoleGuard allows={canManageAppointments} title="Gestión de citas" detail="Solo está disponible para administración y recepción." />}>
          <Route path={PATHS.management} element={<ReceptionPage />} />
        </Route>
        <Route element={<RoleGuard allows={canSeeAgenda} title="Agenda" detail="Solo está disponible para el personal de la clínica." />}>
          <Route path={PATHS.agenda} element={<AgendaPage />} />
        </Route>
        <Route element={<RoleGuard allows={canUseCashDesk} title="Caja" detail="Solo está disponible para administración y recepción." />}>
          <Route path={PATHS.cashDesk} element={<CashDeskPage />} />
        </Route>
        <Route element={<RoleGuard allows={isAdministrator} title="Reembolsos por autorizar" detail="Solo el administrador puede autorizar reembolsos." />}>
          <Route path={PATHS.authorizations} element={<AuthorizationsPage />} />
        </Route>
        <Route element={<RoleGuard allows={canReadCatalog} title="Servicios" detail="Solo está disponible para administración y recepción." />}>
          <Route path={PATHS.catalog} element={<CatalogPage />} />
        </Route>
        <Route element={<RoleGuard allows={canReadCatalog} title="Precio de los servicios" detail="El precio solo está disponible para administración y recepción." />}>
          <Route path={PATHS.price} element={<PricePage />} />
        </Route>
        <Route element={<RoleGuard allows={isAdministrator} title="Reglas de citas" detail="Solo está disponible para administración." />}>
          <Route path={PATHS.rules} element={<RulesPage />} />
        </Route>
        <Route element={<RoleGuard allows={isAdministrator} title="Especialistas" detail="Solo está disponible para administración." />}>
          <Route path={PATHS.specialists} element={<SpecialistsPage />} />
        </Route>
        <Route element={<RoleGuard allows={isAdministrator} title="Personal" detail="Solo está disponible para administración." />}>
          <Route path={PATHS.staffAccounts} element={<StaffAccountsPage />} />
        </Route>
        <Route element={<RoleGuard allows={isOphthalmologist} title="Órdenes por revisar" detail="Solo está disponible para los oftalmólogos." />}>
          <Route path={PATHS.orders} element={<PendingOrdersPage />} />
        </Route>
        <Route element={<RoleGuard allows={isOphthalmologist} title="Perfil" detail="Solo está disponible para los oftalmólogos." />}>
          <Route path={PATHS.profile} element={<ProfilePage />} />
        </Route>
        <Route element={<RoleGuard allows={isOphthalmologist} title="Historia clínica" detail="Solo está disponible para los oftalmólogos." />}>
          <Route path={`${PATHS.history}/:appointmentId`} element={<HistoryPage />} />
        </Route>
      </Route>
      <Route path="*" element={<Navigate to={PATHS.signIn} replace />} />
    </Routes>
  )
}
