import { CreateBucketCommand, PutBucketNotificationConfigurationCommand, paginateListObjectsV2 } from '@aws-sdk/client-s3'
import { CreateQueueCommand, DeleteMessageCommand, GetQueueAttributesCommand, ReceiveMessageCommand } from '@aws-sdk/client-sqs'

/*
 * What AWS does around the function, for a developer machine: the queue S3 writes to and the loop that feeds the
 * function from it. In AWS all of this is infrastructure.
 */

export async function connect(s3, sqs, { bucket, queue, visibilitySeconds }) {
  await s3.send(new CreateBucketCommand({ Bucket: bucket })).catch((error) => {
    if (error.name !== 'BucketAlreadyOwnedByYou') throw error
  })
  const { QueueUrl } = await sqs.send(new CreateQueueCommand({
    QueueName: queue,
    Attributes: { VisibilityTimeout: String(visibilitySeconds) },
  }))
  const { Attributes } = await sqs.send(new GetQueueAttributesCommand({ QueueUrl, AttributeNames: ['QueueArn'] }))
  await s3.send(new PutBucketNotificationConfigurationCommand({
    Bucket: bucket,
    NotificationConfiguration: {
      QueueConfigurations: [{
        QueueArn: Attributes.QueueArn,
        Events: ['s3:ObjectCreated:*'],
        Filter: { Key: { FilterRules: [{ Name: 'suffix', Value: '.json' }] } },
      }],
    },
  }))
  return QueueUrl
}

/** Documents saved before the queue existed, which nobody announced. */
export async function undrawn(s3, bucket) {
  const keys = []
  for await (const page of paginateListObjectsV2({ client: s3 }, { Bucket: bucket, Prefix: 'receipts/' })) {
    keys.push(...(page.Contents ?? []).map(({ Key }) => Key))
  }
  return keys.filter((key) => key.endsWith('.json') && !keys.includes(key.replace(/\.json$/, '.pdf')))
}

/** One message at a time; it is deleted only when the function succeeds. */
export async function poll(sqs, queueUrl, handler, waitSeconds) {
  const { Messages = [] } = await sqs.send(new ReceiveMessageCommand({
    QueueUrl: queueUrl, MaxNumberOfMessages: 1, WaitTimeSeconds: waitSeconds,
  }))
  for (const message of Messages) {
    try {
      await handler({ Records: [{ body: message.Body }] })
      await sqs.send(new DeleteMessageCommand({ QueueUrl: queueUrl, ReceiptHandle: message.ReceiptHandle }))
    } catch (error) {
      console.warn('A receipt could not be drawn yet:', error.message)
    }
  }
}
