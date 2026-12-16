import { useState, type ChangeEvent, type FormEvent } from 'react'
import { ApiConnectionError, ApiRequestError } from '../services/apiClient'

export interface ServerErrorDescription<F extends string> {
  field?: F
  message: string
}

interface SubmitOptions<F extends string> {
  validate: (values: Record<F, string>) => Partial<Record<F, string>>
  run: () => Promise<void>
  describeError: (code: string, field: string | undefined) => ServerErrorDescription<F>
  fallbackMessage: string
}

/** State shared by the sign-in and registration forms: values, errors and the submit flow. */
export function useFormState<F extends string>(
  initialValues: Record<F, string>,
  initialFormError: string | null = null,
) {
  const [values, setValues] = useState(initialValues)
  const [fieldErrors, setFieldErrors] = useState<Partial<Record<F, string>>>({})
  const [formError, setFormError] = useState<string | null>(initialFormError)
  const [isSubmitting, setIsSubmitting] = useState(false)

  function handleChange(event: ChangeEvent<HTMLInputElement>) {
    const field = event.target.name as F
    const value = event.target.value
    setValues((current) => ({ ...current, [field]: value }))
    setFieldErrors((current) => {
      const next = { ...current }
      delete next[field]
      return next
    })
    setFormError(null)
  }

  async function submit(event: FormEvent<HTMLFormElement>, options: SubmitOptions<F>) {
    event.preventDefault()

    const validationErrors = options.validate(values)
    if (Object.keys(validationErrors).length > 0) {
      setFieldErrors(validationErrors)
      setFormError(null)
      return
    }

    setIsSubmitting(true)
    setFieldErrors({})
    setFormError(null)

    try {
      await options.run()
    } catch (error) {
      if (error instanceof ApiRequestError) {
        const description = options.describeError(error.code, error.field)
        if (description.field) {
          setFieldErrors({ [description.field]: description.message } as Partial<Record<F, string>>)
        } else {
          setFormError(description.message)
        }
      } else if (error instanceof ApiConnectionError) {
        setFormError(error.message)
      } else {
        setFormError(options.fallbackMessage)
      }
    } finally {
      setIsSubmitting(false)
    }
  }

  return { values, setValues, fieldErrors, formError, isSubmitting, handleChange, submit }
}
