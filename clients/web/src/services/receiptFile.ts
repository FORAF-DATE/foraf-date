import { Capacitor } from '@capacitor/core'
import { Directory, Filesystem } from '@capacitor/filesystem'
import { Share } from '@capacitor/share'
import { apiRequest } from './apiClient'
import { nativeFile } from './sessionRequest'
import { BookingError } from '../utils/bookingError'

/** The browser downloads the file; Android asks what to do with it (open, save or send). */
export async function saveReceiptFile(url: string, name: string): Promise<void> {
  if (Capacitor.isNativePlatform()) {
    const file = await nativeFile(url).catch(() => {
      throw new BookingError(0)
    })
    if (file.status !== 200) throw new BookingError(file.status)
    const { uri } = await Filesystem.writeFile({ path: name, data: file.base64, directory: Directory.Cache })
    // Closing the Android sheet is not a failure.
    await Share.share({ files: [uri] }).catch(() => undefined)
    return
  }
  const response = await apiRequest(url).catch(() => {
    throw new BookingError(0)
  })
  if (response.status !== 200) throw new BookingError(response.status)
  const link = document.createElement('a')
  link.href = URL.createObjectURL(await response.blob())
  link.download = name
  link.click()
  URL.revokeObjectURL(link.href)
}
