import { useEffect, useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { useAgendaVersion } from '../../hooks/useAgendaVersion'
import { useApiError } from '../../hooks/useApiError'
import { useStaffSession } from '../../hooks/useStaffSession'
import { listSpecialties } from '../../services/catalogService'
import { getOwnSpecialist, registerSpecialist, updateSpecialist } from '../../services/specialistService'
import { ApiProblemError } from '../../services/apiClient'
import type { Specialty } from '../../types/catalog'
import type { OfferedService, Specialist } from '../../types/specialist'
import { OPHTHALMOLOGIST_ROLE } from '../../utils/roles'
import BlocksSection from '../../components/ui/BlocksSection'
import SpecialtyServices from '../../components/ui/SpecialtyServices'
import WeeklyScheduleSection from '../../components/ui/WeeklyScheduleSection'
import {
  LICENSE_MAX_LENGTH,
  NAME_MAX_LENGTH,
  emptySpecialistForm,
  formFromSpecialist,
  toSpecialistInput,
  validateSpecialistForm,
  type SpecialistFormErrors,
  type SpecialistFormValues,
} from '../../utils/specialistForm'

type LoadState =
  | { status: 'loading' }
  | { status: 'ready'; profile: Specialist | null; specialties: Specialty[] }
  | { status: 'error'; message: string }

/** An ophthalmologist fills in and edits their own profile here; they never see another specialist. */
export default function ProfilePage() {
  const session = useStaffSession()
  if (session.role !== OPHTHALMOLOGIST_ROLE) {
    return (
      <section className="content-card content-card-narrow">
        <h1>Perfil</h1>
        <p className="form-error" role="alert">No tienes acceso a esta sección. Solo está disponible para los oftalmólogos.</p>
        <Link className="btn btn-secondary" to="/panel">Volver al inicio</Link>
      </section>
    )
  }
  return <ProfileEditor />
}

function ProfileEditor() {
  const describeError = useApiError()
  const [load, setLoad] = useState<LoadState>({ status: 'loading' })
  const [attempt, setAttempt] = useState(0)
  const [values, setValues] = useState<SpecialistFormValues>(emptySpecialistForm)
  const [errors, setErrors] = useState<SpecialistFormErrors>({})
  const [formError, setFormError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)
  // A saved profile is shown read-only; the form comes back only when the user asks to edit it.
  const [editing, setEditing] = useState(false)
  const [offered, setOffered] = useState<OfferedService[] | null>(null)
  // Changing it reads the services again.
  const [servicesRead, setServicesRead] = useState(0)
  const agendaVersion = useAgendaVersion(load.status === 'ready' ? load.profile?.id : undefined)
  // A deactivated profile is read-only until an administrator reactivates it.
  const deactivated = load.status === 'ready' && load.profile?.status === 'INACTIVE'

  useEffect(() => {
    if (deactivated) setEditing(false)
  }, [deactivated])

  useEffect(() => {
    let active = true
    setLoad({ status: 'loading' })
    // A 404 only means the profile was not registered yet, so the form starts empty.
    const own = getOwnSpecialist().catch((error: unknown) => {
      if (error instanceof ApiProblemError && error.status === 404) return null
      throw error
    })
    Promise.all([own, listSpecialties()])
      .then(([profile, specialties]) => {
        if (!active) return
        setValues(profile ? formFromSpecialist(profile) : emptySpecialistForm())
        setEditing(false)
        setLoad({ status: 'ready', profile, specialties })
      })
      .catch((error: unknown) => { if (active) setLoad({ status: 'error', message: describeError(error).message }) })
    return () => { active = false }
  }, [attempt, describeError])

  // The profile may change elsewhere (an administrator activates or deactivates it). What is being typed is kept.
  useEffect(() => {
    if (agendaVersion === 0) return
    let active = true
    getOwnSpecialist()
      .then((profile) => {
        if (active) setLoad((current) => (current.status === 'ready' ? { ...current, profile } : current))
      })
      .catch((error: unknown) => { if (active) describeError(error) })
    return () => { active = false }
  }, [agendaVersion, describeError])

  function change(update: Partial<SpecialistFormValues>) {
    setValues((current) => ({ ...current, ...update }))
    setNotice(null)
  }

  function toggleSpecialty(id: string) {
    change({
      specialtyIds: values.specialtyIds.includes(id)
        ? values.specialtyIds.filter((current) => current !== id)
        : [...values.specialtyIds, id],
    })
    setErrors((current) => ({ ...current, specialtyIds: undefined }))
  }

  function toggleService(id: string) {
    change({
      serviceIds: values.serviceIds.includes(id)
        ? values.serviceIds.filter((current) => current !== id)
        : [...values.serviceIds, id],
    })
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (load.status !== 'ready') return
    const invalid = validateSpecialistForm(values)
    setNotice(null)
    setFormError(null)
    setErrors(invalid)
    if (Object.keys(invalid).length > 0) return
    setSaving(true)
    try {
      const input = toSpecialistInput(values, load.profile?.contactEmail ?? null, offered)
      const saved = load.profile ? await updateSpecialist(load.profile.id, input) : await registerSpecialist(input)
      setLoad({ ...load, profile: saved })
      setValues(formFromSpecialist(saved))
      setEditing(false)
      setNotice('Perfil guardado correctamente.')
    } catch (error) {
      const described = describeError(error)
      if (described.servicesOutdated) setServicesRead((current) => current + 1)
      if (described.field && described.field !== 'price') setErrors({ [described.field]: described.message })
      else setFormError(described.message)
    } finally {
      setSaving(false)
    }
  }

  function startEditing() {
    setNotice(null)
    setFormError(null)
    setErrors({})
    setEditing(true)
  }

  function cancelEditing() {
    if (load.status === 'ready' && load.profile) setValues(formFromSpecialist(load.profile))
    setErrors({})
    setFormError(null)
    setEditing(false)
  }

  const showForm = load.status === 'ready' && (load.profile === null || editing)

  return (
    <section className="content-card">
      <div className="page-header">
        <div>
          <h1>Perfil</h1>
          <p className="subtitle">
            {showForm
              ? 'Completa tus datos profesionales y elige las especialidades en las que atiendes.'
              : 'Estos son tus datos profesionales y las especialidades en las que atiendes.'}
          </p>
        </div>
        {load.status === 'ready' && load.profile && !editing && !deactivated && (
          <button type="button" className="btn btn-primary" onClick={startEditing}>Editar perfil</button>
        )}
      </div>

      {load.status === 'loading' && <p role="status" className="field-hint">Cargando…</p>}

      {load.status === 'error' && (
        <div className="form-error" role="alert">
          <div>{load.message}</div>
          <div className="error-retry-action">
            <button type="button" className="btn-retry-inline" onClick={() => setAttempt(attempt + 1)}>Reintentar</button>
          </div>
        </div>
      )}

      {deactivated && (
        <p className="field-hint" role="status">
          Tu perfil está desactivado: no aparecerás al agendar y no puedes cambiar tus datos, tu horario ni tus bloqueos hasta que administración lo active.
        </p>
      )}
      {load.status === 'ready' && notice && <p className="notice-success" role="status">{notice}</p>}

      {load.status === 'ready' && load.profile && !showForm && (
        <dl className="profile-summary">
          <div>
            <dt>Nombre completo</dt>
            <dd>{load.profile.fullName}</dd>
          </div>
          <div>
            <dt>Número de licencia profesional</dt>
            <dd className="mono">{load.profile.professionalLicenseNumber}</dd>
          </div>
          <div>
            <dt>Especialidades</dt>
            <dd>{load.profile.specialties.map((specialty) => specialty.name).join(', ')}</dd>
          </div>
        </dl>
      )}

      {load.status === 'ready' && load.profile && !showForm && (
        <SpecialtyServices
          specialtyIds={load.profile.specialties.map((specialty) => specialty.id)}
          selectedIds={load.profile.services.map((service) => service.id)}
        />
      )}

      {showForm && load.status === 'ready' && !deactivated && (
        <form onSubmit={handleSubmit} noValidate>
          {formError && <p className="form-error" role="alert">{formError}</p>}

          <div className="profile-grid">
            <div className="profile-data">
              <div className="field">
                <label htmlFor="profile-name">Nombre completo</label>
                <input
                  id="profile-name"
                  type="text"
                  maxLength={NAME_MAX_LENGTH}
                  value={values.fullName}
                  onChange={(event) => change({ fullName: event.target.value })}
                  aria-invalid={Boolean(errors.fullName)}
                  aria-describedby={errors.fullName ? 'profile-name-error' : undefined}
                />
                {errors.fullName && <p className="field-error" id="profile-name-error" role="alert">{errors.fullName}</p>}
              </div>

              <div className="field">
                <label htmlFor="profile-license">Número de licencia profesional</label>
                <input
                  id="profile-license"
                  type="text"
                  maxLength={LICENSE_MAX_LENGTH}
                  value={values.professionalLicenseNumber}
                  onChange={(event) => change({ professionalLicenseNumber: event.target.value })}
                  aria-invalid={Boolean(errors.professionalLicenseNumber)}
                  aria-describedby={errors.professionalLicenseNumber ? 'profile-license-error' : undefined}
                />
                {errors.professionalLicenseNumber && (
                  <p className="field-error" id="profile-license-error" role="alert">{errors.professionalLicenseNumber}</p>
                )}
              </div>
            </div>

            <fieldset className="field-group">
              <legend>Especialidades</legend>
              <div className="check-grid">
                {load.specialties.filter((specialty) => specialty.active || values.specialtyIds.includes(specialty.id)).map((specialty) => (
                  <label key={specialty.id} className="check-row">
                    <input
                      type="checkbox"
                      checked={values.specialtyIds.includes(specialty.id)}
                      onChange={() => toggleSpecialty(specialty.id)}
                    />
                    {specialty.name}
                  </label>
                ))}
              </div>
              {errors.specialtyIds && <p className="field-error" role="alert">{errors.specialtyIds}</p>}
            </fieldset>
          </div>

          <SpecialtyServices
            key={servicesRead}
            specialtyIds={values.specialtyIds}
            selectedIds={values.serviceIds}
            onToggle={toggleService}
            onLoaded={setOffered}
          />

          <div className="form-actions">
            <button type="submit" className="btn btn-primary" disabled={saving}>
              {saving ? 'Guardando...' : load.profile ? 'Guardar cambios' : 'Guardar perfil'}
            </button>
            {load.profile && (
              <button type="button" className="btn btn-secondary" onClick={cancelEditing} disabled={saving}>Cancelar</button>
            )}
          </div>
        </form>
      )}

      {load.status === 'ready' && load.profile && (
        <>
          <WeeklyScheduleSection specialistId={load.profile.id} version={agendaVersion} readOnly={deactivated} />
          <BlocksSection specialistId={load.profile.id} version={agendaVersion} readOnly={deactivated} />
        </>
      )}
    </section>
  )
}
