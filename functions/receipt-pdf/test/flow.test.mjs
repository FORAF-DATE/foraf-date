import { GetObjectCommand, PutObjectCommand, S3Client } from '@aws-sdk/client-s3'
import { SQSClient } from '@aws-sdk/client-sqs'
import assert from 'node:assert/strict'
import { after, before, test } from 'node:test'
import { GenericContainer } from 'testcontainers'
import { createHandler } from '../src/handler.mjs'
import { connect, poll, undrawn } from '../src/queue.mjs'
import { receipt } from './sample.mjs'

// The same image Compose and the MS-Payments tests use.
const MOTO = 'motoserver/moto@sha256:9d6a02f85c40484818cece7a5f54cb27ca4a5eabcfe395c8da1462dcd4997219'
let moto, s3, sqs

before(async () => {
  moto = await new GenericContainer(MOTO).withExposedPorts(5000).start()
  const options = {
    endpoint: `http://${moto.getHost()}:${moto.getMappedPort(5000)}`,
    region: 'us-east-1',
    credentials: { accessKeyId: 'test', secretAccessKey: 'test' },
  }
  s3 = new S3Client({ ...options, forcePathStyle: true })
  sqs = new SQSClient(options)
})

after(() => moto?.stop())

test('a saved document becomes a PDF, also after a failed attempt', async () => {
  const bucket = 'foraf-receipts'
  const queueUrl = await connect(s3, sqs, { bucket, queue: 'receipt-pdf', visibilitySeconds: 1 })
  await s3.send(new PutObjectCommand({ Bucket: bucket, Key: 'receipts/a.json', Body: JSON.stringify(receipt) }))

  await poll(sqs, queueUrl, createHandler(s3, undefined), 5)
  assert.deepEqual(await undrawn(s3, bucket), ['receipts/a.json'])
  await poll(sqs, queueUrl, createHandler(s3, 'http://localhost:5173'), 10)

  const pdf = await s3.send(new GetObjectCommand({ Bucket: bucket, Key: 'receipts/a.pdf' }))
  assert.equal((await pdf.Body.transformToString()).slice(0, 4), '%PDF')
  assert.deepEqual(await undrawn(s3, bucket), [])
})
