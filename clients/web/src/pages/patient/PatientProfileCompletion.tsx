import FormError from '../../components/FormError'
import Modal from '../../components/Modal'
import { formFieldsFor } from './profile/profileForm'
import ProfileField from './profile/ProfileField'
import ProfileOverview from './profile/ProfileOverview'
import { usePatientProfile } from './profile/usePatientProfile'
import { useProfileForm } from './profile/useProfileForm'

interface Props {
  open: boolean
  onOpenChange: (open: boolean) => void
  onSessionLost: () => void
}

export default function PatientProfileCompletion({ open, onOpenChange, onSessionLost }: Props) {
  const lookup = usePatientProfile(onSessionLost)
  const { status, profile } = lookup
  const form = useProfileForm({
    open, status, profile, onOpenChange, onSessionLost,
    onReload: lookup.reload, onCreated: lookup.saved, onUpdated: lookup.updated,
  })
  const isEditing = status === 'present'

  if (status === 'error') return (
    <section className="profile-overview profile-overview--error" aria-labelledby="profile-lookup-title">
      <h2 id="profile-lookup-title">No pudimos consultar tus datos</h2>
      <FormError message={lookup.lookupError} />
      <button type="button" className="profile-action" onClick={lookup.reload}>
        Reintentar
      </button>
    </section>
  )

  if (status === 'loading') return (
    <section className="profile-overview" role="status">
      <h2>Mis datos</h2>
      <p>Cargando tu perfil…</p>
    </section>
  )

  const close = () => onOpenChange(false)
  return (
    <>
      <ProfileOverview status={status} profile={profile} confirmation={form.confirmation}
        onEdit={() => onOpenChange(true)} />

      {open && (
        <Modal
          id="profile-modal-title"
          eyebrow={isEditing ? 'ACTUALIZA TU INFORMACIÓN' : 'NUEVO PERFIL'}
          title={isEditing ? 'Editar mis datos' : 'Completa tu perfil'}
          busy={form.saving}
          onClose={close}
        >
          <p className="profile-form-intro">
            {isEditing
              ? 'Puedes actualizar tu celular, correo y dirección. Los datos de identidad no se editan desde aquí.'
              : 'Ingresa tus datos personales. Los campos con * son obligatorios.'}
          </p>
          <form noValidate onSubmit={form.submit}>
            <div className="profile-field-grid">
              {formFieldsFor(isEditing).map((field) => (
                <ProfileField
                  key={field.name}
                  field={field}
                  value={form.draft[field.name]}
                  error={form.errors[field.name]}
                  required={!isEditing && 'required' in field}
                  saving={form.saving}
                  emailProvider={form.emailProvider}
                  onChange={(value) => form.changeField(field.name, value)}
                  onPickDate={form.pickBirthDate}
                  onEmailBlur={form.blurEmail}
                  onProviderChange={form.changeProvider}
                />
              ))}
            </div>
            <FormError message={form.saveError || null} />
            <div className="profile-form-actions">
              <button type="submit" disabled={form.saving}>
                {form.saving ? 'Guardando…' : form.connectionFailed ? 'Reintentar' : isEditing ? 'Guardar cambios' : 'Guardar mi perfil'}
              </button>
              <button type="button" className="secondary-button" disabled={form.saving} onClick={close}>
                Cancelar
              </button>
            </div>
          </form>
        </Modal>
      )}
    </>
  )
}
