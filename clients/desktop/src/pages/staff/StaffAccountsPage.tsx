import ConfirmDialog from '../../components/ui/ConfirmDialog'
import { NoData, SuccessNotice } from '../../components/ui/Feedback'
import PageHeader from '../../components/ui/PageHeader'
import StaffAccountTable from '../../components/ui/StaffAccountTable'
import UnlockForm from '../../components/ui/UnlockForm'
import { useStaffAccess } from '../../hooks/useStaffAccess'
import { useStaffStatusChange } from '../../hooks/useStaffStatusChange'

/** Administration enables and disables the accounts of the receptionist and the specialists in the directory. */
export default function StaffAccountsPage() {
  const access = useStaffAccess()
  const status = useStaffStatusChange(access)
  const { accounts } = access
  const { confirmation } = status

  return (
    <section className="content-card">
      <PageHeader title="Personal" subtitle="Activa o desactiva el acceso de la recepcionista y de los oftalmólogos al sistema." />

      {accounts === null && (
        <UnlockForm password={access.password} error={access.error} unlocking={access.unlocking}
          onChange={access.setPassword} onSubmit={(event) => void access.unlock(event, status.clearNotice)} />
      )}

      <SuccessNotice message={status.notice} />

      {accounts !== null && accounts.length === 0 && <NoData />}

      {accounts !== null && accounts.length > 0 && <StaffAccountTable accounts={accounts} onToggle={status.ask} />}

      {confirmation.target && (
        <ConfirmDialog
          title={confirmation.target.enabled ? 'Confirmar desactivación' : 'Confirmar activación'}
          message={confirmation.target.enabled
            ? `${confirmation.target.displayName}: su sesión se cerrará y no podrá iniciar sesión hasta que la actives de nuevo.${
              confirmation.target.role === 'OPHTHALMOLOGIST'
                ? ' También dejará de recibir reservas: sus citas deberán reprogramarse y las de servicios que nadie más atienda se cancelarán, devolviendo lo pagado.'
                : ''}`
            : `${confirmation.target.displayName}: podrá iniciar sesión de nuevo.${
              confirmation.target.role === 'OPHTHALMOLOGIST' ? ' También volverá a aparecer al agendar.' : ''}`}
          confirmLabel={confirmation.target.enabled ? 'Desactivar' : 'Activar'}
          busy={confirmation.busy}
          error={confirmation.error}
          onConfirm={() => void status.confirm()}
          onCancel={confirmation.close}
        />
      )}
    </section>
  )
}
