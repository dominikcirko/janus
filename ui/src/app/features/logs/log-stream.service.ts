import { HttpErrorResponse, HttpStatusCode } from '@angular/common/http';
import { Injectable } from '@angular/core';
import { Router } from '@angular/router';
import { defer, Observable } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { authenticatedRequest } from '../../core/auth/authenticated-request';
import { ApiError } from '../../core/http/api-error.model';
import { LogEntry } from './log-entry.model';
import { LogStreamFrame, LogStreamUpdate } from './log-stream.model';
import { LogStreamParser } from './log-stream-parser';

@Injectable({ providedIn: 'root' })
export class LogStreamService {
  private readonly resourceUrl = '/api/v1/logs/stream';

  constructor(
    private readonly auth: AuthService,
    private readonly router: Router,
  ) {}

  connect(): Observable<LogStreamUpdate> {
    return defer(() => authenticatedRequest(this.auth, this.router, (token) => this.read(token)));
  }

  private read(token: string): Observable<LogStreamUpdate> {
    return new Observable((subscriber) => {
      const controller = new AbortController();
      const receive = async () => {
        const response = await fetch(this.resourceUrl, {
          headers: { Accept: 'text/event-stream', Authorization: `Bearer ${token}` },
          credentials: 'same-origin',
          cache: 'no-store',
          redirect: 'error',
          signal: controller.signal,
        });
        if (response.status !== HttpStatusCode.Ok) {
          const error: unknown = await response.json().catch(() => null);
          throw new HttpErrorResponse({ error, status: response.status, url: this.resourceUrl });
        }
        const mediaType = response.headers.get('Content-Type')?.split(';')[0].trim().toLowerCase();
        if (mediaType !== 'text/event-stream' || response.body === null) {
          throw new Error('The server did not return a live log feed. Please reconnect to try again.');
        }
        if (subscriber.closed) {
          return;
        }
        const reader = response.body.getReader();
        const decoder = new TextDecoder();
        const parser = new LogStreamParser((frame) => {
          if (subscriber.closed) {
            return;
          }
          const update = this.readFrame(frame);
          if (update !== null) {
            subscriber.next(update);
          }
        });
        try {
          subscriber.next({ kind: 'connected' });
          while (!subscriber.closed) {
            const chunk = await reader.read();
            if (chunk.done) {
              parser.push(decoder.decode());
              parser.finish();
              subscriber.complete();
              break;
            }
            parser.push(decoder.decode(chunk.value, { stream: true }));
          }
        } finally {
          await reader.cancel().catch(() => undefined);
          reader.releaseLock();
        }
      };
      void receive().catch((error: unknown) => {
        if (!subscriber.closed) {
          subscriber.error(error instanceof TypeError
            ? new Error('Could not connect to live logs. Reconnect to try again.')
            : error);
        }
      });
      return () => controller.abort();
    });
  }

  private readFrame(frame: LogStreamFrame): LogStreamUpdate | null {
    if (frame.event !== 'log' && frame.event !== 'error') {
      return null;
    }
    let data: unknown;
    try {
      data = JSON.parse(frame.data);
    } catch {
      throw new Error('The live log feed returned an unreadable event. Reconnect to try again.');
    }
    if (frame.event === 'error') {
      const error = data as ApiError;
      throw new HttpErrorResponse({
        error: { error },
        status: error.statusCode,
        url: this.resourceUrl,
      });
    }
    return { kind: 'entry', entry: data as LogEntry };
  }
}
