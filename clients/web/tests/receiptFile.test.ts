import { beforeEach, expect, it, vi } from 'vitest'
import { Capacitor } from '@capacitor/core'
import { Filesystem } from '@capacitor/filesystem'
import { Share } from '@capacitor/share'
import { saveReceiptFile } from '../src/services/receiptFile'
import { nativeFile } from '../src/services/sessionRequest'

vi.mock('@capacitor/core', () => ({ Capacitor: { isNativePlatform: vi.fn() } }))
vi.mock('@capacitor/filesystem', () => ({ Directory: { Cache: 'CACHE' }, Filesystem: { writeFile: vi.fn() } }))
vi.mock('@capacitor/share', () => ({ Share: { share: vi.fn() } }))
vi.mock('../src/services/sessionRequest')

beforeEach(() => {
  vi.clearAllMocks()
  vi.mocked(Capacitor.isNativePlatform).mockReturnValue(true)
  vi.mocked(Filesystem.writeFile).mockResolvedValue({ uri: 'file:///cache/PAY-1.pdf' })
  vi.mocked(Share.share).mockRejectedValue(new Error('Share canceled'))
})

it('saves the file on Android and offers it, even if the sheet is then closed', async () => {
  vi.mocked(nativeFile).mockResolvedValue({ status: 200, base64: 'JVBERg==' })

  await saveReceiptFile('/api/v1/payments/p1/receipt.pdf', 'PAY-1.pdf')

  expect(Filesystem.writeFile).toHaveBeenCalledWith({ path: 'PAY-1.pdf', data: 'JVBERg==', directory: 'CACHE' })
  expect(Share.share).toHaveBeenCalledWith({ files: ['file:///cache/PAY-1.pdf'] })
})

it('does not save an answer that is not the file', async () => {
  vi.mocked(nativeFile).mockResolvedValue({ status: 202, base64: '' })

  await expect(saveReceiptFile('/x', 'PAY-1.pdf')).rejects.toMatchObject({ status: 202 })
  expect(Filesystem.writeFile).not.toHaveBeenCalled()
})
