import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { ApiPage } from '../../../core/http/api-page.model';
import { requestErrorDetails } from '../../../core/http/request-error';
import { ButtonDirective } from '../../../shared/button/button.directive';
import { EmptyStateComponent } from '../../../shared/empty-state/empty-state.component';
import { InputDirective } from '../../../shared/input/input.directive';
import { PageHeaderComponent } from '../../../shared/page-header/page-header.component';
import { PageNavComponent } from '../../../shared/page-nav/page-nav.component';
import { DashboardTenantService } from '../../dashboard/dashboard-tenant.service';
import { ClientMetadata } from '../application.model';
import { ApplicationService } from '../application.service';

@Component({
  selector: 'janus-applications-view',
  imports: [
    ReactiveFormsModule,
    RouterLink,
    PageHeaderComponent,
    PageNavComponent,
    EmptyStateComponent,
    ButtonDirective,
    InputDirective,
  ],
  templateUrl: './applications-view.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ApplicationsViewComponent implements OnInit {
  protected readonly sortControl = new FormControl('clientName,asc', { nonNullable: true });
  protected readonly result = signal<ApiPage<ClientMetadata> | null>(null);
  protected readonly loading = signal(false);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly errorDetails = signal<readonly string[]>([]);

  private requestedPage = 0;

  constructor(
    private readonly service: ApplicationService,
    private readonly dashboard: DashboardTenantService,
    private readonly destroyRef: DestroyRef,
  ) {
    this.sortControl.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(() => {
      this.load(0);
    });
  }

  ngOnInit(): void {
    this.load();
  }

  protected load(page = this.requestedPage): void {
    if (this.loading()) {
      return;
    }
    this.requestedPage = page;
    this.result.set(null);
    this.errorMessage.set(null);
    this.errorDetails.set([]);
    this.loading.set(true);
    this.service.getPage(page, this.sortControl.value).pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.loading.set(false)),
    ).subscribe({
      next: (result) => this.result.set(result),
      error: (error: unknown) => {
        const failure = requestErrorDetails(error, 'Could not load applications. Please try again.');
        this.errorMessage.set(failure.message);
        this.errorDetails.set(failure.details);
      },
    });
  }

  protected refreshAccess(): void {
    const active = this.dashboard.activeTenant();
    if (active) {
      this.dashboard.select(active.tenantId).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
        error: () => undefined,
      });
    }
  }
}
