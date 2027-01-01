import { useState, type FormEvent } from 'react'
import { createBlock } from '../services/scheduleService'
import type { ScheduleBlock } from '../types/schedule'
import { emptyBlockForm, toBlockInput, validateBlockForm, type BlockFormErrors, type BlockFormValues } from '../utils/blockForm'
import { useApiError } from './useApiError'
import { useClinicHours } from './useClinicHours'

/** Values, validation and creation of a new block. */
export function useBlockForm(specialistId: string, onCreated: (block: ScheduleBlock) => void) {
  const describeError = useApiError()
  const hours = useClinicHours()
  const [values, setValues] = useState<BlockFormValues>(emptyBlockForm)
  const [errors, setErrors] = useState<BlockFormErrors>({})
  const [formError, setFormError] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)

  function change(update: Partial<BlockFormValues>) {
    setValues((current) => ({ ...current, ...update }))
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const invalid = validateBlockForm(values, hours)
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

  return { values, errors, formError, saving, change, submit }
}
