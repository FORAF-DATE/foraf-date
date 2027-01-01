import { useState, type FormEvent } from 'react'
import Button from '../../components/ui/Button'
import ConfirmDialog from '../../components/ui/ConfirmDialog'
import { FormError, SuccessNotice } from '../../components/ui/Feedback'
import TextField from '../../components/ui/TextField'
import { saveDraft, signConsultation } from '../../services/recordService'
import type { ClinicalContent, HistoryEntry, PrescriptionItem } from '../../types/record'
import { useApiError } from '../../hooks/useApiError'
import { recordSaveMessage } from '../../utils/recordErrors'

const EMPTY: ClinicalContent = {
  reason: '', diagnosis: '', instructions: '', privateObservations: '', prescription: [],
}
const NO_MEDICINE: PrescriptionItem = { medication: '', dose: '', frequency: '', duration: '' }
const TEXTS = [
  ['reason', 'Motivo de consulta'],
  ['diagnosis', 'Diagnóstico'],
  ['instructions', 'Indicaciones para el paciente'],
  ['privateObservations', 'Observaciones privadas (el paciente no las ve)'],
] as const
const ITEM_FIELDS = [
  ['medication', 'Medicamento', 160], ['dose', 'Dosis', 80], ['frequency', 'Frecuencia', 80],
  ['duration', 'Duración', 80],
] as const

export default function ConsultationForm({ entry, onSaved }: { entry: HistoryEntry; onSaved: () => void }) {
  const describeError = useApiError()
  const [content, setContent] = useState<ClinicalContent>(entry.record?.content ?? EMPTY)
  const [record, setRecord] = useState(entry.record)
  const [busy, setBusy] = useState(false)
  const [notice, setNotice] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [confirming, setConfirming] = useState(false)

  const change = (next: Partial<ClinicalContent>) => {
    setContent((current) => ({ ...current, ...next }))
    setNotice(null)
  }
  const changeItem = (index: number, next: Partial<PrescriptionItem>) => change({
    prescription: content.prescription.map((item, position) => (position === index ? { ...item, ...next } : item)),
  })

  function incompleteMedicine() {
    return content.prescription.some((item) => !item.medication.trim() || !item.dose.trim() || !item.frequency.trim())
  }

  async function run(action: () => Promise<void>) {
    setBusy(true)
    setError(null)
    setNotice(null)
    try {
      await action()
    } catch (failure) {
      describeError(failure)
      setError(recordSaveMessage(failure))
    } finally {
      setBusy(false)
      setConfirming(false)
    }
  }

  function save(event: FormEvent) {
    event.preventDefault()
    if (incompleteMedicine()) {
      setError('Complete el medicamento, la dosis y la frecuencia.')
      return
    }
    void run(async () => {
      setRecord(await saveDraft(entry.appointment.appointmentId, record?.version ?? null, content))
      setNotice('Borrador guardado.')
    })
  }

  function askToSign() {
    if (!content.reason.trim() || !content.diagnosis.trim()) {
      setError('Complete el motivo y el diagnóstico para firmar.')
    } else if (incompleteMedicine()) {
      setError('Complete el medicamento, la dosis y la frecuencia.')
    } else {
      setError(null)
      setConfirming(true)
    }
  }

  // What is on screen is saved first, so what is signed is what the specialist sees.
  const sign = () => void run(async () => {
    const saved = entry.editable
      ? await saveDraft(entry.appointment.appointmentId, record?.version ?? null, content)
      : record!
    setRecord(saved)
    await signConsultation(saved.id, saved.version)
    onSaved()
  })

  return (
    <form onSubmit={save} noValidate>
      {TEXTS.map(([name, label]) => (
        <div className="field" key={name}>
          <label htmlFor={`record-${name}`}>{label}</label>
          <textarea id={`record-${name}`} rows={3} maxLength={4000} value={content[name]} readOnly={!entry.editable}
            onChange={(event) => change({ [name]: event.target.value })} />
        </div>
      ))}
      <fieldset className="field-group" disabled={!entry.editable}>
        <legend>Receta</legend>
        {content.prescription.map((item, index) => (
          <div className="agenda-filters" key={index}>
            {ITEM_FIELDS.map(([name, label, size]) => (
              <TextField key={name} id={`medicine-${index}-${name}`} label={label} maxLength={size} value={item[name]}
                onChange={(event) => changeItem(index, { [name]: event.target.value })} />
            ))}
            <Button className="btn btn-small" aria-label={`Quitar medicamento ${index + 1}`}
              onClick={() => change({ prescription: content.prescription.filter((_, position) => position !== index) })}>
              Quitar
            </Button>
          </div>
        ))}
        <div className="form-actions">
          <Button className="btn btn-secondary"
            onClick={() => change({ prescription: [...content.prescription, NO_MEDICINE] })}>
            Agregar medicamento
          </Button>
        </div>
      </fieldset>
      <SuccessNotice message={notice} />
      <FormError message={error} />
      <div className="form-actions">
        {entry.editable && (
          <Button type="submit" className="btn btn-secondary" disabled={busy}>Guardar borrador</Button>
        )}
        <Button className="btn btn-primary" disabled={busy} onClick={askToSign}>Firmar consulta</Button>
      </div>
      {confirming && (
        <ConfirmDialog title="Firmar consulta" confirmLabel="Firmar" busy={busy} error={null}
          message="Una consulta firmada ya no se puede modificar; solo se le pueden agregar notas."
          onConfirm={sign} onCancel={() => setConfirming(false)} />
      )}
    </form>
  )
}
