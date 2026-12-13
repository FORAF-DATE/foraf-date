import { useEffect, useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { useApiError } from '../../hooks/useApiError'
import { useStaffSession } from '../../hooks/useStaffSession'
import { followPrice } from '../../services/agendaStream'
import { changeStandardPrice, getStandardPrice } from '../../services/catalogApi'
import type { StandardPrice } from '../../types/catalog'
import { canReadCatalog } from '../../utils/navigation'
import { formatPrice, priceFromInput, validatePrice } from './catalogForm'

type LoadState =
  | { status: 'loading' }
  | { status: 'ready'; price: StandardPrice }
  | { status: 'error'; message: string }

function formatDate(iso: string): string {
  return new Date(iso).toLocaleString('es-EC', { dateStyle: 'medium', timeStyle: 'short' })
}

/** The foundation charges one price for every service; administration and reception keep it up to date here. */
export default function PricePage() {
  const session = useStaffSession()
  if (!canReadCatalog(session.role)) {
    return (
      <section className="content-card content-card-narrow">
        <h1>Precio de la consulta</h1>
        <p className="form-error" role="alert">No tienes acceso a esta sección. El precio solo está disponible para administración y recepción.</p>
        <Link className="btn btn-secondary" to="/panel">Volver al inicio</Link>
      </section>
    )
  }
  return <PriceEditor />
}

function PriceEditor() {
  const describeError = useApiError()
  const [load, setLoad] = useState<LoadState>({ status: 'loading' })
  const [attempt, setAttempt] = useState(0)
  const [value, setValue] = useState('')
  const [fieldError, setFieldError] = useState<string | null>(null)
  const [formError, setFormError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)

  useEffect(() => {
    let active = true
    setLoad({ status: 'loading' })
    getStandardPrice()
      .then((price) => { if (active) setLoad({ status: 'ready', price }) })
      .catch((error: unknown) => { if (active) setLoad({ status: 'error', message: describeError(error).message }) })
    return () => { active = false }
  }, [attempt, describeError])

  // Administration and reception share the price: a change made elsewhere is shown without touching what is typed.
  useEffect(() => {
    let active = true
    const stop = followPrice(() => {
      getStandardPrice()
        .then((price) => {
          // An answer older than what is shown (a save finished meanwhile) is ignored.
          if (active) {
            setLoad((current) => (current.status === 'ready' && Date.parse(price.updatedAt) < Date.parse(current.price.updatedAt)
              ? current
              : { status: 'ready', price }))
          }
        })
        .catch((error: unknown) => { if (active) describeError(error) })
    })
    return () => {
      active = false
      stop()
    }
  }, [describeError])

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const invalid = validatePrice(value)
    setNotice(null)
    setFormError(null)
    if (invalid) {
      setFieldError(invalid)
      return
    }
    setFieldError(null)
    setSaving(true)
    try {
      const price = await changeStandardPrice(priceFromInput(value))
      setLoad({ status: 'ready', price })
      setValue('')
      setNotice('Precio actualizado correctamente.')
    } catch (error) {
      const described = describeError(error)
      if (described.field === 'price') setFieldError(described.message)
      else setFormError(described.message)
    } finally {
      setSaving(false)
    }
  }

  return (
    <section className="content-card content-card-narrow">
      <h1>Precio de la consulta</h1>
      <p className="subtitle">La fundación cobra el mismo precio estimado por todas las consultas. Al cambiarlo, se actualiza en todos los motivos de consulta.</p>

      {load.status === 'loading' && <p role="status" className="field-hint">Cargando…</p>}

      {load.status === 'error' && (
        <div className="form-error" role="alert">
          <div>{load.message}</div>
          <div className="error-retry-action">
            <button type="button" className="btn-retry-inline" onClick={() => setAttempt(attempt + 1)}>Reintentar</button>
          </div>
        </div>
      )}

      {load.status === 'ready' && (
        <>
          <div className="price-current" aria-live="polite">
            <span className="detail-stat-label">Precio actual</span>
            <span className="price-current-value" data-testid="current-price">{formatPrice(load.price.price)}</span>
            <span className="field-hint">Última actualización: {formatDate(load.price.updatedAt)}</span>
          </div>

          {notice && <p className="notice-success" role="status">{notice}</p>}
          {formError && <p className="form-error" role="alert">{formError}</p>}

          <form onSubmit={handleSubmit} noValidate className="price-form">
            <div className="field">
              <label htmlFor="standard-price">Nuevo precio (USD)</label>
              <input
                id="standard-price"
                type="text"
                inputMode="decimal"
                placeholder="Ej. 25.00"
                value={value}
                onChange={(event) => { setValue(event.target.value); setFieldError(null); setNotice(null) }}
                aria-invalid={Boolean(fieldError)}
                aria-describedby={fieldError ? 'standard-price-error' : undefined}
              />
              {fieldError && <p className="field-error" id="standard-price-error" role="alert">{fieldError}</p>}
            </div>
            <button type="submit" className="btn btn-primary" disabled={saving}>
              {saving ? 'Guardando...' : 'Guardar precio'}
            </button>
          </form>
        </>
      )}
    </section>
  )
}
