import { useState, type ChangeEvent, type FormEvent } from 'react'
import Dialog from '../../components/Dialog'
import { useApiError } from '../../hooks/useApiError'
import { createService, updateService } from '../../services/catalogApi'
import type { CatalogService, Specialty } from '../../types/catalog'
import type { ServiceField } from '../../utils/apiErrors'
import {
  emptyFormValues,
  formValuesFromService,
  toServiceInput,
  validateServiceForm,
  type ServiceFormErrors,
  type ServiceFormValues,
} from './catalogForm'

interface ServiceFormDialogProps {
  /** The service being edited; absent when a new one is created. */
  service?: CatalogService
  specialties: Specialty[]
  onSaved: (service: CatalogService) => void
  onClose: () => void
}

function FieldError({ id, message }: { id: string; message?: string }) {
  if (!message) return null
  return <p className="field-error" id={id} role="alert">{message}</p>
}

export default function ServiceFormDialog({ service, specialties, onSaved, onClose }: ServiceFormDialogProps) {
  const describeError = useApiError()
  const [values, setValues] = useState<ServiceFormValues>(() => (service ? formValuesFromService(service) : emptyFormValues()))
  const [errors, setErrors] = useState<ServiceFormErrors>({})
  const [formError, setFormError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  // Inactive specialties are offered only while the service already uses them.
  const selectable = specialties.filter((specialty) =>
    specialty.active || specialty.id === values.specialtyId || values.compatibleSpecialtyIds.includes(specialty.id))
  const compatibleOptions = selectable.filter((specialty) => specialty.id !== values.specialtyId)

  function clearError(field: ServiceField) {
    setErrors((current) => {
      const next = { ...current }
      delete next[field]
      return next
    })
    setFormError(null)
  }

  function handleText(event: ChangeEvent<HTMLInputElement | HTMLTextAreaElement | HTMLSelectElement>) {
    const field = event.target.name as ServiceField
    const value = event.target.value
    setValues((current) => ({
      ...current,
      [field]: value,
      ...(field === 'specialtyId'
        ? { compatibleSpecialtyIds: current.compatibleSpecialtyIds.filter((id) => id !== value) }
        : {}),
    }))
    clearError(field)
  }

  function handlePreparation(event: ChangeEvent<HTMLInputElement>) {
    setValues((current) => ({ ...current, requiresPreparation: event.target.checked }))
  }

  function handleCompatible(id: string, checked: boolean) {
    setValues((current) => ({
      ...current,
      compatibleSpecialtyIds: checked
        ? [...current.compatibleSpecialtyIds, id]
        : current.compatibleSpecialtyIds.filter((existing) => existing !== id),
    }))
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const validationErrors = validateServiceForm(values)
    if (Object.keys(validationErrors).length > 0) {
      setErrors(validationErrors)
      setFormError(null)
      return
    }

    setSubmitting(true)
    setErrors({})
    setFormError(null)
    try {
      const input = toServiceInput(values)
      onSaved(service ? await updateService(service.id, input) : await createService(input))
    } catch (error) {
      const described = describeError(error)
      if (described.field) setErrors({ [described.field]: described.message })
      else setFormError(described.message)
      setSubmitting(false)
    }
  }

  return (
    <Dialog title={service ? 'Editar servicio' : 'Nuevo servicio'} onClose={onClose} busy={submitting}>
      {formError && <p className="form-error" role="alert">{formError}</p>}
      <form onSubmit={handleSubmit} noValidate className="dialog-form">
        <div className="form-grid">
          <div className="field">
            <label htmlFor="service-code">Código</label>
            <input
              id="service-code"
              name="code"
              type="text"
              placeholder="Ej. OCT-MACULA"
              value={values.code}
              onChange={handleText}
              aria-invalid={Boolean(errors.code)}
              aria-describedby={errors.code ? 'service-code-error' : undefined}
            />
            <FieldError id="service-code-error" message={errors.code} />
          </div>

          <div className="field">
            <label htmlFor="service-specialty">Especialidad principal</label>
            <select
              id="service-specialty"
              name="specialtyId"
              value={values.specialtyId}
              onChange={handleText}
              aria-invalid={Boolean(errors.specialtyId)}
              aria-describedby={errors.specialtyId ? 'service-specialty-error' : undefined}
            >
              <option value="">Selecciona una especialidad</option>
              {selectable.map((specialty) => (
                <option key={specialty.id} value={specialty.id}>{specialty.name}</option>
              ))}
            </select>
            <FieldError id="service-specialty-error" message={errors.specialtyId} />
          </div>
        </div>

        <div className="field">
          <label htmlFor="service-name">Nombre</label>
          <input
            id="service-name"
            name="name"
            type="text"
            placeholder="Ej. Tomografía de coherencia óptica"
            value={values.name}
            onChange={handleText}
            aria-invalid={Boolean(errors.name)}
            aria-describedby={errors.name ? 'service-name-error' : undefined}
          />
          <FieldError id="service-name-error" message={errors.name} />
        </div>

        <div className="field">
          <label htmlFor="service-description">Descripción (opcional)</label>
          <textarea
            id="service-description"
            name="description"
            rows={3}
            placeholder="Indicaciones o detalle del servicio"
            value={values.description}
            onChange={handleText}
          />
        </div>

        <div className="form-grid">
          <div className="field">
            <label htmlFor="service-duration">Duración (minutos)</label>
            <input
              id="service-duration"
              name="durationMinutes"
              type="text"
              inputMode="numeric"
              placeholder="Ej. 30"
              value={values.durationMinutes}
              onChange={handleText}
              aria-invalid={Boolean(errors.durationMinutes)}
              aria-describedby={errors.durationMinutes ? 'service-duration-error' : undefined}
            />
            <FieldError id="service-duration-error" message={errors.durationMinutes} />
          </div>

          <div className="field">
            <label htmlFor="service-price">Precio (USD)</label>
            <input
              id="service-price"
              name="price"
              type="text"
              inputMode="decimal"
              placeholder="Ej. 45.00"
              value={values.price}
              onChange={handleText}
              aria-invalid={Boolean(errors.price)}
              aria-describedby={errors.price ? 'service-price-error' : undefined}
            />
            <FieldError id="service-price-error" message={errors.price} />
          </div>
        </div>

        <label className="check-row" htmlFor="service-preparation">
          <input
            id="service-preparation"
            type="checkbox"
            checked={values.requiresPreparation}
            onChange={handlePreparation}
          />
          <span>Requiere preparación previa del paciente</span>
        </label>

        <fieldset className="field-group">
          <legend>Especialidades compatibles</legend>
          <p className="field-hint">Además de la principal, estas especialidades también pueden realizar el servicio.</p>
          {compatibleOptions.length === 0 ? (
            <p className="field-hint">No hay otras especialidades disponibles.</p>
          ) : (
            <div className="check-grid">
              {compatibleOptions.map((specialty) => (
                <label key={specialty.id} className="check-row" htmlFor={`compatible-${specialty.id}`}>
                  <input
                    id={`compatible-${specialty.id}`}
                    type="checkbox"
                    checked={values.compatibleSpecialtyIds.includes(specialty.id)}
                    onChange={(event) => handleCompatible(specialty.id, event.target.checked)}
                  />
                  <span>{specialty.name}</span>
                </label>
              ))}
            </div>
          )}
        </fieldset>

        <div className="dialog-actions">
          <button type="button" className="btn btn-secondary" onClick={onClose} disabled={submitting}>Cancelar</button>
          <button type="submit" className="btn btn-primary" disabled={submitting}>
            {submitting ? 'Guardando...' : 'Guardar'}
          </button>
        </div>
      </form>
    </Dialog>
  )
}
