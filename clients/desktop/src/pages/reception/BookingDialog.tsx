import { useRef, useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { PATHS } from '../../config/paths'
import Button from '../../components/ui/Button'
import Dialog from '../../components/ui/Dialog'
import { FormError } from '../../components/ui/Feedback'
import SelectField from '../../components/ui/SelectField'
import TextField from '../../components/ui/TextField'
import { useCatalog } from '../../hooks/useCatalog'
import { usePaymentAction } from '../../hooks/usePaymentAction'
import { useReceptionAction } from '../../hooks/useReceptionAction'
import { useTimeChoice } from '../../hooks/useTimeChoice'
import { confirmHold, holdSlot, releaseHold, searchPatients } from '../../services/appointmentService'
import { getStandardPrice } from '../../services/catalogService'
import { chargeAtCounter } from '../../services/paymentService'
import type { PatientMatch } from '../../types/appointment'
import TimeFields from './TimeFields'

interface BookingDialogProps {
  liveVersion: number
  onBooked: (message: string) => void
  onClose: () => void
}

/** A new appointment for a patient: search, service, specialist, time and, when it has a price, its cash payment. */
export default function BookingDialog({ liveVersion, onBooked, onClose }: BookingDialogProps) {
  const [term, setTerm] = useState('')
  const [matches, setMatches] = useState<PatientMatch[] | null>(null)
  const [patient, setPatient] = useState<PatientMatch | null>(null)
  const [serviceId, setServiceId] = useState('')
  const action = useReceptionAction()
  const catalog = useCatalog()
  const choice = useTimeChoice(serviceId, '', liveVersion, undefined, { patientId: patient?.patientId })
  const attempt = useRef({ request: '', key: '' })
  const payment = usePaymentAction()
  /** Set once the slot is held and only its cash payment is missing. */
  const [charge, setCharge] = useState<{ appointmentId: string; amount: string; warning: string | null } | null>(null)
  const [unpriced, setUnpriced] = useState(false)
  const chargeKey = useRef('')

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
    let toPay: typeof charge = null
    let free = false
    const booked = await action.run('book', async () => {
      const hold = await holdSlot(patient.patientId, choice.specialistId, serviceId, choice.startAt,
        attempt.current.key)
      if (hold.paymentRequired) {
        const { price } = await getStandardPrice()
        toPay = { appointmentId: hold.id, amount: price.toFixed(2), warning: hold.deadlinePassed
          ? `La cita es en menos de ${hold.changeDeadlineHours} horas: el paciente no podrá cancelarla ni reprogramarla.`
          : null }
        return
      }
      await confirmHold(hold.id)
      // Without a price nothing can be charged, which whoever books should know.
      free = await getStandardPrice().then(({ price }) => price === 0, () => false)
    }, '')
    if (!booked) return
    if (toPay) {
      chargeKey.current = crypto.randomUUID()
      setCharge(toPay)
    } else if (free) setUnpriced(true)
    else onBooked('Cita registrada.')
  }

  async function collect() {
    if (!charge) return
    const paid = await payment.run('charge', () => chargeAtCounter(charge.appointmentId, chargeKey.current), '')
    if (paid) onBooked('Pago registrado. La cita está confirmada.')
  }

  /** Leaving without charging frees the slot; if that fails, the hold ends by itself. */
  function abandon() {
    if (charge) void releaseHold(charge.appointmentId).catch(() => undefined)
    onClose()
  }

  if (unpriced) {
    return (
      <Dialog title="Nueva cita" busy={false} onClose={() => onBooked('Cita registrada.')}>
        <p>La cita quedó registrada sin cobro porque los servicios no tienen precio.</p>
        <div className="dialog-actions">
          <Link className="btn btn-secondary" to={PATHS.price}>Configura el precio</Link>
          <Button className="btn btn-primary" onClick={() => onBooked('Cita registrada.')}>Aceptar</Button>
        </div>
      </Dialog>
    )
  }

  if (charge) {
    return (
      <Dialog title="Agendar y cobrar en efectivo" busy={payment.busy} onClose={abandon}>
        <p>{patient?.fullName}</p>
        <p><strong>Total: {charge.amount} USD</strong></p>
        {charge.warning && <p className="field-hint">{charge.warning}</p>}
        <p className="field-hint">Recibe el dinero antes de confirmar.</p>
        <FormError message={payment.error} />
        <div className="dialog-actions">
          <Button className="btn btn-secondary" disabled={payment.busy} onClick={abandon}>Cancelar</Button>
          <Button className="btn btn-primary" disabled={payment.busy} onClick={() => void collect()}>
            {payment.busy ? 'Registrando...' : 'Confirmar cobro'}
          </Button>
        </div>
      </Dialog>
    )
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
