import type { FormEvent } from 'react'
import type { BlockType } from '../../types/schedule'
import { BLOCK_TYPES, REASON_MAX_LENGTH, type BlockFormErrors, type BlockFormValues } from '../../utils/blockForm'
import Button from './Button'
import { FormError } from './Feedback'
import TextField from './TextField'

interface BlockFormProps {
  values: BlockFormValues
  errors: BlockFormErrors
  formError: string | null
  saving: boolean
  onChange: (update: Partial<BlockFormValues>) => void
  onSubmit: (event: FormEvent<HTMLFormElement>) => void
  onCancel: () => void
}

export default function BlockForm({ values, errors, formError, saving, onChange, onSubmit, onCancel }: BlockFormProps) {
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

      <TextField id="block-start" label="Desde" type="datetime-local" value={values.startAt} error={errors.startAt}
        onChange={(event) => onChange({ startAt: event.target.value })} />
      <TextField id="block-end" label="Hasta" type="datetime-local" value={values.endAt} error={errors.endAt}
        onChange={(event) => onChange({ endAt: event.target.value })} />
      <TextField id="block-reason" label="Motivo (opcional)" type="text" maxLength={REASON_MAX_LENGTH} value={values.reason}
        error={errors.reason} onChange={(event) => onChange({ reason: event.target.value })} />

      <div className="dialog-actions">
        <Button className="btn btn-secondary" onClick={onCancel} disabled={saving}>Cancelar</Button>
        <Button type="submit" className="btn btn-primary" disabled={saving}>{saving ? 'Guardando...' : 'Crear bloqueo'}</Button>
      </div>
    </form>
  )
}
