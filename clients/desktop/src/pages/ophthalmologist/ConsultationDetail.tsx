import { useState, type FormEvent } from 'react'
import Button from '../../components/ui/Button'
import CheckField from '../../components/ui/CheckField'
import { FormError, SuccessNotice } from '../../components/ui/Feedback'
import { useApiError } from '../../hooks/useApiError'
import { addNote } from '../../services/recordService'
import type { Consultation } from '../../types/record'
import { dateTimeInClinic } from '../../utils/clinicTime'
import { recordSaveMessage } from '../../utils/recordErrors'

interface ConsultationDetailProps {
  record: Consultation
  /** Only its author adds notes to a signed record. */
  canAddNotes: boolean
  onSaved: () => void
}

export default function ConsultationDetail({ record, canAddNotes, onSaved }: ConsultationDetailProps) {
  const { content } = record
  return (
    <>
      <p className="field-hint">
        {record.signedAt ? `Consulta firmada el ${dateTimeInClinic(record.signedAt)}.` : 'Borrador sin firmar.'}
      </p>
      <dl className="profile-summary">
        <div><dt>Motivo de consulta</dt><dd>{content.reason || '—'}</dd></div>
        <div><dt>Diagnóstico</dt><dd>{content.diagnosis || '—'}</dd></div>
        <div><dt>Indicaciones</dt><dd>{content.instructions || '—'}</dd></div>
        <div><dt>Observaciones privadas</dt><dd>{content.privateObservations || '—'}</dd></div>
      </dl>
      <h3>Receta</h3>
      {content.prescription.length === 0 ? <p className="field-hint">Sin medicamentos.</p> : (
        <ul>
          {content.prescription.map((item, index) => (
            <li key={index}>
              {[item.medication, item.dose, item.frequency, item.duration].filter(Boolean).join(' · ')}
            </li>
          ))}
        </ul>
      )}
      {record.addenda.length > 0 && (
        <>
          <h3>Notas añadidas</h3>
          <ul>
            {record.addenda.map((added) => (
              <li key={added.id}>
                {dateTimeInClinic(added.createdAt)}: {added.note}
                {!added.visibleToPatient && ' (solo para la clínica)'}
              </li>
            ))}
          </ul>
        </>
      )}
      {record.signed && canAddNotes && <NoteForm id={record.id} onSaved={onSaved} />}
    </>
  )
}

function NoteForm({ id, onSaved }: { id: string; onSaved: () => void }) {
  const describeError = useApiError()
  const [note, setNote] = useState('')
  const [visible, setVisible] = useState(false)
  const [busy, setBusy] = useState(false)
  const [notice, setNotice] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)

  async function submit(event: FormEvent) {
    event.preventDefault()
    setNotice(null)
    if (!note.trim()) {
      setError('Escriba la nota.')
      return
    }
    setBusy(true)
    setError(null)
    try {
      await addNote(id, note, visible)
      setNote('')
      setNotice('Nota agregada.')
      onSaved()
    } catch (failure) {
      describeError(failure)
      setError(recordSaveMessage(failure))
    } finally {
      setBusy(false)
    }
  }

  return (
    <form onSubmit={(event) => void submit(event)} noValidate>
      <div className="field">
        <label htmlFor="record-note">Nueva nota</label>
        <textarea id="record-note" rows={2} maxLength={4000} value={note}
          onChange={(event) => setNote(event.target.value)} />
      </div>
      <CheckField label="Visible para el paciente" checked={visible}
        onChange={(event) => setVisible(event.target.checked)} />
      <SuccessNotice message={notice} />
      <FormError message={error} />
      <div className="form-actions">
        <Button type="submit" className="btn btn-secondary" disabled={busy}>Agregar nota</Button>
      </div>
    </form>
  )
}
