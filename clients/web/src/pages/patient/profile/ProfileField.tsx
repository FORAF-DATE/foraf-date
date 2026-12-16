import type { ChangeEvent, FocusEvent } from 'react'
import { emailProviders, type ProfileFieldDefinition } from './profileForm'
import { toBirthDate } from '../../../utils/birthDate'

interface ProfileFieldProps {
  field: ProfileFieldDefinition
  value: string
  error?: string
  required: boolean
  saving: boolean
  emailProvider: string
  onChange: (value: string) => void
  onPickDate: (isoDate: string) => void
  onEmailBlur: (event: FocusEvent<HTMLInputElement>) => void
  onProviderChange: (provider: string) => void
}

export default function ProfileField(props: ProfileFieldProps) {
  const { field, value, error, required, saving, emailProvider } = props
  const isEmail = field.name === 'contactEmail'
  const isDate = field.name === 'birthDate'
  const id = `profile-${field.name}`
  return (
    <div className="field">
      <label htmlFor={id}>{field.label}{required ? ' *' : ''}</label>
      <div className={isEmail ? 'profile-email-input' : isDate ? 'profile-date-input' : undefined}>
        <input
          id={id} name={field.name} value={value} inputMode={field.inputMode}
          required={required} readOnly={saving} aria-invalid={Boolean(error)}
          aria-describedby={error ? `${id}-error` : undefined}
          placeholder={isEmail ? 'Ej. javier2' : 'placeholder' in field ? field.placeholder : undefined}
          autoCapitalize={isEmail ? 'none' : undefined}
          spellCheck={isEmail ? false : undefined}
          onBlur={isEmail ? props.onEmailBlur : undefined}
          onChange={(event: ChangeEvent<HTMLInputElement>) => props.onChange(event.target.value)}
        />
        {isDate && (
          <span className="profile-date-picker">
            <svg viewBox="0 0 24 24" aria-hidden="true">
              <path d="M7 3v3M17 3v3M4 9h16M5 5h14a1 1 0 0 1 1 1v13a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1z" />
            </svg>
            <input type="date" aria-label="Abrir calendario" disabled={saving}
              value={toBirthDate(value)} max={new Date().toLocaleDateString('en-CA')}
              onClick={(event) => event.currentTarget.showPicker?.()}
              onChange={(event) => props.onPickDate(event.target.value)}
            />
          </span>
        )}
        {isEmail && (
          <select aria-label="Dominio del correo" value={emailProvider} disabled={saving}
            onChange={(event) => props.onProviderChange(event.target.value)}
          >
            {emailProviders.map((domain) => <option key={domain}>{domain}</option>)}
          </select>
        )}
      </div>
      {error && <span className="field-error" id={`${id}-error`}>{error}</span>}
    </div>
  )
}
