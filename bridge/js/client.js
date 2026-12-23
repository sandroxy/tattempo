// Each request crosses the runtime exactly once. Scheduling stays with the native player.
const fields = {
  open: [],
  capabilities: [],
  preset: ['name'],
  inspect: ['document', 'speed', 'gain'],
  pulseTrain: ['count', 'intervalMs', 'widthMs', 'intensity', 'sharpness'],
  plan: ['document'],
  compare: ['document', 'other'],
  play: ['document', 'count', 'gapMs', 'priority'],
  startLoop: ['document', 'gapMs', 'priority'],
  startRhythm: ['intervalMs', 'widthMs', 'intensity', 'sharpness', 'priority'],
  update: ['id', 'intervalMs', 'widthMs', 'intensity', 'sharpness'],
  updateLoop: ['id', 'document', 'gapMs'],
  pause: ['id'],
  resume: ['id'],
  stop: ['id'],
  status: ['id'],
  close: [],
}

function fail(code, message) {
  return Object.assign(new Error(message), { code })
}

function encode(op, args, session) {
  const keys = fields[op]
  if (!Array.isArray(keys) || args === null || Array.isArray(args) || typeof args !== 'object')
    throw fail('invalid', op)
  for (const [name, value] of Object.entries(args)) {
    if (!keys.includes(name) || !(typeof value === 'string' || Number.isFinite(value)))
      throw fail('invalid', name)
  }
  return JSON.stringify({ op, session, ...args })
}

async function receive(send, input) {
  const payload = await send(input)
  if (typeof payload !== 'string') throw fail('transport', 'Missing native result')
  let out
  try {
    out = JSON.parse(payload)
  } catch (cause) {
    throw Object.assign(fail('transport', 'Invalid native JSON'), { cause })
  }
  if (!out || typeof out.code !== 'string') throw fail('transport', 'Missing native result code')
  if (out.code !== 'ok') throw fail(out.code, out.message)
  return out
}

export async function connect(send) {
  const { session, ...capabilities } = await receive(send, encode('open', {}))
  if (typeof session !== 'string' || !session || typeof capabilities.available !== 'boolean')
    throw fail('transport', 'Incomplete open result')
  const queue = []
  let sending = false
  let closing = null
  async function drain() {
    if (sending) return
    sending = true
    while (queue.length) {
      const item = queue.shift()
      try {
        item.resolve(await receive(send, item.input))
      } catch (error) {
        item.reject(error)
      }
    }
    sending = false
  }

  // Keep only the last pending slider value within a run of equivalent updates.
  // Never merge across playback, inspection or lifecycle boundaries.
  function call(op, args = {}) {
    if (closing) return op === 'close' ? closing : Promise.reject(fail('closed', 'Client disposed'))
    if (op === 'open') return Promise.reject(fail('invalid', op))
    const result = new Promise((resolve, reject) => {
      const input = encode(op, args, session)
      const tail = queue[queue.length - 1]
      if ((op === 'update' || op === 'updateLoop') && tail && tail.op === op && tail.id === args.id) {
        queue.pop().reject(fail('superseded', 'A newer update is pending'))
      }
      if (op === 'close') {
        for (const item of queue.splice(0)) item.reject(fail('closed', 'Client disposed'))
      } else if (op !== 'stop' && queue.length >= 64) {
        throw fail('busy', 'Too many pending requests')
      }
      queue.push({ op, id: args.id, input, resolve, reject })
      drain()
    })
    if (op === 'close') closing = result
    return result
  }
  return { capabilities, call, close: () => call('close') }
}
