import type { PatientProfile } from '../../../types/patientProfile'
import { fromBirthDate } from '../../../utils/birthDate'
import type { ProfileStatus } from '../../../hooks/usePatientProfile'

interface ProfileOverviewProps {
  status: ProfileStatus
  profile: PatientProfile | null
  confirmation: string
  onEdit: () => void
}

export default function ProfileOverview({ status, profile, confirmation, onEdit }: ProfileOverviewProps) {
  const isPresent = status === 'present'
  return (
    <section className="profile-overview" aria-labelledby="profile-overview-title">
      <div className="profile-overview-heading">
        <div>
          <p className="eyebrow">PERFIL DE PACIENTE</p>
          <h2 id="profile-overview-title">{profile?.fullName ?? 'Completa tus datos'}</h2>
          <p>{isPresent
            ? 'Tu información está guardada y puedes actualizar tus datos de contacto.'
            : 'Registra tus datos para completar tu perfil de paciente.'}</p>
        </div>
        <button type="button" className="profile-action" onClick={onEdit}>
          {isPresent ? 'Editar mis datos' : 'Completar mis datos'}
        </button>
      </div>

      {isPresent && profile ? (
        <dl className="profile-details">
          <div><dt>Nombre completo</dt><dd>{profile.fullName}</dd></div>
          <div><dt>Cédula</dt><dd>{profile.identificationNumber}</dd></div>
          <div><dt>Fecha de nacimiento</dt><dd>{fromBirthDate(profile.birthDate)}</dd></div>
          <div><dt>Celular / WhatsApp</dt><dd>{profile.mobileNumber}</dd></div>
          <div><dt>Correo de contacto</dt><dd>{profile.contactEmail || 'No registrado'}</dd></div>
          <div><dt>Dirección domiciliaria</dt><dd>{profile.address || 'No registrada'}</dd></div>
        </dl>
      ) : (
        <p className="profile-empty">Todavía no has guardado tus datos personales.</p>
      )}

      {confirmation && <p className="profile-confirmation" role="status">{confirmation}</p>}
    </section>
  )
}
