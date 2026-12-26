import Button from '../../components/ui/Button'
import { FormError, Loading } from '../../components/ui/Feedback'
import SelectField from '../../components/ui/SelectField'
import TextField from '../../components/ui/TextField'
import type { TimeChoice } from '../../hooks/useTimeChoice'
import { formatTime, todayInClinic } from '../../utils/clinicTime'

/** Specialist, date and free times of the chosen service. */
export default function TimeFields({ choice }: { choice: TimeChoice }) {
  const { specialists, slots, specialistId, date, startAt } = choice

  return (
    <>
      <SelectField id="time-specialist" label="Especialista" placeholder="Elige un especialista" value={specialistId}
        options={specialists.status === 'ready'
          ? specialists.data.map(({ id, fullName }) => ({ value: id, label: fullName })) : []}
        onChange={(event) => choice.chooseSpecialist(event.target.value)} />
      {specialists.status === 'error' && <FormError message={specialists.message} />}
      <TextField id="time-date" label="Fecha" type="date" min={todayInClinic()} value={date}
        onChange={(event) => choice.chooseDate(event.target.value)} />
      {specialistId && slots.status === 'loading' && <Loading />}
      {slots.status === 'error' && <FormError message={slots.message} />}
      {specialistId && slots.status === 'ready' && slots.data.length === 0 && (
        <p className="field-hint">No hay horarios disponibles en esta fecha.</p>
      )}
      {slots.status === 'ready' && (
        <div className="slot-list">
          {slots.data.map((slot) => (
            <Button key={slot.start} aria-pressed={slot.start === startAt}
              className={`btn btn-small${slot.start === startAt ? ' slot-selected' : ''}`}
              onClick={() => choice.chooseTime(slot.start)}>
              {formatTime(slot.start)}
            </Button>
          ))}
        </div>
      )}
    </>
  )
}
