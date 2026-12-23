import type { ScheduleBlock } from '../../types/schedule'
import { blockTypeLabel } from '../../utils/blockForm'
import { formatDateTime } from '../../utils/formatters'
import Button from './Button'
import StatusBadge from './StatusBadge'

interface BlockTableProps {
  blocks: ScheduleBlock[]
  readOnly: boolean
  onRelease: (block: ScheduleBlock) => void
}

export default function BlockTable({ blocks, readOnly, onRelease }: BlockTableProps) {
  return (
    <div className="table-wrap">
      <table className="data-table">
        <caption className="visually-hidden">Bloqueos</caption>
        <thead>
          <tr>
            <th scope="col">Tipo</th>
            <th scope="col">Desde</th>
            <th scope="col" className="col-narrowest">Hasta</th>
            <th scope="col" className="col-wide">Motivo</th>
            <th scope="col">Estado</th>
            <th scope="col"><span className="visually-hidden">Acciones</span></th>
          </tr>
        </thead>
        <tbody>
          {blocks.map((block) => (
            <tr key={block.id}>
              <td>
                {blockTypeLabel(block.blockType)}
                {block.reason && <span className="cell-sub cell-narrow" data-text={block.reason} />}
              </td>
              <td>
                {formatDateTime(block.startAt)}
                <span className="cell-sub cell-narrowest" data-text={`hasta ${formatDateTime(block.endAt)}`} />
              </td>
              <td className="col-narrowest">{formatDateTime(block.endAt)}</td>
              <td className="col-wide">{block.reason ?? '—'}</td>
              <td>
                <StatusBadge active={block.status === 'ACTIVE'} inactiveLabel="Liberado" />
              </td>
              <td className="row-actions">
                {block.status === 'ACTIVE' && !readOnly && (
                  <Button className="btn btn-small" onClick={() => onRelease(block)}
                    aria-label={`Liberar bloqueo del ${formatDateTime(block.startAt)}`}>Liberar</Button>
                )}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
