import { S3Client } from '@aws-sdk/client-s3'
import { SQSClient } from '@aws-sdk/client-sqs'
import { createHandler, draw } from './src/handler.mjs'
import { connect, poll, undrawn } from './src/queue.mjs'

const endpoint = process.env.RECEIPT_AWS_ENDPOINT ?? 'http://localhost:5000'
const bucket = process.env.PAY_S3_BUCKET ?? 'foraf-receipts'
const baseUrl = process.env.RECEIPT_VERIFY_BASE_URL ?? 'http://localhost:5173'
const s3 = new S3Client({ endpoint, forcePathStyle: true })
const sqs = new SQSClient({ endpoint })

const queueUrl = await connect(s3, sqs, { bucket, queue: 'receipt-pdf', visibilitySeconds: 30 })
for (const key of await undrawn(s3, bucket)) {
  await draw(s3, bucket, key, baseUrl).catch((error) => console.warn('Could not draw', key, error.message))
}
console.log('Waiting for receipts')
const handler = createHandler(s3, baseUrl)
for (;;) {
  await poll(sqs, queueUrl, handler, 10).catch((error) => console.warn('The queue is not available:', error.message))
}
