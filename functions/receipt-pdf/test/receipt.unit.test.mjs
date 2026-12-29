import assert from 'node:assert/strict'
import { test } from 'node:test'
import { createHandler, documents } from '../src/handler.mjs'
import { content, render, verificationUrl } from '../src/pdf.mjs'
import { receipt } from './sample.mjs'

const message = (...keys) =>
  JSON.stringify({ Records: keys.map((key) => ({ s3: { bucket: { name: 'b' }, object: { key } } })) })

test('only documents are drawn, with their key decoded', () => {
  assert.deepEqual(documents(message('receipts%2Fa.json', 'receipts/a.pdf')), [{ bucket: 'b', key: 'receipts/a.json' }])
  assert.deepEqual(documents(JSON.stringify({ Event: 's3:TestEvent' })), [])
})

test('the receipt says what was paid, in clinic time', () => {
  const { title, rows } = content(receipt)
  const text = Object.fromEntries(rows)

  assert.equal(title, 'Comprobante de pago')
  assert.equal(content({ ...receipt, type: 'REFUND' }).title, 'Comprobante de devolución')
  assert.equal(text.Monto, '15.00 USD')
  assert.equal(text.Método, 'Efectivo en recepción')
  assert.match(text.Cita, /10:00/)
})

test('draws a PDF whose QR opens the verification page', async () => {
  assert.equal(verificationUrl('https://web.example/', 'abc'), 'https://web.example/verify/abc')
  const pdf = await render(receipt, 'https://web.example')
  assert.equal(pdf.subarray(0, 4).toString(), '%PDF')
})

test('a failure is thrown, so the message stays in the queue', async () => {
  const broken = { send: async () => { throw new Error('S3 is down') } }
  const event = { Records: [{ body: message('receipts/a.json') }] }

  await assert.rejects(createHandler(broken, 'https://web.example')(event), /S3 is down/)
  await assert.rejects(createHandler(broken, undefined)(event), /RECEIPT_VERIFY_BASE_URL/)
})
