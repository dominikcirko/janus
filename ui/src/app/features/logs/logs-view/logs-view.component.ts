import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, DestroyRef, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { catchError, EMPTY, finalize, startWith, Subject, switchMap, tap } from 'rxjs';
import { requestErrorDetails } from '../../../core/http/request-error';
import { ButtonDirective } from '../../../shared/button/button.directive';
import { EmptyStateComponent } from '../../../shared/empty-state/empty-state.component';
import { InlineErrorComponent } from '../../../shared/inline-error/inline-error.component';
import { PageHeaderComponent } from '../../../shared/page-header/page-header.component';
import { PageNavComponent } from '../../../shared/page-nav/page-nav.component';
import { LogEntry } from '../log-entry.model';
import { logEventLabel } from '../log-labels';
import { LogService } from '../log.service';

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
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly errorDetails = signal<readonly string[]>([]);
  protected readonly hasNext = computed(() => this.entries()?.length === this.service.pageSize);

  private readonly pages = new Subject<number>();

  constructor(
    private readonly service: LogService,
    private readonly destroyRef: DestroyRef,
  ) {}

  ngOnInit(): void {
    this.pages.pipe(
      startWith(this.page()),
      switchMap((page) => {
        this.page.set(page);
        this.entries.set(null);
        this.errorMessage.set(null);
        this.errorDetails.set([]);
        this.loading.set(true);
        return this.service.getPage(page).pipe(
          tap((entries) => this.entries.set(entries)),
          catchError((error: unknown) => {
            const failure = requestErrorDetails(error, 'Could not load logs. Please try again.');
            this.errorMessage.set(failure.message);
            this.errorDetails.set(failure.details);
            return EMPTY;
          }),
          finalize(() => this.loading.set(false)),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe();
  }

  protected load(page = this.page()): void {
    this.pages.next(page);
  }
}
