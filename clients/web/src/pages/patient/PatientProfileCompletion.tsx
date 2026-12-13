import { useEffect, useState, type FormEvent } from 'react'
import { ApiConnectionError, ApiRequestError } from '../../services/authApi'
import {
  createPatientProfile,
  getPatientProfile,
  type PatientProfile,
  type UpdatePatientProfile,
  updatePatientProfile,
} from '../../services/patientProfileApi'

const fields = [
  { name: 'fullName', label: 'Nombre completo', required: true, requiredMessage: 'Ingresa tu nombre completo.', invalid: 'Ingresa un nombre válido.', inputMode: 'text' },
  { name: 'identificationNumber', label: 'Cédula', required: true, requiredMessage: 'Ingresa tu cédula.', invalid: 'Ingresa una cédula ecuatoriana válida.', inputMode: 'numeric' },
  { name: 'birthDate', label: 'Fecha de nacimiento', required: true, requiredMessage: 'Ingresa tu fecha de nacimiento.', invalid: 'Ingresa una fecha válida hasta hoy en formato DD/MM/AAAA.', inputMode: 'text', placeholder: 'DD/MM/AAAA' },
  { name: 'mobileNumber', label: 'Celular / WhatsApp', required: true, requiredMessage: 'Ingresa tu número de celular.', invalid: 'Ingresa un celular ecuatoriano con formato 09XXXXXXXX o +5939XXXXXXXX.', inputMode: 'tel', placeholder: '09XXXXXXXX o +5939XXXXXXXX' },
  { name: 'contactEmail', label: 'Correo de contacto', required: true, requiredMessage: 'Ingresa tu correo de contacto.', invalid: 'Ingresa un correo válido de Gmail, Hotmail u Outlook.', inputMode: 'email' },
  { name: 'address', label: 'Dirección domiciliaria', requiredMessage: 'Ingresa tu dirección.', invalid: 'Revisa la dirección.', inputMode: 'text' },
] as const

