import { useState, type FormEvent } from 'react'
import { registerSpecialist, updateSpecialist } from '../services/specialistService'
import type { OfferedService, Specialist } from '../types/specialist'
import { emptySpecialistForm, formFromSpecialist, toSpecialistInput, validateSpecialistForm, type SpecialistFormErrors, type SpecialistFormValues } from '../utils/specialistForm'
import { toggled } from '../utils/listFilters'
import { useApiError } from './useApiError'

/** Values, validation and saving of the specialist's registration or edition. */
export function useSpecialistForm(profile: Specialist | null, onSaved: (saved: Specialist) => void) {
  const describeError = useApiError()
  const [values, setValues] = useState<SpecialistFormValues>(() => (profile ? formFromSpecialist(profile) : emptySpecialistForm()))
  const [errors, setErrors] = useState<SpecialistFormErrors>({})
  const [formError, setFormError] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)
  const [offered, setOffered] = useState<OfferedService[] | null>(null)
  // Changing it reads the services again.
  const [servicesRead, setServicesRead] = useState(0)

  function change(update: Partial<SpecialistFormValues>) {
    setValues((current) => ({ ...current, ...update }))
  }

  function toggleSpecialty(id: string) {
    change({ specialtyIds: toggled(values.specialtyIds, id) })
    setErrors((current) => ({ ...current, specialtyIds: undefined }))
  }

  function toggleService(id: string) {
    change({ serviceIds: toggled(values.serviceIds, id) })
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const invalid = validateSpecialistForm(values)
    setFormError(null)
    setErrors(invalid)
    if (Object.keys(invalid).length > 0) return
    setSaving(true)
    try {
      const input = toSpecialistInput(values, profile?.contactEmail ?? null, offered)
      const saved = profile ? await updateSpecialist(profile.id, input) : await registerSpecialist(input)
      onSaved(saved)
    } catch (error) {
      const described = describeError(error)
      if (described.servicesOutdated) setServicesRead((current) => current + 1)
      if (described.field && described.field !== 'price') setErrors({ [described.field]: described.message })
      else setFormError(described.message)
      setSaving(false)
    }
  }

  return { values, errors, formError, saving, servicesRead, setOffered, change, toggleSpecialty, toggleService, submit }
}
