import type { Specialist } from '../../types/specialist'
import { describeSpecialties } from '../../utils/specialistForm'

/** The saved profile, read-only. */
export default function ProfileSummary({ profile }: { profile: Specialist }) {
  return (
    <dl className="profile-summary">
      <div>
        <dt>Nombre completo</dt>
        <dd>{profile.fullName}</dd>
      </div>
      <div>
        <dt>Número de licencia profesional</dt>
        <dd className="mono">{profile.professionalLicenseNumber}</dd>
      </div>
      <div>
        <dt>Especialidades</dt>
        <dd>{describeSpecialties(profile)}</dd>
      </div>
    </dl>
  )
}
