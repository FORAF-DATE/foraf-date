import PDFDocument from 'pdfkit'
import QRCode from 'qrcode'

const METHODS = { ONLINE: 'En línea', COUNTER: 'Efectivo en recepción' }

const when = (instant) =>
  new Intl.DateTimeFormat('es-EC', { dateStyle: 'long', timeStyle: 'short', timeZone: 'America/Guayaquil' })
    .format(new Date(instant))

/** What the PDF says, in the order it says it. */
export function content(receipt) {
  const { appointment, payment } = receipt
  return {
    title: receipt.type === 'REFUND' ? 'Comprobante de devolución' : 'Comprobante de pago',
    rows: [
      ['Número', receipt.receiptNumber],
      ['Emitido', when(receipt.issuedAt)],
      ['Servicio', appointment.service],
      ['Especialista', appointment.specialist],
      ['Cita', when(appointment.startAt)],
      ['Monto', `${payment.amount} ${payment.currency}`],
      ['Método', METHODS[payment.method] ?? payment.method],
      ['Código de verificación', receipt.verificationCode],
    ],
  }
}

export const verificationUrl = (baseUrl, code) => `${baseUrl.replace(/\/+$/, '')}/verify/${code}`

export async function render(receipt, baseUrl) {
  const qr = await QRCode.toBuffer(verificationUrl(baseUrl, receipt.verificationCode), { margin: 1, width: 300 })
  const pdf = new PDFDocument({ size: 'A5', margin: 40 })
  const chunks = []
  const done = new Promise((resolve, reject) => {
    pdf.on('data', (chunk) => chunks.push(chunk))
    pdf.on('end', () => resolve(Buffer.concat(chunks)))
    pdf.on('error', reject)
  })

  const { title, rows } = content(receipt)
  pdf.font('Helvetica-Bold').fontSize(16).text('FORAF', { align: 'center' }).fontSize(13).text(title, { align: 'center' })
  pdf.moveDown()
  for (const [label, value] of rows) {
    pdf.font('Helvetica-Bold').fontSize(9).text(label).font('Helvetica').fontSize(11).text(value).moveDown(0.3)
  }
  pdf.image(qr, (pdf.page.width - 110) / 2, pdf.y + 6, { width: 110 })
  pdf.y += 122
  pdf.fontSize(9).text('Comprobante de prueba: no se movió dinero real.', pdf.page.margins.left, pdf.y, {
    align: 'center',
  })
  pdf.end()
  return done
}