type Field = (typeof fields)[number]['name']
type Draft = Record<Field, string>
const emptyDraft: Draft = { fullName: '', identificationNumber: '', birthDate: '', mobileNumber: '', contactEmail: '', address: '' }
const editableFields = fields.filter(({ name }) => ['mobileNumber', 'contactEmail', 'address'].includes(name))
const emailProviders = ['gmail.com', 'hotmail.com', 'outlook.com']
const emailSyntax = /^[a-z0-9!#$%&'*+/=?^`{|}~-]+(?:\.[a-z0-9!#$%&'*+/=?^`{|}~-]+)*@(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$/

function toBirthDate(value: string): string {
  const parts = /^(\d{2})\/(\d{2})\/(\d{4})$/.exec(value)
  if (!parts) return ''
  const [, day, month, year] = parts
  const iso = `${year}-${month}-${day}`
  const date = new Date(`${iso}T00:00:00Z`)
  const now = new Date()
  const today = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}`
  return Number.isFinite(date.getTime()) && date.toISOString().startsWith(iso) && iso <= today ? iso : ''
}

function fromBirthDate(value: string): string {
  const parts = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value)
  return parts ? `${parts[3]}/${parts[2]}/${parts[1]}` : ''
}

// Keeps only the digits and writes the slashes: 12081996 becomes 12/08/1996.
function maskBirthDate(value: string): string {
  const digits = value.replace(/\D/g, '').slice(0, 8)
  return [digits.slice(0, 2), digits.slice(2, 4), digits.slice(4)].filter(Boolean).join('/')
}

interface Props {
  open: boolean
  onOpenChange: (open: boolean) => void
  onSessionLost: () => void
}

export default function PatientProfileCompletion({ open, onOpenChange, onSessionLost }: Props) {
  const [profile, setProfile] = useState<'loading' | 'present' | 'missing' | 'error'>('loading')
  const [patientProfile, setPatientProfile] = useState<PatientProfile | null>(null)
  const [lookupAttempt, setLookupAttempt] = useState(0)
  const [lookupError, setLookupError] = useState('')
  const [draft, setDraft] = useState(emptyDraft)
  const [emailProvider, setEmailProvider] = useState(emailProviders[0])
  const [errors, setErrors] = useState<Partial<Record<Field, string>>>({})
  const [saveError, setSaveError] = useState('')
  const [connectionFailed, setConnectionFailed] = useState(false)
  const [saving, setSaving] = useState(false)
  const [confirmation, setConfirmation] = useState('')

  useEffect(() => {
    let active = true
    setProfile('loading')
    setPatientProfile(null)
    getPatientProfile().then((currentProfile) => {
      if (active) {
        setPatientProfile(currentProfile)
        setProfile(currentProfile ? 'present' : 'missing')
      }
    }).catch((error: unknown) => {
      if (!active) return
      if (error instanceof ApiRequestError && error.code === 'UNAUTHENTICATED') {
        onSessionLost()
        return
      }
      setLookupError(error instanceof ApiConnectionError ? error.message : 'No pudimos consultar tu perfil.')
      setProfile('error')
    })
    return () => { active = false }
  }, [lookupAttempt, onSessionLost])

  useEffect(() => {
    if (!open) return
    const email = patientProfile?.contactEmail?.trim() ?? ''
    const domain = email.slice(email.lastIndexOf('@') + 1).toLowerCase()
    const provider = emailProviders.includes(domain) ? domain : ''
    setEmailProvider(provider || emailProviders[0])
    setDraft(patientProfile ? {
      fullName: patientProfile.fullName,
      identificationNumber: patientProfile.identificationNumber,
      birthDate: fromBirthDate(patientProfile.birthDate),
      mobileNumber: patientProfile.mobileNumber,
      contactEmail: provider ? email.slice(0, email.lastIndexOf('@')) : email,
      address: patientProfile.address ?? '',
    } : emptyDraft)
    setErrors({})
    setSaveError('')
  }, [open, patientProfile])

  useEffect(() => {
    if (!open) return
    const previousFocus = document.activeElement instanceof HTMLElement ? document.activeElement : null
    document.querySelector<HTMLElement>('.profile-modal input')?.focus()
    return () => {
      if (previousFocus?.isConnected) previousFocus.focus()
    }
  }, [open, profile, patientProfile])

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (saving) return
    const form = event.currentTarget
    const email = draft.contactEmail.trim().toLowerCase()
    const localEmail = email.replace(/@$/, '')
    const contactEmail = emailProvider && localEmail && !localEmail.includes('@')
      ? `${localEmail}@${emailProvider}`
      : email
    const clean = {
      fullName: draft.fullName.trim(), identificationNumber: draft.identificationNumber.trim(),
      birthDate: draft.birthDate.trim(), mobileNumber: draft.mobileNumber.trim(),
      contactEmail, address: draft.address.trim(),
    }
    const birthDate = toBirthDate(clean.birthDate)
    const invalid: Partial<Record<Field, boolean>> = {
      fullName: !/^[\p{L}\p{M} '’\p{Pd}]+$/u.test(clean.fullName),
      identificationNumber: !/^\d{10}$/.test(clean.identificationNumber),
      birthDate: !birthDate,
      mobileNumber: !/^(?:0|[+]593)9[0-9]{8}$/.test(clean.mobileNumber),
      contactEmail: clean.contactEmail.indexOf('@') > 64 || !emailSyntax.test(clean.contactEmail)
        || !emailProviders.includes(clean.contactEmail.split('@')[1]),
    }
    const formFields = profile === 'present' ? editableFields : fields
    const changes: UpdatePatientProfile = {}
    if (patientProfile) {
      const currentMobile = patientProfile.mobileNumber
      if (clean.mobileNumber && clean.mobileNumber !== currentMobile
          && clean.mobileNumber !== `+593${currentMobile.slice(1)}`) {
        changes.mobileNumber = clean.mobileNumber
      }
      if (clean.contactEmail !== (patientProfile.contactEmail?.trim().toLowerCase() ?? '')) {
        changes.contactEmail = clean.contactEmail || null
      }
      if (clean.address !== (patientProfile.address?.trim() ?? '')) {
        changes.address = clean.address || null
      }
    }
    const nextErrors: Partial<Record<Field, string>> = {}
    for (const field of formFields) {
      const required = profile !== 'present' && 'required' in field
      if (required && !clean[field.name]) {
        nextErrors[field.name] = field.requiredMessage
      } else if (clean[field.name] && invalid[field.name]
          && (profile !== 'present' || field.name in changes)) {
        nextErrors[field.name] = field.invalid
      }
    }
    setErrors(nextErrors)
    setSaveError('')
    setConnectionFailed(false)
    const firstError = formFields.find(({ name }) => nextErrors[name])
    if (firstError) {
      (form.elements.namedItem(firstError.name) as HTMLInputElement | null)?.focus()
      return
    }
    if (profile === 'present' && Object.keys(changes).length === 0) {
      onOpenChange(false)
      return
    }

    setSaving(true)
    try {
      if (profile === 'present') {
        const updatedProfile = await updatePatientProfile(changes)
        setPatientProfile(updatedProfile)
        setConfirmation('Tus datos se actualizaron correctamente.')
      } else {
        await createPatientProfile({
          fullName: clean.fullName, identificationNumber: clean.identificationNumber, birthDate,
          mobileNumber: clean.mobileNumber, contactEmail: clean.contactEmail,
          address: clean.address || undefined,
        })
        setPatientProfile({
          fullName: clean.fullName,
          identificationNumber: clean.identificationNumber,
          birthDate,
          mobileNumber: clean.mobileNumber,
          contactEmail: clean.contactEmail,
          address: clean.address || null,
        })
        setConfirmation('Perfil completado correctamente.')
        setProfile('present')
      }
      onOpenChange(false)
    } catch (error) {
      if (error instanceof ApiRequestError && error.code === 'UNAUTHENTICATED') {
        onSessionLost()
      } else if (error instanceof ApiRequestError && error.code === 'PROFILE_EXISTS') {
        setLookupAttempt((attempt) => attempt + 1)
        onOpenChange(false)
      } else if (error instanceof ApiRequestError) {
        const field = formFields.find(({ name }) => name === (error.code === 'ID_ALREADY_USED' ? 'identificationNumber' : error.field))
        if (field) {
          setErrors({ [field.name]: error.code === 'ID_ALREADY_USED'
            ? 'Esta cédula ya está registrada.'
            : error.code === 'REQUIRED' && 'requiredMessage' in field ? field.requiredMessage : field.invalid })
          const input = form.elements.namedItem(field.name) as HTMLInputElement | null
          input?.focus()
        } else setSaveError('No pudimos guardar tu perfil. Revisa los datos e inténtalo de nuevo.')
      } else {
        setConnectionFailed(error instanceof ApiConnectionError)
        setSaveError(error instanceof ApiConnectionError ? error.message : 'No pudimos guardar tu perfil.')
      }
    } finally {
      setSaving(false)
    }
  }

  if (profile === 'error') return (
    <section className="profile-overview profile-overview--error" aria-labelledby="profile-lookup-title">
      <h2 id="profile-lookup-title">No pudimos consultar tus datos</h2>
      <p className="form-error" role="alert">{lookupError}</p>
      <button type="button" className="profile-action" onClick={() => setLookupAttempt((attempt) => attempt + 1)}>
        Reintentar
      </button>
    </section>
  )

  if (profile === 'loading') return (
    <section className="profile-overview" role="status">
      <h2>Mis datos</h2>
      <p>Cargando tu perfil…</p>
    </section>
  )

  const formFields = profile === 'present' ? editableFields : fields

  return (
    <>
      <section className="profile-overview" aria-labelledby="profile-overview-title">
        <div className="profile-overview-heading">
          <div>
            <p className="eyebrow">PERFIL DE PACIENTE</p>
            <h2 id="profile-overview-title">
              {patientProfile?.fullName ?? 'Completa tus datos'}
            </h2>
            <p>{profile === 'present'
              ? 'Tu información está guardada y puedes actualizar tus datos de contacto.'
              : 'Registra tus datos para completar tu perfil de paciente.'}</p>
          </div>
          <button type="button" className="profile-action" onClick={() => onOpenChange(true)}>
            {profile === 'present' ? 'Editar mis datos' : 'Completar mis datos'}
          </button>
        </div>

        {profile === 'present' && patientProfile ? (
          <dl className="profile-details">
            <div><dt>Nombre completo</dt><dd>{patientProfile.fullName}</dd></div>
            <div><dt>Cédula</dt><dd>{patientProfile.identificationNumber}</dd></div>
            <div><dt>Fecha de nacimiento</dt><dd>{fromBirthDate(patientProfile.birthDate)}</dd></div>
            <div><dt>Celular / WhatsApp</dt><dd>{patientProfile.mobileNumber}</dd></div>
            <div><dt>Correo de contacto</dt><dd>{patientProfile.contactEmail || 'No registrado'}</dd></div>
            <div><dt>Dirección domiciliaria</dt><dd>{patientProfile.address || 'No registrada'}</dd></div>
          </dl>
        ) : (
          <p className="profile-empty">Todavía no has guardado tus datos personales.</p>
        )}

        {confirmation && <p className="profile-confirmation" role="status">{confirmation}</p>}
      </section>

      {open && (
        <div
          className="profile-modal-backdrop"
          onMouseDown={(event) => {
            if (event.target === event.currentTarget && !saving) onOpenChange(false)
          }}
        >
          <section
            className="profile-modal"
            role="dialog"
            aria-modal="true"
            aria-labelledby="profile-modal-title"
            onKeyDown={(event) => {
              if (event.key === 'Escape' && !saving) onOpenChange(false)
            }}
          >
            <header className="profile-modal-header">
              <div>
                <p className="eyebrow">{profile === 'present' ? 'ACTUALIZA TU INFORMACIÓN' : 'NUEVO PERFIL'}</p>
                <h2 id="profile-modal-title">{profile === 'present' ? 'Editar mis datos' : 'Completa tu perfil'}</h2>
              </div>
              <button
                type="button"
                className="profile-modal-close"
                aria-label="Cerrar formulario"
                disabled={saving}
                onClick={() => onOpenChange(false)}
              >
                ×
              </button>
            </header>
            <p className="profile-form-intro">
              {profile === 'present'
                ? 'Puedes actualizar tu celular, correo y dirección. Los datos de identidad no se editan desde aquí.'
                : 'Ingresa tus datos personales. Los campos con * son obligatorios.'}
            </p>
            <form noValidate onSubmit={submit}>
              <div className="profile-field-grid">
                {formFields.map((field) => {
                  const required = profile !== 'present' && 'required' in field
                  return (
                    <div className="field" key={field.name}>
                      <label htmlFor={`profile-${field.name}`}>{field.label}{required ? ' *' : ''}</label>
                      <div className={field.name === 'contactEmail' ? 'profile-email-input'
                        : field.name === 'birthDate' ? 'profile-date-input' : undefined}>
                      <input
                        id={`profile-${field.name}`} name={field.name} value={draft[field.name]} inputMode={field.inputMode}
                        required={required} readOnly={saving} aria-invalid={Boolean(errors[field.name])}
                        aria-describedby={errors[field.name] ? `profile-${field.name}-error` : undefined}
                        placeholder={field.name === 'contactEmail'
                          ? 'Ej. javier2'
                          : 'placeholder' in field ? field.placeholder : undefined}
                        autoCapitalize={field.name === 'contactEmail' ? 'none' : undefined}
                        spellCheck={field.name === 'contactEmail' ? false : undefined}
                        onBlur={field.name === 'contactEmail' ? (event) => {
                          const email = event.target.value.trim().toLowerCase()
                          if (!emailSyntax.test(email)) return
                          const [local, domain] = email.split('@')
                          if (!emailProviders.includes(domain)) return
                          setEmailProvider(domain)
                          setDraft((current) => ({ ...current, contactEmail: local }))
                        } : undefined}
                        onChange={(event) => {
                          const value = field.name === 'birthDate' ? maskBirthDate(event.target.value) : event.target.value
                          setDraft((current) => ({ ...current, [field.name]: value }))
                          setErrors((current) => ({ ...current, [field.name]: undefined }))
                        }}
                      />
                      {field.name === 'birthDate' && (
                        <span className="profile-date-picker">
                          <svg viewBox="0 0 24 24" aria-hidden="true">
                            <path d="M7 3v3M17 3v3M4 9h16M5 5h14a1 1 0 0 1 1 1v13a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1z" />
                          </svg>
                          <input type="date" aria-label="Abrir calendario" disabled={saving}
                            value={toBirthDate(draft.birthDate)} max={new Date().toLocaleDateString('en-CA')}
                            onClick={(event) => event.currentTarget.showPicker?.()}
                            onChange={(event) => {
                              const birthDate = fromBirthDate(event.target.value)
                              setDraft((current) => ({ ...current, birthDate }))
                              setErrors((current) => ({ ...current, birthDate: undefined }))
                            }}
                          />
                        </span>
                      )}
                      {field.name === 'contactEmail' && (
                        <select aria-label="Dominio del correo" value={emailProvider} disabled={saving}
                          onChange={(event) => {
                            const provider = event.target.value
                            setDraft((current) => {
                              const email = current.contactEmail.trim()
                              return { ...current, contactEmail: email.split('@')[0] }
                            })
                            setEmailProvider(provider)
                            setErrors((current) => ({ ...current, contactEmail: undefined }))
                          }}
                        >
                          {emailProviders.map((domain) => <option key={domain}>{domain}</option>)}
                        </select>
                      )}
                      </div>
                      {errors[field.name] && <span className="field-error" id={`profile-${field.name}-error`}>{errors[field.name]}</span>}
                    </div>
                  )
                })}
              </div>
              {saveError && <p className="form-error" role="alert">{saveError}</p>}
              <div className="profile-form-actions">
                <button type="submit" disabled={saving}>
                  {saving ? 'Guardando…' : connectionFailed ? 'Reintentar' : profile === 'present' ? 'Guardar cambios' : 'Guardar mi perfil'}
                </button>
                <button type="button" className="secondary-button" disabled={saving} onClick={() => onOpenChange(false)}>
                  Cancelar
                </button>
              </div>
            </form>
          </section>
        </div>
      )}
    </>
  )
}
