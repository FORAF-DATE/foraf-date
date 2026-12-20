import { useCallback, useEffect, useRef, useState, type FormEvent } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import ConfirmDialog from '../../components/ConfirmDialog'
import { useStaffSession } from '../../hooks/useStaffSession'
import { listStaffAccounts, setStaffAccountEnabled } from '../../services/staffAccountsApi'
import type { StaffAccount } from '../../types/staffAccount'
import { ADMINISTRATOR_ROLE } from '../../utils/navigation'
import { getRoleDetails } from '../../utils/roles'
import { describeStaffAccountError } from '../../utils/staffAccountErrors'

/** Administration enables and disables the accounts of the receptionist and the specialists in the directory. */
export default function StaffAccountsPage() {
  const session = useStaffSession()
  if (session.role !== ADMINISTRATOR_ROLE) {
    return (
      <section className="content-card content-card-narrow">
        <h1>Personal</h1>
        <p className="form-error" role="alert">No tienes acceso a esta sección. Solo está disponible para administración.</p>
        <Link className="btn btn-secondary" to="/panel">Volver al inicio</Link>
      </section>
    )
  }
  return <StaffAccounts />
}

function StaffAccounts() {
  const navigate = useNavigate()
  // The password lives only in this component: it is sent with each request and gone when the screen closes.
  const passwordRef = useRef<string | null>(null)
  const [accounts, setAccounts] = useState<StaffAccount[] | null>(null)
  const [password, setPassword] = useState('')
  const [unlockError, setUnlockError] = useState<string | null>(null)
  const [unlocking, setUnlocking] = useState(false)
  const [target, setTarget] = useState<StaffAccount | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [dialogError, setDialogError] = useState<string | null>(null)

  useEffect(() => () => { passwordRef.current = null }, [])

  const lock = useCallback((message: string | null) => {
    passwordRef.current = null
    setAccounts(null)
    setTarget(null)
    setPassword('')
    setUnlockError(message)
  }, [])

  async function handleUnlock(event: FormEvent) {
    event.preventDefault()
    if (password.trim() === '') {
      setUnlockError('Escribe tu contraseña.')
      return
    }
    setUnlocking(true)
    setUnlockError(null)
    try {
      const loaded = await listStaffAccounts(password)
      passwordRef.current = password
      setPassword('')
      setNotice(null)
      setAccounts(loaded)
    } catch (error) {
      const described = describeStaffAccountError(error)
      if (described.sessionExpired) navigate('/iniciar-sesion', { replace: true })
      setUnlockError(described.message)
    } finally {
      setUnlocking(false)
    }
  }

  async function handleConfirm() {
    if (target === null || passwordRef.current === null) return
    const enable = !target.enabled
    setBusy(true)
    setDialogError(null)
    try {
      const updated = await setStaffAccountEnabled(target.username, enable, passwordRef.current)
      setAccounts((current) => current && current.map((account) => (account.username === updated.username ? updated : account)))
      setTarget(null)
      setNotice(enable ? 'Cuenta activada correctamente.' : 'Cuenta desactivada. Su sesión se cerró.')
    } catch (error) {
      const described = describeStaffAccountError(error)
      if (described.sessionExpired) navigate('/iniciar-sesion', { replace: true })
      else if (described.wrongPassword) lock(described.message)
      else setDialogError(described.message)
    } finally {
      setBusy(false)
    }
  }

  function openDialog(account: StaffAccount) {
    setDialogError(null)
    setNotice(null)
    setTarget(account)
  }

  return (
    <section className="content-card">
      <div className="page-header">
        <div>
          <h1>Personal</h1>
          <p className="subtitle">Activa o desactiva el acceso de la recepcionista y de los oftalmólogos al sistema.</p>
        </div>
      </div>

      {accounts === null && (
        <form className="form-stack" onSubmit={(event) => void handleUnlock(event)} noValidate>
          <p className="field-hint">Escribe tu contraseña para ver y cambiar el estado de las cuentas. No se guarda.</p>
          <div className="field">
            <label htmlFor="admin-password">Tu contraseña</label>
            <input
              id="admin-password"
              type="password"
              autoComplete="current-password"
              value={password}
              onChange={(event) => setPassword(event.target.value)}
              disabled={unlocking}
            />
          </div>
          {unlockError && <p className="form-error" role="alert">{unlockError}</p>}
          <div>
            <button type="submit" className="btn btn-primary" disabled={unlocking}>
              {unlocking ? 'Verificando...' : 'Ver personal'}
            </button>
          </div>
        </form>
      )}

      {notice && <p className="notice-success" role="status">{notice}</p>}

      {accounts !== null && accounts.length === 0 && (
        <div className="empty-state">
          <p>No hay información para mostrar.</p>
        </div>
      )}

      {accounts !== null && accounts.length > 0 && (
        <div className="table-wrap">
          <table className="data-table">
            <caption className="visually-hidden">Personal</caption>
            <thead>
              <tr>
                <th scope="col">Nombre</th>
                <th scope="col">Usuario</th>
                <th scope="col">Rol</th>
                <th scope="col">Estado</th>
                <th scope="col"><span className="visually-hidden">Acciones</span></th>
              </tr>
            </thead>
            <tbody>
              {accounts.map((account) => (
                <tr key={account.username}>
                  <td>{account.displayName}</td>
                  <td className="mono">{account.username}</td>
                  <td>{getRoleDetails(account.role).roleDisplay}</td>
                  <td>
                    <span className={account.enabled ? 'badge badge-active' : 'badge badge-inactive'}>
                      {account.enabled ? 'Activa' : 'Desactivada'}
                    </span>
                  </td>
                  <td className="row-actions">
                    <button type="button" className="btn btn-small" onClick={() => openDialog(account)}
                      aria-label={`${account.enabled ? 'Desactivar' : 'Activar'} la cuenta de ${account.displayName}`}>
                      {account.enabled ? 'Desactivar' : 'Activar'}
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {target && (
        <ConfirmDialog
          title={target.enabled ? 'Confirmar desactivación' : 'Confirmar activación'}
          message={target.enabled
            ? `${target.displayName}: su sesión se cerrará y no podrá iniciar sesión hasta que la actives de nuevo.`
            : `${target.displayName}: podrá iniciar sesión de nuevo.`}
          confirmLabel={target.enabled ? 'Desactivar' : 'Activar'}
          busyLabel="Guardando..."
          busy={busy}
          error={dialogError}
          onConfirm={() => void handleConfirm()}
          onCancel={() => setTarget(null)}
        />
      )}
    </section>
  )
}
