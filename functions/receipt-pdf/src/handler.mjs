import { GetObjectCommand, PutObjectCommand, S3Client } from '@aws-sdk/client-s3'
import { render } from './pdf.mjs'

/** The keys of the documents an S3 event message announces. S3 encodes them as in a URL. */
export function documents(body) {
  return (JSON.parse(body).Records ?? [])
    .map(({ s3 }) => ({ bucket: s3.bucket.name, key: decodeURIComponent(s3.object.key.replaceAll('+', ' ')) }))
    .filter(({ key }) => key.endsWith('.json'))
}

/** Draws the PDF next to its document. Doing it again overwrites the same file. */
export async function draw(s3, bucket, key, baseUrl) {
  const found = await s3.send(new GetObjectCommand({ Bucket: bucket, Key: key }))
  const receipt = JSON.parse(await found.Body.transformToString())
  await s3.send(new PutObjectCommand({
    Bucket: bucket,
    Key: key.replace(/\.json$/, '.pdf'),
    Body: await render(receipt, baseUrl),
    ContentType: 'application/pdf',
  }))
}

/** A thrown error leaves the message in the queue, so it is tried again. */
export function createHandler(s3, baseUrl) {
  return async (event) => {
    if (!baseUrl) throw new Error('RECEIPT_VERIFY_BASE_URL is not set')
    for (const message of event.Records) {
      for (const { bucket, key } of documents(message.body)) {
        await draw(s3, bucket, key, baseUrl)
      }
    }
  }
}

export const handler = createHandler(new S3Client(), process.env.RECEIPT_VERIFY_BASE_URL)
