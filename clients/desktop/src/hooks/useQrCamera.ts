import { useEffect, useRef, useState } from 'react'
import jsQR from 'jsqr'

const SCAN_EVERY_MS = 300

/** Reads QR codes with the computer camera while it is on; it turns off after the first one. */
export function useQrCamera(onCode: (code: string) => void) {
  const videoRef = useRef<HTMLVideoElement>(null)
  const [on, setOn] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const onCodeRef = useRef(onCode)
  onCodeRef.current = onCode

  useEffect(() => {
    if (!on) return undefined
    let stopped = false
    let stream: MediaStream | undefined
    let timer: number | undefined
    const canvas = document.createElement('canvas')

    function scan() {
      const video = videoRef.current
      const context = canvas.getContext('2d', { willReadFrequently: true })
      if (!video || !context || video.videoWidth === 0) return
      canvas.width = video.videoWidth
      canvas.height = video.videoHeight
      context.drawImage(video, 0, 0)
      const image = context.getImageData(0, 0, canvas.width, canvas.height)
      const found = jsQR(image.data, image.width, image.height)
      if (found?.data) {
        setOn(false)
        onCodeRef.current(found.data)
      }
    }

    async function start() {
      try {
        stream = await navigator.mediaDevices.getUserMedia({ video: true })
        if (stopped || !videoRef.current) {
          stream.getTracks().forEach((track) => track.stop())
          return
        }
        videoRef.current.srcObject = stream
        await videoRef.current.play()
        timer = window.setInterval(scan, SCAN_EVERY_MS)
      } catch {
        if (stopped) return
        setError('No pudimos usar la cámara. Escribe el código.')
        setOn(false)
      }
    }

    void start()
    return () => {
      stopped = true
      window.clearInterval(timer)
      stream?.getTracks().forEach((track) => track.stop())
    }
  }, [on])

  return { videoRef, on, error, toggle: () => { setError(null); setOn((value) => !value) } }
}
