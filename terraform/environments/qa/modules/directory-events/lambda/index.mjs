// Reads the directory security log that CloudWatch Logs delivers and tells MS-Auth about the events that end a
// staff member's access: 4725 (account disabled), 4726 (account deleted) and 4729 (member removed from a group).
// Any failure is thrown so that Lambda retries the invocation and, after the retries, keeps the notice in the
// undelivered queue. MS-Auth treats every notice as idempotent.
import { gunzipSync } from 'node:zlib'

const EVENTS = {
  4725: { event: 'ACCOUNT_DISABLED', account: 'TargetUserName' },
  4726: { event: 'ACCOUNT_DELETED', account: 'TargetUserName' },
  4729: { event: 'GROUP_MEMBER_REMOVED', group: 'TargetUserName', memberDn: 'MemberName' },
}

const ENTITIES = { '&amp;': '&', '&lt;': '<', '&gt;': '>', '&quot;': '"', '&apos;': "'" }

const decode = (text) => text.replace(/&(amp|lt|gt|quot|apos);/g, (entity) => ENTITIES[entity])

/**
 * The notice for one security log message, or null when the message is not one that matters. The time the directory
 * logged the event travels with it, so MS-Auth only closes the sessions opened before it.
 */
export function toNotice(message, timestamp) {
  const id = /<EventID>(\d+)<\/EventID>/.exec(message)?.[1]
  const mapping = EVENTS[id]
  if (!mapping) return null
  const data = {}
  for (const [, name, value] of message.matchAll(/<Data Name=['"](\w+)['"]>([^<]*)<\/Data>/g)) {
    data[name] = decode(value)
  }
  const notice = { event: mapping.event }
  if (Number.isFinite(timestamp)) notice.occurredAt = new Date(timestamp).toISOString()
  if (mapping.account) notice.account = data[mapping.account]
  if (mapping.group) notice.group = data[mapping.group]
  if (mapping.memberDn) notice.memberDn = data[mapping.memberDn]
  // Computer accounts end with a dollar sign and are never staff.
  if (notice.account?.endsWith('$')) return null
  if (!(notice.account || notice.memberDn)) return null
  return notice
}

/** The notices carried by a CloudWatch Logs subscription payload. */
export function noticesIn(payload) {
  const batch = JSON.parse(gunzipSync(Buffer.from(payload.awslogs.data, 'base64')).toString('utf8'))
  if (batch.messageType !== 'DATA_MESSAGE') return []
  return batch.logEvents.map((entry) => toNotice(entry.message, entry.timestamp)).filter(Boolean)
}

async function readSecret(secretId) {
  const { SecretsManagerClient, GetSecretValueCommand } = await import('@aws-sdk/client-secrets-manager')
  const result = await new SecretsManagerClient({}).send(new GetSecretValueCommand({ SecretId: secretId }))
  return JSON.parse(result.SecretString).secret
}

async function send(url, secret, notice) {
  const response = await fetch(url, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', 'X-Internal-Secret': secret },
    body: JSON.stringify(notice),
    signal: AbortSignal.timeout(8000),
  })
  if (!response.ok) throw new Error(`MS-Auth answered ${response.status}`)
}

export async function handle(payload, { url, readSecret: read, send: post }) {
  const notices = noticesIn(payload)
  if (notices.length === 0) return { sent: 0 }
  const secret = await read()
  let failures = 0
  for (const notice of notices) {
    try {
      await post(url, secret, notice)
    } catch (error) {
      failures += 1
      console.error(`The ${notice.event} notice was not delivered: ${error.message}`)
    }
  }
  // Every notice was tried; a failure makes Lambda retry them all, which MS-Auth accepts.
  if (failures > 0) throw new Error(`${failures} of ${notices.length} notices were not delivered`)
  return { sent: notices.length }
}

export const handler = (payload) =>
  handle(payload, {
    url: process.env.NOTICE_URL,
    readSecret: () => readSecret(process.env.NOTICE_SECRET_ID),
    send,
  })
