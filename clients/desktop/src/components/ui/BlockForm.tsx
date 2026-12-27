import type { FormEvent } from 'react'
import type { BlockType } from '../../types/schedule'
import { BLOCK_TYPES, REASON_MAX_LENGTH, type BlockFormErrors, type BlockFormValues } from '../../utils/blockForm'
import Button from './Button'
import { FormError } from './Feedback'
import TextField from './TextField'

interface BlockFormProps {
  values: BlockFormValues
  times: string[]
  errors: BlockFormErrors
  formError: string | null
  saving: boolean
  onChange: (update: Partial<BlockFormValues>) => void
  onSubmit: (event: FormEvent<HTMLFormElement>) => void
  onCancel: () => void
}

interface DateAndTimeProps {
  id: string
  label: string
  timeLabel: string
  value: string
  times: string[]
  error?: string
  onChange: (value: string) => void
}

/** A day and one of the working hours, kept together as `yyyy-MM-ddTHH:mm`. */
function DateAndTime({ id, label, timeLabel, value, times, error, onChange }: DateAndTimeProps) {
  const [date = '', time = ''] = value.split('T')
  return (
    <>
      <TextField id={id} label={label} type="date" value={date} error={error}
        onChange={(event) => onChange(`${event.target.value}T${time}`)} />
      <div className="field">
        <label htmlFor={`${id}-time`}>{timeLabel}</label>
        <select id={`${id}-time`} value={time} onChange={(event) => onChange(`${date}T${event.target.value}`)}>
          <option value="">Elige una hora</option>
          {times.map((option) => <option key={option} value={option}>{option}</option>)}
        </select>
      </div>
    </>
  )
}

export default function BlockForm({ values, times, errors, formError, saving, onChange, onSubmit, onCancel }: BlockFormProps) {
  return (
    <form onSubmit={onSubmit} noValidate>
      <FormError message={formError} />

      <div className="field">
        <label htmlFor="block-type">Tipo</label>
        <select id="block-type" value={values.blockType} aria-invalid={Boolean(errors.blockType)}
          onChange={(event) => onChange({ blockType: event.target.value as BlockType | '' })}>
          <option value="">Elige un tipo</option>
          {BLOCK_TYPES.map((type) => <option key={type.value} value={type.value}>{type.label}</option>)}
        </select>
        {errors.blockType && <p className="field-error" role="alert">{errors.blockType}</p>}
      </div>

      <DateAndTime id="block-start" label="Desde" timeLabel="Hora de inicio" value={values.startAt} times={times} error={errors.startAt}
        onChange={(startAt) => onChange({ startAt })} />
      <DateAndTime id="block-end" label="Hasta" timeLabel="Hora de fin" value={values.endAt} times={times} error={errors.endAt}
        onChange={(endAt) => onChange({ endAt })} />
      <TextField id="block-reason" label="Motivo (opcional)" type="text" maxLength={REASON_MAX_LENGTH} value={values.reason}
        error={errors.reason} onChange={(event) => onChange({ reason: event.target.value })} />

      <div className="dialog-actions">
        <Button className="btn btn-secondary" onClick={onCancel} disabled={saving}>Cancelar</Button>
        <Button type="submit" className="btn btn-primary" disabled={saving}>{saving ? 'Guardando...' : 'Crear bloqueo'}</Button>
      </div>
    </form>
  )
}
