import '@testing-library/jest-dom/vitest'
import { cleanup, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { useState } from 'react'
import { afterEach, describe, expect, it } from 'vitest'
import Modal from '../src/components/ui/Modal'

function Screen({ busy = false }: { busy?: boolean }) {
  const [open, setOpen] = useState(false)
  return (
    <>
      <button type="button" onClick={() => setOpen(true)}>Abrir</button>
      {open && (
        <Modal id="title" eyebrow="PRUEBA" title="Diálogo" busy={busy} onClose={() => setOpen(false)}>
          <input aria-label="Primero" />
          <button type="button">Último</button>
        </Modal>
      )}
    </>
  )
}

async function openDialog(busy = false) {
  const user = userEvent.setup({ delay: null })
  render(<Screen busy={busy} />)
  await user.click(screen.getByRole('button', { name: 'Abrir' }))
  return user
}

describe('Teclado y foco del diálogo', () => {
  afterEach(cleanup)

  it('lleva el foco al primer campo y lo devuelve a quien lo abrió', async () => {
    const user = await openDialog()
    expect(screen.getByLabelText('Primero')).toHaveFocus()

    await user.keyboard('{Escape}')

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Abrir' })).toHaveFocus()
  })

  it('mantiene el foco dentro al recorrerlo con Tab', async () => {
    const user = await openDialog()
    const first = screen.getByRole('button', { name: 'Cerrar formulario' })
    const last = screen.getByRole('button', { name: 'Último' })

    last.focus()
    await user.tab()
    expect(first).toHaveFocus()

    await user.tab({ shift: true })
    expect(last).toHaveFocus()
  })

  it('cierra con Escape aunque el foco haya salido del diálogo', async () => {
    const user = await openDialog()
    screen.getByLabelText('Primero').blur()

    await user.keyboard('{Escape}')

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })

  it('no se cierra con Escape mientras está ocupado', async () => {
    const user = await openDialog(true)

    await user.keyboard('{Escape}')

    expect(screen.getByRole('dialog')).toBeInTheDocument()
  })
})
