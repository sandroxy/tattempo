import test from 'node:test'
import assert from 'node:assert/strict'
import { connect } from '../js/client.js'

test('A slow transport coalesces edits without crossing control barriers', async () => {
  const sent = []
  const player = await connect(async (input) => {
    sent.push(JSON.parse(input))
    return '{"code":"ok","session":"owner","available":true}'
  })
  const edit = (intensity) => player.call('update', { id: '1', intensity, intervalMs: 20, sharpness: 1 })
  const pending = Array.from({ length: 10000 }, (_, n) => edit(n / 10000))
  const pause = player.call('pause', { id: '1' })
  pending.push(edit(0.5))
  const results = await Promise.allSettled(pending)
  await pause
  assert.equal(
    results.filter((r) => r.status === 'rejected' && r.reason.code === 'superseded').length,
    9998
  )
  assert.deepEqual(
    sent.map((x) => x.op),
    ['open', 'update', 'update', 'pause', 'update']
  )
  assert.equal(sent[2].intensity, 0.9999)
  assert.equal(sent[4].session, 'owner')
  await player.close()
  await player.close()
  assert.equal(sent.filter((x) => x.op === 'close').length, 1)
  await assert.rejects(edit(1), { code: 'closed' })
})
test('Refuse malformed requests, stale sessions, missing replies and pending work on close', async () => {
  await assert.rejects(
    connect(async () => '{}'),
    { code: 'transport' }
  )
  const player = await connect(async (input) => {
    const op = JSON.parse(input).op
    if (op === 'open') return '{"code":"ok","session":"one","available":false}'
    if (op === 'close') return '{"code":"ok"}'
    if (op === 'plan') return '{}'
    return '{"code":"stale","message":"replaced"}'
  })
  await assert.rejects(player.call('play', { document: '{}', speed: 2 }), { code: 'invalid' })
  await assert.rejects(player.call('inspect', { document: '{}', gain: NaN }), { code: 'invalid' })
  await assert.rejects(player.call('plan', { document: '{}' }), { code: 'transport' })
  const first = player.call('pause', { id: '1' })
  const stop = player.call('stop', { id: '1' })
  const closed = player.close()
  await assert.rejects(first, { code: 'stale' })
  await assert.rejects(stop, { code: 'closed' })
  await closed
})
