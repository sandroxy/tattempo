export type Preset =
  | 'tap' | 'doubleTap' | 'heartbeat' | 'rise' | 'fall' | 'swell' | 'accelerate' | 'echo'
  | 'bounce' | 'charge' | 'decelerate' | 'accent' | 'flutter' | 'sustain'
export type Priority = 'normal' | 'important'
export type Rhythm = { intervalMs: number; intensity: number; sharpness: number; widthMs?: number }
export type Event = { startMs: number; sharpness: number } & (
  { widthMs: number; intensity: number } | { points: ([number, number] | [number, number, number])[] }
)
export type Pattern = { version: 1; events: Event[] }
export type Effect = { document: string; durationMs: number; eventCount: number }
export type Capabilities =
  | { platform: 'ios'; available: boolean }
  | {
      platform: 'android'
      available: boolean
      amplitude: boolean
      tickMs: number | null
      clickMs: number | null
      envelope: { maxPoints: number; minStepMs: number; maxStepMs: number; maxDurationMs: number } | null
    }
export type Route = 'primitives' | 'envelope' | 'amplitude' | 'onOff' | 'coreHaptics'
export type Plan = {
  route: Route
  losses: (
    | 'pulseAsWaveform'
    | 'sharpnessIgnored'
    | 'sharpnessDiscrete'
    | 'intensityBinary'
    | 'intensityQuantized'
    | 'curveSampled'
    | 'boundariesMerged'
    | 'deviceTimedPulse'
  )[]
}
export type Receipt = {
  id: string
  priority: Priority
  status:
    | 'running'
    | 'paused'
    | 'timelineEnded'
    | 'replaced'
    | 'stopped'
    | 'inactive'
    | 'failed'
    | 'closed'
    | 'interrupted'
  submissions: number
  route: Route | null
  lastTargetMs: number | null
  lastSubmittedMs: number | null
  maxLatenessMs: number | null
  failure?: string
  cancellationFailure?: string
  interruption?: string
}
type Handle = { id: string }
type DocumentInput = { document: string }
type Start = { priority?: Priority }
type Loop = DocumentInput & { gapMs?: number }
export type Requests = {
  preset: [{ name: Preset }, Effect]
  pulseTrain: [Required<Rhythm> & { count: number }, Effect]
  inspect: [DocumentInput & { speed?: number; gain?: number }, Effect]
  plan: [DocumentInput, Plan]
  compare: [DocumentInput & { other: string }, { same: boolean }]
  play: [Start & Loop & { count?: number }, Receipt]
  startLoop: [Start & Loop, Receipt]
  startRhythm: [Start & Rhythm, Receipt]
  update: [Handle & Rhythm, Receipt]
  updateLoop: [Handle & Loop, Receipt]
  pause: [Handle, Receipt]
  resume: [Handle, Receipt]
  stop: [Handle, Receipt]
  status: [Handle, Receipt]
}
export interface Client {
  readonly capabilities: Capabilities
  call(op: 'capabilities'): Promise<Capabilities>
  call<K extends keyof Requests>(op: K, args: Requests[K][0]): Promise<Requests[K][1]>
  /** Cancels pending work. A failed stop remains visible in the final receipt. */
  close(): Promise<Partial<Receipt>>
}
export function connect(send: (input: string) => Promise<string>): Promise<Client>
