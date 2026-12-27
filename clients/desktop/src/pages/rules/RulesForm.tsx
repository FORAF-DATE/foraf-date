import { useState, type FormEvent } from 'react'
import Button from '../../components/ui/Button'
import { FormError, SuccessNotice } from '../../components/ui/Feedback'
import TextField from '../../components/ui/TextField'
import { useReceptionAction } from '../../hooks/useReceptionAction'
import { saveRules } from '../../services/appointmentService'
import type { AppointmentRules } from '../../types/appointment'
import { RULE_FIELDS, toRules, toValues, validateRules } from '../../utils/appointmentRules'

export default function RulesForm({ rules }: { rules: AppointmentRules }) {
  const [values, setValues] = useState(() => toValues(rules))
  const action = useReceptionAction()
  // Another administrator changed the rules: show theirs.
  const [shown, setShown] = useState(rules)
  if (JSON.stringify(shown) !== JSON.stringify(rules)) {
    setShown(rules)
    setValues(toValues(rules))
  }

  async function submit(event: FormEvent) {
    event.preventDefault()
    const invalid = validateRules(values)
    if (invalid) {
      action.clear()
      action.setError(invalid)
      return
    }
    await action.run('rules', () => saveRules(toRules(values)), 'Reglas actualizadas.')
  }

  return (
    <form onSubmit={(event) => void submit(event)} noValidate>
      <div className="rules-grid">
        {RULE_FIELDS.map(({ name, label, min, max }) => (
          <TextField key={name} id={`rule-${name}`} label={label} type="number" min={min} max={max} value={values[name]}
            onChange={(event) => { action.clear(); setValues({ ...values, [name]: event.target.value }) }} />
        ))}
      </div>
      <SuccessNotice message={action.notice} />
      <FormError message={action.error} />
      <Button type="submit" className="btn btn-primary" disabled={action.busy}>
        {action.busy ? 'Guardando...' : 'Guardar reglas'}
      </Button>
    </form>
  )
}
