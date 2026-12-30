import { LogEntry } from './log-entry.model';

export type LogConnectionState = 'connecting' | 'connected' | 'disconnected';

export type LogStreamUpdate =
  | { readonly kind: 'connected' }
  | { readonly kind: 'entry'; readonly entry: LogEntry };

export type LogViewRequest =
  | { readonly mode: 'history'; readonly page: number }
  | { readonly mode: 'live' };

export interface LogStreamFrame {
  readonly event: string;
  readonly data: string;
}
