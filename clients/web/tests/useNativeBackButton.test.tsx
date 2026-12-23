import '@testing-library/jest-dom/vitest'
import { act, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter, useLocation, useNavigate } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { useNativeBackButton } from '../src/hooks/useNativeBackButton'

function BackButtonListener() {
  useNativeBackButton()
  return null
}

const mocks = vi.hoisted(() => ({
  addListener: vi.fn(),
  exitApp: vi.fn(),
  remove: vi.fn(),
  handlers: [] as Array<(event: { canGoBack: boolean }) => void>,
}))

vi.mock('@capacitor/core', () => ({
  Capacitor: { isNativePlatform: () => true },
}))

vi.mock('@capacitor/app', () => ({
  App: {
    addListener: mocks.addListener.mockImplementation((_event: string, handler: (event: { canGoBack: boolean }) => void) => {
      mocks.handlers.push(handler)
      return Promise.resolve({ remove: mocks.remove })
    }),
    exitApp: mocks.exitApp,
  },
}))

function LocationProbe() {
  const location = useLocation()
  return <div data-testid="path">{location.pathname}</div>
}

function NavigationControls() {
  const navigate = useNavigate()
  return (
    <>
      <button type="button" onClick={() => navigate('/registro')}>
        Push
      </button>
      <button type="button" onClick={() => navigate('/bienvenida', { replace: true })}>
        Replace
      </button>
      <LocationProbe />
    </>
  )
}

describe('NativeBackButton', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    mocks.handlers.length = 0
  })

  afterEach(() => {
    vi.clearAllMocks()
  })

  it('exits the app when there is no previous screen', async () => {
    render(
      <MemoryRouter>
        <BackButtonListener />
      </MemoryRouter>,
    )
    await waitFor(() => expect(mocks.handlers).toHaveLength(1))

    act(() => mocks.handlers[0]({ canGoBack: false }))

    expect(mocks.exitApp).toHaveBeenCalledOnce()
  })

  it('goes back when the web view has history', async () => {
    render(
      <MemoryRouter initialEntries={['/registro', '/iniciar-sesion']}>
        <BackButtonListener />
        <LocationProbe />
      </MemoryRouter>,
    )
    await waitFor(() => expect(mocks.handlers).toHaveLength(1))

    act(() => mocks.handlers[0]({ canGoBack: true }))

    expect(screen.getByTestId('path')).toHaveTextContent('/registro')
    expect(mocks.exitApp).not.toHaveBeenCalled()
  })

  it('goes back after a router push when the web view has no history', async () => {
    render(
      <MemoryRouter initialEntries={['/iniciar-sesion']}>
        <BackButtonListener />
        <NavigationControls />
      </MemoryRouter>,
    )
    await waitFor(() => expect(mocks.handlers).toHaveLength(1))

    fireEvent.click(screen.getByRole('button', { name: 'Push' }))
    expect(screen.getByTestId('path')).toHaveTextContent('/registro')

    act(() => mocks.handlers[0]({ canGoBack: false }))

    expect(screen.getByTestId('path')).toHaveTextContent('/iniciar-sesion')
    expect(mocks.exitApp).not.toHaveBeenCalled()
  })

  it('exits after a replace navigation', async () => {
    render(
      <MemoryRouter initialEntries={['/iniciar-sesion']}>
        <BackButtonListener />
        <NavigationControls />
      </MemoryRouter>,
    )
    await waitFor(() => expect(mocks.handlers).toHaveLength(1))

    fireEvent.click(screen.getByRole('button', { name: 'Replace' }))
    expect(screen.getByTestId('path')).toHaveTextContent('/bienvenida')

    act(() => mocks.handlers[0]({ canGoBack: false }))

    expect(mocks.exitApp).toHaveBeenCalledOnce()
  })
})
