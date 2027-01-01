import { useState, type FormEvent } from 'react'
import Button from '../../components/ui/Button'
import { FormError, SuccessNotice } from '../../components/ui/Feedback'
import TextField from '../../components/ui/TextField'
import { useReceptionAction } from '../../hooks/useReceptionAction'
import { saveClinicHours } from '../../services/scheduleService'
import type { ClinicHours } from '../../types/schedule'

/** The opening and closing time of the clinic, Monday to Friday. */
export default function ClinicHoursForm({ hours }: { hours: ClinicHours }) {
  const [values, setValues] = useState(hours)
  const action = useReceptionAction()
  // Another administrator changed the hours: show theirs.
  const [shown, setShown] = useState(hours)
  if (shown.opening !== hours.opening || shown.closing !== hours.closing) {
    setShown(hours)
    setValues(hours)
  }

  function change(update: Partial<ClinicHours>) {
    action.clear()
    setValues({ ...values, ...update })
  }

  async function submit(event: FormEvent) {
    event.preventDefault()
    if (!values.opening || !values.closing || values.opening >= values.closing) {
      action.clear()
      action.setError('La hora de apertura debe ser anterior a la de cierre.')
      return
    }
    await action.run('rules', () => saveClinicHours(values), 'Horario de atención actualizado.')
  }

  return (
    <form onSubmit={(event) => void submit(event)} noValidate>
      <div className="rules-grid">
        <TextField id="clinic-opening" label="Hora de apertura" type="time" value={values.opening}
          onChange={(event) => change({ opening: event.target.value })} />
        <TextField id="clinic-closing" label="Hora de cierre" type="time" value={values.closing}
          onChange={(event) => change({ closing: event.target.value })} />
      </div>
      <p className="field-hint">De lunes a viernes. Si lo reduces, las citas que queden fuera pasan a requerir reprogramación.</p>
      <SuccessNotice message={action.notice} />
      <FormError message={action.error} />
      <Button type="submit" className="btn btn-primary" disabled={action.busy}>
        {action.busy ? 'Guardando...' : 'Guardar horario de atención'}
      </Button>
    </form>
  )
}
