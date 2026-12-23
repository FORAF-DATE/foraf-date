import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { PATHS } from '../../config/paths'
import Modal from '../../components/ui/Modal'
import ProfileForm from '../../components/ui/ProfileForm'
import ProfileLoading from '../../components/ui/ProfileLoading'
import ProfileLookupError from '../../components/ui/ProfileLookupError'
import ProfileOverview from '../../components/ui/ProfileOverview'
import { usePatientProfile } from '../../hooks/usePatientProfile'
import { useProfileForm } from '../../hooks/useProfileForm'

/** "Mis datos": the patient reads, completes and edits their profile. */
export default function ProfilePage() {
  const navigate = useNavigate()
  const [open, setOpen] = useState(false)
  const onSessionLost = () => {
    navigate(PATHS.signIn, { replace: true, state: { message: 'Inicia sesión para continuar.' } })
  }
  const lookup = usePatientProfile(onSessionLost)
  const { status, profile } = lookup
  const form = useProfileForm({
    open, status, profile, onOpenChange: setOpen, onSessionLost,
    onReload: lookup.reload, onCreated: lookup.saved, onUpdated: lookup.updated,
  })
  const isEditing = status === 'present'

  function content() {
    if (status === 'error') return <ProfileLookupError message={lookup.lookupError} onRetry={lookup.reload} />
    if (status === 'loading') return <ProfileLoading />

    const close = () => setOpen(false)
    return (
      <>
        <ProfileOverview isPresent={isEditing} profile={profile} confirmation={form.confirmation}
          onEdit={() => setOpen(true)} />

        {open && (
          <Modal
            id="profile-modal-title"
            eyebrow={isEditing ? 'ACTUALIZA TU INFORMACIÓN' : 'NUEVO PERFIL'}
            title={isEditing ? 'Editar mis datos' : 'Completa tu perfil'}
            busy={form.saving}
            onClose={close}
          >
            <ProfileForm form={form} isEditing={isEditing} onCancel={close} />
          </Modal>
        )}
      </>
    )
  }

  return (
    <>
      <header className="patient-section-header">
        <h1>Mis datos</h1>
        <p className="subtitle">Administra tus datos personales y de contacto.</p>
      </header>
      {content()}
    </>
  )
}
