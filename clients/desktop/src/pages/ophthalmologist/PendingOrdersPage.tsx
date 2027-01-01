import { Loading } from '../../components/ui/Feedback'
import LoadError from '../../components/ui/LoadError'
import OrderCard from './OrderCard'
import PageHeader from '../../components/ui/PageHeader'
import { useLiveOrders } from '../../hooks/useLiveOrders'
import { useRemoteData } from '../../hooks/useRemoteData'
import { readPendingOrders } from '../../services/orderService'

export default function PendingOrdersPage() {
  const { version, refresh } = useLiveOrders()
  const pending = useRemoteData(readPendingOrders, 'pending', version)

  function content() {
    if (pending.state.status === 'loading') return <Loading />
    if (pending.state.status === 'error') {
      return <LoadError message="No se pudieron cargar las órdenes." onRetry={pending.reload} />
    }
    if (pending.state.data.length === 0) return <p className="field-hint">No hay resultados por revisar.</p>
    return pending.state.data.map((order) => <OrderCard key={order.id} order={order} onChanged={refresh} />)
  }

  return (
    <section className="content-card">
      <PageHeader title="Órdenes por revisar" subtitle="Resultados que enviaron sus pacientes." />
      {content()}
    </section>
  )
}
