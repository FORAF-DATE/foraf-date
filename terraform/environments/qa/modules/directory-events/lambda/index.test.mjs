import assert from 'node:assert/strict'
import { gzipSync } from 'node:zlib'
import test from 'node:test'
import { handle, noticesIn, toNotice } from './index.mjs'

const EVENT_TIME = 1797821855686
const EVENT_ISO = new Date(EVENT_TIME).toISOString()

const event = (id, data) =>
  `<Event xmlns='http://schemas.microsoft.com/win/2004/08/events/event'><System><EventID>${id}</EventID></System>` +
  `<EventData>${Object.entries(data).map(([name, value]) => `<Data Name='${name}'>${value}</Data>`).join('')}</EventData></Event>`

const payload = (...messages) => ({
  awslogs: {
    data: gzipSync(JSON.stringify({
      messageType: 'DATA_MESSAGE',
      logEvents: messages.map((message, index) => ({ id: String(index), timestamp: EVENT_TIME, message })),
    })).toString('base64'),
  },
})

test('a disabled or deleted account becomes a notice for that account', () => {
  assert.deepEqual(toNotice(event(4725, { TargetUserName: 'ana.receptionist' }), EVENT_TIME),
    { event: 'ACCOUNT_DISABLED', account: 'ana.receptionist', occurredAt: EVENT_ISO })
  assert.deepEqual(toNotice(event(4726, { TargetUserName: 'bea.specialist' }), EVENT_TIME),
    { event: 'ACCOUNT_DELETED', account: 'bea.specialist', occurredAt: EVENT_ISO })
  assert.deepEqual(toNotice(event(4725, { TargetUserName: 'cai' })), { event: 'ACCOUNT_DISABLED', account: 'cai' })
})

test('a member removed from a group carries the group and the member', () => {
  assert.deepEqual(
    toNotice(event(4729, { TargetUserName: 'FORAF-Receptionists', MemberName: 'CN=Ana &amp; Co,OU=Users,DC=foraf,DC=local' }), EVENT_TIME),
    { event: 'GROUP_MEMBER_REMOVED', group: 'FORAF-Receptionists', memberDn: 'CN=Ana & Co,OU=Users,DC=foraf,DC=local', occurredAt: EVENT_ISO })
})

test('other events, computer accounts and empty targets are ignored', () => {
  assert.equal(toNotice(event(4722, { TargetUserName: 'ana' })), null)
  assert.equal(toNotice(event(4725, { TargetUserName: 'SERVER01$' })), null)
  assert.equal(toNotice(event(4725, {})), null)
  assert.equal(toNotice('not an event'), null)
})

test('a subscription batch keeps only the notices that matter', () => {
  const notices = noticesIn(payload(event(4624, { TargetUserName: 'x' }), event(4725, { TargetUserName: 'ana' })))
  assert.deepEqual(notices, [{ event: 'ACCOUNT_DISABLED', account: 'ana', occurredAt: EVENT_ISO }])
})

test('every notice is sent with the secret and a failure makes the invocation fail', async () => {
  const sent = []
  const deps = (fail) => ({
    url: 'http://internal/notices',
    readSecret: async () => 'shared',
    send: async (url, secret, notice) => {
      sent.push([url, secret, notice.account])
      if (fail && notice.account === 'bea') throw new Error('MS-Auth answered 503')
    },
  })
  const batch = payload(event(4725, { TargetUserName: 'ana' }), event(4726, { TargetUserName: 'bea' }))

  assert.deepEqual(await handle(batch, deps(false)), { sent: 2 })
  assert.deepEqual(sent.slice(0, 2), [['http://internal/notices', 'shared', 'ana'], ['http://internal/notices', 'shared', 'bea']])
  await assert.rejects(handle(batch, deps(true)), /1 of 2 notices were not delivered/)
  assert.equal(sent.length, 4, 'the other notice is still tried')
})

test('a batch without notices does not read the secret', async () => {
  const result = await handle(payload(event(4624, {})), { url: 'u', readSecret: () => { throw new Error('unused') }, send: () => {} })
  assert.deepEqual(result, { sent: 0 })
})
