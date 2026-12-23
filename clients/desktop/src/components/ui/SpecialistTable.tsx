import type { Specialist } from '../../types/specialist'
import { describeServices, describeSpecialties } from '../../utils/specialistForm'
import Button from './Button'
import StatusBadge from './StatusBadge'

interface SpecialistTableProps {
  specialists: Specialist[]
  onToggleStatus: (specialist: Specialist) => void
}

export default function SpecialistTable({ specialists, onToggleStatus }: SpecialistTableProps) {
  return (
    <div className="table-wrap">
      <table className="data-table">
        <caption className="visually-hidden">Especialistas</caption>
        <thead>
          <tr>
            <th scope="col">Nombre</th>
            <th scope="col" className="col-wide">Licencia</th>
            <th scope="col" className="col-narrowest">Especialidades</th>
            <th scope="col" className="col-wide">Servicios</th>
            <th scope="col">Estado</th>
            <th scope="col"><span className="visually-hidden">Acciones</span></th>
          </tr>
        </thead>
        <tbody>
          {specialists.map((specialist) => (
            <tr key={specialist.id}>
              <td>
                {specialist.fullName}
                <span className="cell-sub cell-narrow" data-text={specialist.professionalLicenseNumber} />
                <span className="cell-sub cell-narrowest" data-text={describeSpecialties(specialist)} />
                <span className="cell-sub cell-narrowest" data-text={`Servicios: ${describeServices(specialist)}`} />
              </td>
              <td className="mono col-wide">{specialist.professionalLicenseNumber}</td>
              <td className="col-narrowest">
                {describeSpecialties(specialist)}
                <span className="cell-sub cell-narrow" data-text={`Servicios: ${describeServices(specialist)}`} />
              </td>
              <td className="col-wide">{describeServices(specialist)}</td>
              <td>
                <StatusBadge active={specialist.status === 'ACTIVE'} />
              </td>
              <td className="row-actions">
                <Button className="btn btn-small" onClick={() => onToggleStatus(specialist)}
                  aria-label={`${specialist.status === 'ACTIVE' ? 'Desactivar' : 'Activar'} ${specialist.fullName}`}>
                  {specialist.status === 'ACTIVE' ? 'Desactivar' : 'Activar'}
                </Button>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
