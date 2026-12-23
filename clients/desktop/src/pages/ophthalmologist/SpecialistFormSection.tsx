import SpecialistForm from '../../components/ui/SpecialistForm'
import { useSpecialistForm } from '../../hooks/useSpecialistForm'
import type { Specialty } from '../../types/catalog'
import type { Specialist } from '../../types/specialist'
import SpecialtyServicesSection from './SpecialtyServicesSection'

interface SpecialistFormSectionProps {
  /** The saved profile, or null while the specialist has not registered one. */
  profile: Specialist | null
  specialties: Specialty[]
  onSaved: (saved: Specialist) => void
  onCancel: () => void
}

/** Registers the profile of the ophthalmologist or edits the saved one; it starts from the values of the profile. */
export default function SpecialistFormSection({ profile, specialties, onSaved, onCancel }: SpecialistFormSectionProps) {
  const form = useSpecialistForm(profile, onSaved)

  return (
    <SpecialistForm
      values={form.values}
      errors={form.errors}
      formError={form.formError}
      saving={form.saving}
      specialties={specialties}
      editing={profile !== null}
      services={(
        <SpecialtyServicesSection
          key={form.servicesRead}
          specialtyIds={form.values.specialtyIds}
          selectedIds={form.values.serviceIds}
          onToggle={form.toggleService}
          onLoaded={form.setOffered}
        />
      )}
      onChange={form.change}
      onToggleSpecialty={form.toggleSpecialty}
      onSubmit={form.submit}
      onCancel={onCancel}
    />
  )
}
