import { useRef, useState, type FormEvent } from 'react'
import Button from '../../components/ui/Button'
import Dialog from '../../components/ui/Dialog'
import { FormError } from '../../components/ui/Feedback'
import SelectField from '../../components/ui/SelectField'
import TextField from '../../components/ui/TextField'
import { useCatalog } from '../../hooks/useCatalog'
import { useReceptionAction } from '../../hooks/useReceptionAction'
import { useTimeChoice } from '../../hooks/useTimeChoice'
import { bookAppointment, searchPatients } from '../../services/appointmentService'
import type { PatientMatch } from '../../types/appointment'
import TimeFields from './TimeFields'

interface BookingDialogProps {
  liveVersion: number
  onBooked: () => void
  onClose: () => void
}

/** A new appointment for a patient: search, service, specialist and time. */
export default function BookingDialog({ liveVersion, onBooked, onClose }: BookingDialogProps) {
  const [term, setTerm] = useState('')
  const [matches, setMatches] = useState<PatientMatch[] | null>(null)
  const [patient, setPatient] = useState<PatientMatch | null>(null)
  const [serviceId, setServiceId] = useState('')
  const action = useReceptionAction()
  const catalog = useCatalog()
  const choice = useTimeChoice(serviceId, '', liveVersion, undefined, { patientId: patient?.patientId })
  const attempt = useRef({ request: '', key: '' })

  async function search(event: FormEvent) {
    event.preventDefault()
    if (term.trim().length < 3) {
      action.setError('Escribe al menos 3 caracteres.')
      return
    }
    setPatient(null)
    await action.run('book', async () => setMatches(await searchPatients(term.trim())), '')
  }

  async function book() {
    if (!patient || !serviceId || !choice.specialistId || !choice.startAt) {
      action.setError('Completa los campos obligatorios.')
      return
    }
    const request = `${patient.patientId}|${choice.specialistId}|${choice.startAt}`
    if (attempt.current.request !== request) attempt.current = { request, key: crypto.randomUUID() }
    const booked = await action.run('book', () =>
      bookAppointment(patient.patientId, choice.specialistId, serviceId, choice.startAt, attempt.current.key), '')
    if (booked) onBooked()
  }

  return (
    <Dialog title="Nueva cita" busy={action.busy} onClose={onClose}>
      <form onSubmit={(event) => void search(event)}>
        <TextField id="patient-term" label="Paciente (nombre o cédula)" value={term}
          onChange={(event) => setTerm(event.target.value)} />
        <Button type="submit" className="btn btn-secondary" disabled={action.busy}>Buscar paciente</Button>
      </form>
      {matches?.length === 0 && <p className="field-hint">No encontramos al paciente.</p>}
      {matches && matches.length > 0 && (
        <SelectField id="patient" label="Resultado" placeholder="Elige al paciente" value={patient?.patientId ?? ''}
          options={matches.map((match) => ({ value: match.patientId,
            label: `${match.fullName} · ${match.identificationNumber}` }))}
          onChange={(event) => setPatient(matches.find((match) => match.patientId === event.target.value) ?? null)} />
      )}
      <SelectField id="service" label="Servicio" placeholder="Elige un servicio" value={serviceId}
        options={catalog.services.filter((service) => service.active).map(({ id, name }) => ({ value: id, label: name }))}
        onChange={(event) => { setServiceId(event.target.value); choice.chooseSpecialist('') }} />
      {serviceId && <TimeFields choice={choice} />}
      <FormError message={action.error} />
      <div className="dialog-actions">
        <Button className="btn btn-secondary" disabled={action.busy} onClick={onClose}>Cancelar</Button>
        <Button className="btn btn-primary" disabled={action.busy} onClick={() => void book()}>
          {action.busy ? 'Guardando...' : 'Registrar cita'}
        </Button>
      </div>
    </Dialog>
  )
}
