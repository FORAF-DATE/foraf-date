import type { FormEvent, ReactNode } from 'react'
import type { Specialty } from '../../types/catalog'
import { LICENSE_MAX_LENGTH, NAME_MAX_LENGTH, type SpecialistFormErrors, type SpecialistFormValues } from '../../utils/specialistForm'
import Button from './Button'
import { FormError } from './Feedback'
import TextField from './TextField'

interface SpecialistFormProps {
  values: SpecialistFormValues
  errors: SpecialistFormErrors
  formError: string | null
  saving: boolean
  specialties: Specialty[]
  /** True when a saved profile is being edited, false while registering it. */
  editing: boolean
  /** The services of the chosen specialties. */
  services: ReactNode
  onChange: (update: Partial<SpecialistFormValues>) => void
  onToggleSpecialty: (id: string) => void
  onSubmit: (event: FormEvent<HTMLFormElement>) => void
  onCancel: () => void
}

export default function SpecialistForm({ values, errors, formError, saving, specialties, editing, services, onChange, onToggleSpecialty, onSubmit, onCancel }: SpecialistFormProps) {
  return (
    <form onSubmit={onSubmit} noValidate>
      <FormError message={formError} />

      <div className="profile-grid">
        <div className="profile-data">
          <TextField id="profile-name" label="Nombre completo" type="text" maxLength={NAME_MAX_LENGTH}
            value={values.fullName} error={errors.fullName}
            onChange={(event) => onChange({ fullName: event.target.value })} />
          <TextField id="profile-license" label="Número de licencia profesional" type="text" maxLength={LICENSE_MAX_LENGTH}
            value={values.professionalLicenseNumber} error={errors.professionalLicenseNumber}
            onChange={(event) => onChange({ professionalLicenseNumber: event.target.value })} />
        </div>

        <fieldset className="field-group">
          <legend>Especialidades</legend>
          <div className="check-grid">
            {specialties.filter((specialty) => specialty.active || values.specialtyIds.includes(specialty.id)).map((specialty) => (
              <label key={specialty.id} className="check-row">
                <input
                  type="checkbox"
                  checked={values.specialtyIds.includes(specialty.id)}
                  onChange={() => onToggleSpecialty(specialty.id)}
                />
                {specialty.name}
              </label>
            ))}
          </div>
          {errors.specialtyIds && <p className="field-error" role="alert">{errors.specialtyIds}</p>}
        </fieldset>
      </div>

      {services}

      <div className="form-actions">
        <Button type="submit" className="btn btn-primary" disabled={saving}>
          {saving ? 'Guardando...' : editing ? 'Guardar cambios' : 'Guardar perfil'}
        </Button>
        {editing && (
          <Button className="btn btn-secondary" onClick={onCancel} disabled={saving}>Cancelar</Button>
        )}
      </div>
    </form>
  )
}
