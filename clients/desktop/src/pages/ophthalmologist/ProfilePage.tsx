import Button from '../../components/ui/Button'
import { Loading, SuccessNotice } from '../../components/ui/Feedback'
import LoadError from '../../components/ui/LoadError'
import PageHeader from '../../components/ui/PageHeader'
import ProfileSummary from '../../components/ui/ProfileSummary'
import { useProfileScreen } from '../../hooks/useProfileScreen'
import BlocksSection from './BlocksSection'
import SpecialistFormSection from './SpecialistFormSection'
import SpecialtyServicesSection from './SpecialtyServicesSection'
import WeeklyScheduleSection from './WeeklyScheduleSection'

/** An ophthalmologist fills in and edits their own profile here; they never see another specialist. */
export default function ProfilePage() {
  const screen = useProfileScreen()
  const { load, showForm, deactivated } = screen
  const profile = load.status === 'ready' ? load.profile : null

  return (
    <section className="content-card">
      <PageHeader
        title="Perfil"
        subtitle={showForm
          ? 'Completa tus datos profesionales y elige las especialidades en las que atiendes.'
          : 'Estos son tus datos profesionales y las especialidades en las que atiendes.'}
        action={profile && !screen.editing && !deactivated && (
          <Button className="btn btn-primary" onClick={screen.startEditing}>Editar perfil</Button>
        )}
      />

      {load.status === 'loading' && <Loading />}

      {load.status === 'error' && <LoadError message={load.message} onRetry={screen.retry} />}

      {deactivated && (
        <p className="field-hint" role="status">
          Tu perfil está desactivado: no aparecerás al agendar y no puedes cambiar tus datos, tu horario ni tus bloqueos hasta que administración lo active.
        </p>
      )}
      {load.status === 'ready' && <SuccessNotice message={screen.notice} />}

      {profile && !showForm && (
        <>
          <ProfileSummary profile={profile} />
          <SpecialtyServicesSection
            specialtyIds={profile.specialties.map((specialty) => specialty.id)}
            selectedIds={profile.services.map((service) => service.id)}
          />
        </>
      )}

      {showForm && load.status === 'ready' && !deactivated && (
        <SpecialistFormSection profile={load.profile} specialties={load.specialties}
          onSaved={screen.saved} onCancel={screen.stopEditing} />
      )}

      {profile && (
        <>
          <WeeklyScheduleSection specialistId={profile.id} version={screen.agendaVersion} readOnly={deactivated} />
          <BlocksSection specialistId={profile.id} version={screen.agendaVersion} readOnly={deactivated} />
        </>
      )}
    </section>
  )
}
