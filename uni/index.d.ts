import type { Client } from './client'
export type {
  Capabilities,
  Client,
  Effect,
  Event,
  Pattern,
  Plan,
  Preset,
  Priority,
  Receipt,
  Requests,
  Rhythm,
  Route,
} from './client'
export function openTattempo(): Promise<Client>
