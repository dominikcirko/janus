import { DatePipe } from '@angular/common';
import {
  ChangeDetectionStrategy, Component, computed, DestroyRef, effect, OnInit, signal, untracked,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { catchError, EMPTY, finalize, map, startWith, Subject, switchMap, takeUntil, tap } from 'rxjs';
import { AuthService } from '../../../core/auth/auth.service';
import { requestErrorDetails } from '../../../core/http/request-error';
import { ButtonDirective } from '../../../shared/button/button.directive';
import { EmptyStateComponent } from '../../../shared/empty-state/empty-state.component';
import { InlineErrorComponent } from '../../../shared/inline-error/inline-error.component';
import { PageHeaderComponent } from '../../../shared/page-header/page-header.component';
import { PageNavComponent } from '../../../shared/page-nav/page-nav.component';
import { LogEntry } from '../log-entry.model';
import { logEventLabel } from '../log-labels';
import { LogConnectionState, LogViewRequest } from '../log-stream.model';
import { LogStreamService } from '../log-stream.service';
import { LogService } from '../log.service';

const MAX_LIVE_ENTRIES = 200;

@Component({
  selector: 'janus-logs-view',
  imports: [
    DatePipe,
    RouterLink,
    PageHeaderComponent,
    PageNavComponent,
    EmptyStateComponent,
    InlineErrorComponent,
    ButtonDirective,
  ],
  templateUrl: './logs-view.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class LogsViewComponent implements OnInit {
  protected readonly eventLabel = logEventLabel;
  protected readonly entries = signal<readonly LogEntry[] | null>(null);
  protected readonly page = signal(0);
  protected readonly loading = signal(false);
  protected readonly liveMode = signal(false);
  protected readonly liveLimit = MAX_LIVE_ENTRIES;
  protected readonly connectionState = signal<LogConnectionState>('disconnected');
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly errorDetails = signal<readonly string[]>([]);
  protected readonly hasNext = computed(() => this.entries()?.length === this.service.pageSize);

  private readonly requests = new Subject<LogViewRequest>();
  private readonly stopLive = new Subject<void>();
  private liveContext: string | null = null;

  constructor(
    private readonly service: LogService,
    private readonly stream: LogStreamService,
    private readonly auth: AuthService,
    private readonly destroyRef: DestroyRef,
  ) {
    effect(() => {
      const context = this.auth.sessionContext();
      untracked(() => {
        if (this.liveContext !== null && this.liveContext !== context) {
          this.stopLive.next();
          this.liveContext = null;
          this.entries.set([]);
          this.errorMessage.set('Your sign-in or tenant has changed. Reconnect in the current tenant.');
          this.errorDetails.set([]);
        }
      });
    });
  }

  ngOnInit(): void {
    this.requests.pipe(
      startWith<LogViewRequest>({ mode: 'history', page: this.page() }),
      switchMap((request) => {
        const wasLive = this.liveMode();
        const live = request.mode === 'live';
        this.liveMode.set(live);
        this.errorMessage.set(null);
        this.errorDetails.set([]);
        this.loading.set(!live);
        if (request.mode === 'history') {
          this.liveContext = null;
          this.page.set(request.page);
          this.entries.set(null);
        } else {
          if (!wasLive) {
            this.entries.set([]);
          }
          this.connectionState.set('connecting');
          this.liveContext = this.auth.sessionContext();
        }
        const result = request.mode === 'history'
          ? this.service.getPage(request.page).pipe(
              tap((entries) => this.entries.set(entries)),
              map(() => undefined),
            )
          : this.stream.connect().pipe(
              takeUntil(this.stopLive),
              tap((update) => {
                if (update.kind === 'connected') {
                  this.connectionState.set('connected');
                } else {
                  this.entries.update((entries) => [
                    update.entry,
                    ...(entries ?? []).filter((entry) => entry.eventId !== update.entry.eventId),
                  ].slice(0, MAX_LIVE_ENTRIES));
                }
              }),
              map(() => undefined),
            );
        return result.pipe(
          catchError((error: unknown) => {
            const failure = requestErrorDetails(error, live
              ? 'The live log feed stopped. Reconnect to continue.'
              : 'Could not load logs. Please try again.');
            this.errorMessage.set(failure.message);
            this.errorDetails.set(failure.details);
            return EMPTY;
          }),
          finalize(() => {
            this.loading.set(false);
            if (live) {
              this.connectionState.set('disconnected');
            }
          }),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe();
  }

  protected load(page = this.page()): void {
    this.requests.next(this.liveMode() ? { mode: 'live' } : { mode: 'history', page });
  }

  protected setLiveMode(live: boolean): void {
    if (live !== this.liveMode()) {
      this.requests.next(live ? { mode: 'live' } : { mode: 'history', page: 0 });
    }
  }
}
