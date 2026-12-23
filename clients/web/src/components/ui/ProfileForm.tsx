import type { FormEvent } from 'react'
import Button from './Button'
import FormError from './FormError'
import ProfileField from './ProfileField'
import { formFieldsFor, type Draft, type Field, type FieldErrors } from '../../utils/profileForm'

/** What the form needs to draw itself and report what the patient does. */
interface ProfileFormModel {
  draft: Draft
  errors: FieldErrors
  emailProvider: string
  saving: boolean
  saveError: string
  connectionFailed: boolean
  changeField: (field: Field, value: string) => void
  pickBirthDate: (isoDate: string) => void
  changeProvider: (provider: string) => void
  submit: (event: FormEvent<HTMLFormElement>) => void
}

interface ProfileFormProps {
  form: ProfileFormModel
  isEditing: boolean
  onCancel: () => void
}

export default function ProfileForm({ form, isEditing, onCancel }: ProfileFormProps) {
  return (
    <>
      <p className="profile-form-intro">
        {isEditing
          ? 'Puedes actualizar tu celular, correo y dirección. Los datos de identidad no se editan desde aquí.'
          : 'Ingresa tus datos personales. Los campos con * son obligatorios.'}
      </p>
      <form noValidate onSubmit={form.submit}>
        <div className="profile-field-grid">
          {formFieldsFor(isEditing).map((field) => (
            <ProfileField
              key={field.name}
              field={field}
              value={form.draft[field.name]}
              error={form.errors[field.name]}
              required={!isEditing && 'required' in field}
              saving={form.saving}
              emailProvider={form.emailProvider}
              onChange={(value) => form.changeField(field.name, value)}
              onPickDate={form.pickBirthDate}
              onProviderChange={form.changeProvider}
            />
          ))}
        </div>
        <FormError message={form.saveError || null} />
        <div className="profile-form-actions">
          <Button type="submit" disabled={form.saving}>
            {form.saving ? 'Guardando…' : form.connectionFailed ? 'Reintentar' : isEditing ? 'Guardar cambios' : 'Guardar mi perfil'}
          </Button>
          <Button className="secondary-button" disabled={form.saving} onClick={onCancel}>
            Cancelar
          </Button>
        </div>
      </form>
    </>
  )
}
