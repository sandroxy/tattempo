import type { Client } from './shared/client'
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
} from './shared/client'
export function openTattempo(): Promise<Client>
