import { useState, type FormEvent } from 'react'
import { changeStandardPrice } from '../services/catalogService'
import type { StandardPrice } from '../types/catalog'
import { priceFromInput, validatePrice } from '../utils/catalogForm'
import { useApiError } from './useApiError'

/** Value, validation and saving of a new standard price. */
export function usePriceForm(onSaved: (price: StandardPrice) => void) {
  const describeError = useApiError()
  const [value, setValue] = useState('')
  const [fieldError, setFieldError] = useState<string | null>(null)
  const [formError, setFormError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)

  function type(next: string) {
    setValue(next)
    setFieldError(null)
    setNotice(null)
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const invalid = validatePrice(value)
    setNotice(null)
    setFormError(null)
    if (invalid) {
      setFieldError(invalid)
      return
    }
    setFieldError(null)
    setSaving(true)
    try {
      onSaved(await changeStandardPrice(priceFromInput(value)))
      setValue('')
      setNotice('Precio actualizado correctamente.')
    } catch (error) {
      const described = describeError(error)
      if (described.field === 'price') setFieldError(described.message)
      else setFormError(described.message)
    } finally {
      setSaving(false)
    }
  }

  return { value, type, fieldError, formError, notice, saving, submit }
}
