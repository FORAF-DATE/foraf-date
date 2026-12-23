import type { StaffAccount } from '../../types/staffAccount'
import { getRoleDetails } from '../../utils/roles'
import Button from './Button'
import StatusBadge from './StatusBadge'

interface StaffAccountTableProps {
  accounts: StaffAccount[]
  onToggle: (account: StaffAccount) => void
}

export default function StaffAccountTable({ accounts, onToggle }: StaffAccountTableProps) {
  return (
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
                <StatusBadge active={account.enabled} activeLabel="Activa" inactiveLabel="Desactivada" />
              </td>
              <td className="row-actions">
                <Button className="btn btn-small" onClick={() => onToggle(account)}
                  aria-label={`${account.enabled ? 'Desactivar' : 'Activar'} la cuenta de ${account.displayName}`}>
                  {account.enabled ? 'Desactivar' : 'Activar'}
                </Button>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
