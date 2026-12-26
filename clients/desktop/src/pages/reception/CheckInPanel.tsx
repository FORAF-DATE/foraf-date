import { useState, type FormEvent } from 'react'
import Button from '../../components/ui/Button'
import { FormError } from '../../components/ui/Feedback'
import TextField from '../../components/ui/TextField'
import { useQrCamera } from '../../hooks/useQrCamera'

interface CheckInPanelProps {
  busy: boolean
  onCode: (code: string) => void
}

/** Check-in with the patient's QR, read by the camera or typed. */
export default function CheckInPanel({ busy, onCode }: CheckInPanelProps) {
  const [code, setCode] = useState('')
  const camera = useQrCamera(onCode)

  function submit(event: FormEvent) {
    event.preventDefault()
    onCode(code.trim())
    setCode('')
  }

  return (
    <div className="check-in">
      <form className="check-in-code" onSubmit={submit}>
        <TextField id="check-in-code" label="Código del paciente" value={code}
          onChange={(event) => setCode(event.target.value)} />
        <Button type="submit" className="btn btn-primary" disabled={busy || !code.trim()}>Registrar check-in</Button>
        <Button className="btn btn-secondary" onClick={camera.toggle}>
          {camera.on ? 'Apagar cámara' : 'Escanear con cámara'}
        </Button>
      </form>
      <FormError message={camera.error} />
      {camera.on && <video ref={camera.videoRef} className="check-in-video" muted playsInline />}
    </div>
  )
}
