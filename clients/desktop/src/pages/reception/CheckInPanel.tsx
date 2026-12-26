import Button from '../../components/ui/Button'
import { FormError } from '../../components/ui/Feedback'
import TextField from '../../components/ui/TextField'
import { useQrCamera } from '../../hooks/useQrCamera'

interface CheckInPanelProps {
  name: string
  onName: (name: string) => void
  onCode: (code: string) => void
}

/** Finds the patient to check in by name, or reads their QR with the camera. */
export default function CheckInPanel({ name, onName, onCode }: CheckInPanelProps) {
  const camera = useQrCamera(onCode)

  return (
    <div className="check-in">
      <div className="check-in-code">
        <TextField id="patient-name" label="Buscar paciente por nombre" value={name}
          onChange={(event) => onName(event.target.value)} />
        <Button className="btn btn-secondary" onClick={camera.toggle}>
          {camera.on ? 'Apagar cámara' : 'Escanear con cámara'}
        </Button>
      </div>
      <FormError message={camera.error} />
      {camera.on && <video ref={camera.videoRef} className="check-in-video" muted playsInline />}
    </div>
  )
}
