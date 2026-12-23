# Tattempo command contract

The adapter owns one session per binding. Open it in the foreground and keep the client while a screen owns playback. Opening a new session on the same binding invalidates older clients. `client.capabilities` is the opening snapshot. `await client.call('capabilities')` refreshes the reading. Missing hardware still permits editing. Release with `await client.close()` on disposal. Leaving the foreground ends playback and returning never restarts it.

Call `await client.call(operation, fields)`. The [request and result types](js/client.d.ts) list all fields and enum values. Follow the [native units, limits and lifecycle](../README-EN.md#playback). Use an unchanged JSON **string** for an effect document. Native decoders validate the original text.

| Operation | Fields and behavior |
| --- | --- |
| `preset`, `pulseTrain` | Supply a preset name or count, intervalMs, widthMs, intensity and sharpness. Both return a document, durationMs and eventCount. |
| `inspect` | Validate a document and optionally scale speed and gain. Returns the transformed effect. |
| `plan`, `compare` | Preview route and losses for a document, or compare its device command with another document in `other`. Equal commands cannot form a useful blind comparison. |
| `play`, `startLoop` | Supply a document and optional gapMs. Only finite play takes count. Keep the id in the returned receipt. |
| `startRhythm` | Supply intervalMs, intensity, sharpness and optional widthMs. All three playback starts accept priority. |
| `update`, `updateLoop` | Include id and a complete rhythm or loop. The native player schedules the change. |
| `pause`, `resume`, `stop`, `status` | Supply the original id. The binding retains the current and preceding receipt. An older handle cannot control a replacement. |

The JS client serializes calls, bounds ordinary pending work at 64 and replaces consecutive unsent updates for the same handle and operation. Superseded promises reject with `code === 'superseded'`. Close rejects pending calls with `closed`. A rejected request carries a code and message, for example `invalid`, `unsupported`, `inactive`, `busy` or `stale`. Invalid transport replies reject with `transport`. Inspect returned receipts for playback failure, interruption and cancellation failure, including during close. Timing values are milliseconds relative to native playback. A submission or timeline end cannot verify physical feedback.

```ts
const rhythm = { intervalMs: 360, intensity: 0.8, sharpness: 0.5 }
const { id } = await client.call('startRhythm', rhythm)
await client.call('update', { id, ...rhythm, intervalMs: 120 })
await client.call('pause', { id })
await client.call('resume', { id })
const receipt = await client.call('stop', { id })
```
