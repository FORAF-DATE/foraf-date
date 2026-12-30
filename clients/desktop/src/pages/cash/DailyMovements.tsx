import { Loading } from '../../components/ui/Feedback'
import LoadError from '../../components/ui/LoadError'
import { useRemoteData } from '../../hooks/useRemoteData'
import { dailyClosing, listMovements } from '../../services/paymentService'
import type { Totals } from '../../types/payment'
import { formatTime } from '../../utils/clinicTime'

const TYPE = { CHARGE: 'Cobro', REFUND: 'Reembolso' }
const METHOD = { COUNTER: 'En la clínica', ONLINE: 'En línea' }

/** The movements of a day and its totals; `version` changes when a movement was just added. */
export default function DailyMovements({ date, version }: { date: string; version: number }) {
  const day = useRemoteData(
    async () => ({ movements: await listMovements(date), closing: await dailyClosing(date) }), date, version)

  if (day.state.status === 'loading') return <Loading />
  if (day.state.status === 'error') return <LoadError message={day.state.message} onRetry={day.reload} />
  const { movements, closing } = day.state.data
  const totals: [string, Totals][] = [['Efectivo', closing.cash], ['En línea', closing.online], ['Total', closing.total]]

  return (
    <>
      <div className="table-wrap">
        <table className="data-table">
          <caption className="visually-hidden">Totales del día</caption>
          <thead>
            <tr><th>Totales</th><th className="num">Cobrado</th><th className="num">Devuelto</th><th className="num">Saldo</th></tr>
          </thead>
          <tbody>
            {totals.map(([label, value]) => (
              <tr key={label}>
                <td>{label}</td>
                <td className="num">{value.collected}</td>
                <td className="num">{value.refunded}</td>
                <td className="num">{value.balance}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {movements.length === 0 ? <p className="field-hint">No hay movimientos en esta fecha.</p> : (
        <div className="table-wrap">
          <table className="data-table">
            <caption className="visually-hidden">Movimientos del día</caption>
            <thead>
              <tr><th>Hora</th><th>Paciente</th><th>Movimiento</th><th>Dónde</th><th className="num">Monto</th></tr>
            </thead>
            <tbody>
              {movements.map((movement) => (
                <tr key={`${movement.paymentId}-${movement.type}`}>
                  <td>{formatTime(movement.createdAt)}</td>
                  <td>{movement.patientName ?? 'Sin nombre'}</td>
                  <td>{TYPE[movement.type]}</td>
                  <td>{METHOD[movement.method]}</td>
                  <td className="num">{movement.amount} {movement.currency}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </>
  )
}
