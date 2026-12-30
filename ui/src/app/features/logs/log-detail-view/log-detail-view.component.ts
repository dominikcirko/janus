import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, DestroyRef, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { catchError, EMPTY, finalize, startWith, Subject, switchMap, tap } from 'rxjs';
import { requestErrorDetails } from '../../../core/http/request-error';
import { ButtonDirective } from '../../../shared/button/button.directive';
import { InlineErrorComponent } from '../../../shared/inline-error/inline-error.component';
import { PageHeaderComponent } from '../../../shared/page-header/page-header.component';
import { LogEntry } from '../log-entry.model';
import { logEventLabel, logParticipantLabel, logReasonLabel } from '../log-labels';
import { LogService } from '../log.service';

@Component({
  selector: 'janus-log-detail-view',
  imports: [DatePipe, RouterLink, PageHeaderComponent, InlineErrorComponent, ButtonDirective],
  templateUrl: './log-detail-view.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class LogDetailViewComponent implements OnInit {
  protected readonly eventLabel = logEventLabel;
  protected readonly reasonLabel = logReasonLabel;
  protected readonly entry = signal<LogEntry | null>(null);
  protected readonly loading = signal(false);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly errorDetails = signal<readonly string[]>([]);
  protected readonly contextFields = computed(() => {
    const entry = this.entry();
    return entry === null ? [] : [
      { label: 'Event ID', value: entry.eventId },
      { label: 'Source', value: entry.sourceService },
      { label: 'Actor', value: logParticipantLabel(entry.actorType) },
      { label: 'Actor ID', value: entry.actorId },
      { label: 'Target', value: logParticipantLabel(entry.targetType) },
      { label: 'Target ID', value: entry.targetId },
      { label: 'IP address', value: entry.ipAddress },
      { label: 'User agent', value: entry.userAgent },
      { label: 'Application ID', value: entry.clientId },
      { label: 'Correlation ID', value: entry.correlationId },
      { label: 'Tenant ID', value: entry.tenantId },
      { label: 'Organization ID', value: entry.organizationId },
    ].filter((field) => field.value);
  });

  private readonly reloads = new Subject<void>();

  constructor(
    private readonly service: LogService,
    private readonly route: ActivatedRoute,
    private readonly destroyRef: DestroyRef,
  ) {}

  ngOnInit(): void {
    this.route.paramMap.pipe(
      switchMap((parameters) => this.reloads.pipe(
        startWith(undefined),
        switchMap(() => {
          this.entry.set(null);
          this.errorMessage.set(null);
          this.errorDetails.set([]);
          this.loading.set(true);
          return this.service.getById(parameters.get('eventId')!).pipe(
            tap((entry) => this.entry.set(entry)),
            catchError((error: unknown) => {
              const failure = requestErrorDetails(error, 'Could not load this log. Please try again.');
              this.errorMessage.set(failure.message);
              this.errorDetails.set(failure.details);
              return EMPTY;
            }),
            finalize(() => this.loading.set(false)),
          );
        }),
      )),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe();
  }

  protected load(): void {
    this.reloads.next();
  }
}
