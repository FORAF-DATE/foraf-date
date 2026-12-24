import '@testing-library/jest-dom/vitest'
import { cleanup, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { createElement, type ComponentProps } from 'react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type ProfileForm from '../src/components/ui/ProfileForm'
import ProfilePage from '../src/pages/profile/ProfilePage'

const renderedNames = vi.hoisted(() => [] as string[])

// Records what the form holds on every render, including the ones replaced before the test can look.
vi.mock('../src/components/ui/ProfileForm', async (importOriginal) => {
  const { default: Form } = await importOriginal<{ default: typeof ProfileForm }>()
  return {
    default: (props: ComponentProps<typeof ProfileForm>) => {
      renderedNames.push(props.form.draft.fullName)
      return createElement(Form, props)
    },
  }
})

const savedProfile = {
  fullName: 'Ana Vera',
  identificationNumber: '0100000017',
  birthDate: '1996-08-12',
  mobileNumber: '0991234567',
  contactEmail: null,
  address: null,
}

describe('Diálogo de edición del perfil', () => {
  afterEach(() => {
    cleanup()
    vi.unstubAllGlobals()
  })

  it('muestra los datos guardados desde el primer render', async () => {
    vi.stubGlobal('fetch', async () => ({ ok: true, status: 200, json: async () => savedProfile }) as Response)
    const user = userEvent.setup({ delay: null })
    render(
      <MemoryRouter>
        <ProfilePage />
      </MemoryRouter>,
    )

    await user.click(await screen.findByRole('button', { name: 'Editar mis datos' }))

    expect(renderedNames[0]).toBe('Ana Vera')
    expect(renderedNames).not.toContain('')
  })
})
