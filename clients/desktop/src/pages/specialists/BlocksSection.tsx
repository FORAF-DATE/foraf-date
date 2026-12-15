import { useCallback, useEffect, useMemo, useState, type FormEvent } from 'react'
import ConfirmDialog from '../../components/ConfirmDialog'
import Dialog from '../../components/Dialog'
import { useApiError } from '../../hooks/useApiError'
import { createBlock, listBlocks, releaseBlock } from '../../services/scheduleApi'
import type { BlockType, ScheduleBlock } from '../../types/schedule'
import {
  BLOCK_TYPES,
  REASON_MAX_LENGTH,
  blockTypeLabel,
  emptyBlockForm,
  formatBlockDate,
  toBlockInput,
  validateBlockForm,
  type BlockFormErrors,
  type BlockFormValues,
} from './blockForm'

type LoadState =
  | { status: 'loading' }
  | { status: 'ready'; blocks: ScheduleBlock[] }
  | { status: 'error'; message: string }

type StatusFilter = 'ACTIVE' | 'RELEASED' | 'ALL'

/** Temporary blocks of the agenda (surgery, absence, training…): created in a dialog and released after a confirmation. */
export default function BlocksSection({ specialistId, version, readOnly = false }: { specialistId: string; version: number; readOnly?: boolean }) {
  const describeError = useApiError()
  const [load, setLoad] = useState<LoadState>({ status: 'loading' })
  const [attempt, setAttempt] = useState(0)
  const [filter, setFilter] = useState<StatusFilter>('ACTIVE')
  const [creating, setCreating] = useState(false)
  const [releasing, setReleasing] = useState<ScheduleBlock | null>(null)
  const [notice, setNotice] = useState<string | null>(null)

  useEffect(() => {
    let active = true
    setLoad({ status: 'loading' })
    listBlocks(specialistId)
      .then((blocks) => { if (active) setLoad({ status: 'ready', blocks }) })
      .catch((error: unknown) => { if (active) setLoad({ status: 'error', message: describeError(error).message }) })
    return () => { active = false }
  }, [specialistId, attempt, describeError])

  // A new `version` means the agenda changed: reload without hiding what is on screen.
  useEffect(() => {
    if (version === 0) return
    let active = true
    listBlocks(specialistId)
      .then((blocks) => { if (active) setLoad({ status: 'ready', blocks }) })
      .catch((error: unknown) => { if (active) describeError(error) })
    return () => { active = false }
  }, [specialistId, version, describeError])

  // The dialogs close if the profile is deactivated while one is open.
  useEffect(() => {
    if (readOnly) {
      setCreating(false)
      setReleasing(null)
    }
  }, [readOnly])

  const blocks = load.status === 'ready' ? load.blocks : []
  const visible = useMemo(
    () => blocks.filter((block) => filter === 'ALL' || block.status === filter),
    [blocks, filter],
  )

  const upsert = useCallback((block: ScheduleBlock) => {
    setLoad((current) => {
      if (current.status !== 'ready') return current
      const exists = current.blocks.some((candidate) => candidate.id === block.id)
      const next = exists
        ? current.blocks.map((candidate) => (candidate.id === block.id ? block : candidate))
        : [...current.blocks, block]
      return { status: 'ready', blocks: next.sort((a, b) => a.startAt.localeCompare(b.startAt)) }
    })
  }, [])

  return (
    <section className="profile-section" aria-labelledby="blocks-title">
      <div className="page-header">
        <div>
          <h2 id="blocks-title">Bloqueos</h2>
          <p className="subtitle">Horas en las que no atiendes por una cirugía, una ausencia u otro motivo. Libéralos cuando ya no apliquen.</p>
        </div>
        {load.status === 'ready' && !readOnly && (
          <button type="button" className="btn btn-primary" onClick={() => { setNotice(null); setCreating(true) }}>Nuevo bloqueo</button>
        )}
      </div>

      {notice && <p className="notice-success" role="status">{notice}</p>}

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
          <div className="toolbar">
            <div className="toolbar-field">
              <label htmlFor="block-status-filter">Estado</label>
              <select id="block-status-filter" value={filter} onChange={(event) => setFilter(event.target.value as StatusFilter)}>
                <option value="ACTIVE">Activos</option>
                <option value="RELEASED">Liberados</option>
                <option value="ALL">Todos</option>
              </select>
            </div>
          </div>

          {visible.length === 0 ? (
            <div className="empty-state"><p>No hay información para mostrar.</p></div>
          ) : (
            <div className="table-wrap">
              <table className="data-table">
                <caption className="visually-hidden">Bloqueos</caption>
                <thead>
                  <tr>
                    <th scope="col">Tipo</th>
                    <th scope="col">Desde</th>
                    <th scope="col" className="col-narrowest">Hasta</th>
                    <th scope="col" className="col-wide">Motivo</th>
                    <th scope="col">Estado</th>
                    <th scope="col"><span className="visually-hidden">Acciones</span></th>
                  </tr>
                </thead>
                <tbody>
                  {visible.map((block) => (
                    <tr key={block.id}>
                      <td>
                        {blockTypeLabel(block.blockType)}
                        {block.reason && <span className="cell-sub cell-narrow" data-text={block.reason} />}
                      </td>
                      <td>
                        {formatBlockDate(block.startAt)}
                        <span className="cell-sub cell-narrowest" data-text={`hasta ${formatBlockDate(block.endAt)}`} />
                      </td>
                      <td className="col-narrowest">{formatBlockDate(block.endAt)}</td>
                      <td className="col-wide">{block.reason ?? '—'}</td>
                      <td>
                        <span className={block.status === 'ACTIVE' ? 'badge badge-active' : 'badge badge-inactive'}>
                          {block.status === 'ACTIVE' ? 'Activo' : 'Liberado'}
                        </span>
                      </td>
                      <td className="row-actions">
                        {block.status === 'ACTIVE' && !readOnly && (
                          <button type="button" className="btn btn-small" onClick={() => setReleasing(block)}
                            aria-label={`Liberar bloqueo del ${formatBlockDate(block.startAt)}`}>Liberar</button>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </>
      )}

      {creating && (
        <BlockDialog
          specialistId={specialistId}
          onClose={() => setCreating(false)}
          onCreated={(block) => { upsert(block); setCreating(false); setFilter('ACTIVE'); setNotice('Bloqueo creado correctamente.') }}
        />
      )}

      {releasing && (
        <ReleaseDialog
          specialistId={specialistId}
          block={releasing}
          onClose={() => setReleasing(null)}
          onReleased={(block) => { upsert(block); setReleasing(null); setNotice('Bloqueo liberado correctamente.') }}
        />
      )}
    </section>
  )
}

function BlockDialog({ specialistId, onClose, onCreated }: {
  specialistId: string
  onClose: () => void
  onCreated: (block: ScheduleBlock) => void
}) {
  const describeError = useApiError()
  const [values, setValues] = useState<BlockFormValues>(emptyBlockForm)
  const [errors, setErrors] = useState<BlockFormErrors>({})
  const [formError, setFormError] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)

  function change(update: Partial<BlockFormValues>) {
    setValues((current) => ({ ...current, ...update }))
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const invalid = validateBlockForm(values)
    setErrors(invalid)
    setFormError(null)
    if (Object.keys(invalid).length > 0) return
    setSaving(true)
    try {
      onCreated(await createBlock(specialistId, toBlockInput(values)))
    } catch (error) {
      setFormError(describeError(error).message)
      setSaving(false)
    }
  }

  return (
    <Dialog title="Nuevo bloqueo" onClose={onClose} busy={saving}>
      <form onSubmit={handleSubmit} noValidate>
        {formError && <p className="form-error" role="alert">{formError}</p>}

        <div className="field">
          <label htmlFor="block-type">Tipo</label>
          <select id="block-type" value={values.blockType} aria-invalid={Boolean(errors.blockType)}
            onChange={(event) => change({ blockType: event.target.value as BlockType | '' })}>
            <option value="">Elige un tipo</option>
            {BLOCK_TYPES.map((type) => <option key={type.value} value={type.value}>{type.label}</option>)}
          </select>
          {errors.blockType && <p className="field-error" role="alert">{errors.blockType}</p>}
        </div>

        <div className="field">
          <label htmlFor="block-start">Desde</label>
          <input id="block-start" type="datetime-local" value={values.startAt} aria-invalid={Boolean(errors.startAt)}
            onChange={(event) => change({ startAt: event.target.value })} />
          {errors.startAt && <p className="field-error" role="alert">{errors.startAt}</p>}
        </div>

        <div className="field">
          <label htmlFor="block-end">Hasta</label>
          <input id="block-end" type="datetime-local" value={values.endAt} aria-invalid={Boolean(errors.endAt)}
            onChange={(event) => change({ endAt: event.target.value })} />
          {errors.endAt && <p className="field-error" role="alert">{errors.endAt}</p>}
        </div>

        <div className="field">
          <label htmlFor="block-reason">Motivo (opcional)</label>
          <input id="block-reason" type="text" maxLength={REASON_MAX_LENGTH} value={values.reason}
            aria-invalid={Boolean(errors.reason)} onChange={(event) => change({ reason: event.target.value })} />
          {errors.reason && <p className="field-error" role="alert">{errors.reason}</p>}
        </div>

        <div className="dialog-actions">
          <button type="button" className="btn btn-secondary" onClick={onClose} disabled={saving}>Cancelar</button>
          <button type="submit" className="btn btn-primary" disabled={saving}>{saving ? 'Guardando...' : 'Crear bloqueo'}</button>
        </div>
      </form>
    </Dialog>
  )
}

function ReleaseDialog({ specialistId, block, onClose, onReleased }: {
  specialistId: string
  block: ScheduleBlock
  onClose: () => void
  onReleased: (block: ScheduleBlock) => void
}) {
  const describeError = useApiError()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function handleConfirm() {
    setBusy(true)
    setError(null)
    try {
      onReleased(await releaseBlock(specialistId, block.id))
    } catch (failure) {
      setError(describeError(failure).message)
      setBusy(false)
    }
  }

  return (
    <ConfirmDialog
      title="Confirmar liberación"
      message={`${blockTypeLabel(block.blockType)} del ${formatBlockDate(block.startAt)} al ${formatBlockDate(block.endAt)}: esas horas volverán a estar disponibles.`}
      confirmLabel="Liberar"
      busyLabel="Guardando..."
      busy={busy}
      error={error}
      onConfirm={() => void handleConfirm()}
      onCancel={onClose}
    />
  )
}
