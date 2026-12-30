import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NonNullableFormBuilder, ReactiveFormsModule } from '@angular/forms';
import { catchError, finalize, of, switchMap, tap } from 'rxjs';
import { requestErrorDetails } from '../../../core/http/request-error';
import { ActionMenuComponent } from '../../../shared/action-menu/action-menu.component';
import { ButtonDirective } from '../../../shared/button/button.directive';
import { DropdownComponent } from '../../../shared/dropdown/dropdown.component';
import { DropdownOption } from '../../../shared/dropdown/dropdown.model';
import { EmptyStateComponent } from '../../../shared/empty-state/empty-state.component';
import { InputDirective } from '../../../shared/input/input.directive';
import { PageHeaderComponent } from '../../../shared/page-header/page-header.component';
import { DashboardTenantService } from '../../dashboard/dashboard-tenant.service';
import { Tenant, TenantEnvironment } from '../tenant.model';
import { TenantService } from '../tenant.service';

@Component({
  selector: 'janus-tenants-view',
  imports: [
    ReactiveFormsModule,
    PageHeaderComponent,
    EmptyStateComponent,
    ButtonDirective,
    InputDirective,
    DropdownComponent,
    ActionMenuComponent,
  ],
  templateUrl: './tenants-view.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class TenantsViewComponent implements OnInit {
  protected readonly form;
  protected readonly tenants = signal<readonly Tenant[]>([]);
  protected readonly loading = signal(false);
  protected readonly loaded = signal(false);
  protected readonly saving = signal(false);
  protected readonly editorOpen = signal(false);
  protected readonly editing = signal<Tenant | null>(null);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly errorDetails = signal<readonly string[]>([]);
  protected readonly successMessage = signal<string | null>(null);
  protected readonly refreshWarning = signal<string | null>(null);
  protected readonly environments: readonly DropdownOption<TenantEnvironment>[] = [
    { value: 'DEVELOPMENT', label: 'DEVELOPMENT' },
    { value: 'STAGING', label: 'STAGING' },
    { value: 'PRODUCTION', label: 'PRODUCTION' },
  ];

  constructor(
    forms: NonNullableFormBuilder,
    private readonly service: TenantService,
    private readonly dashboard: DashboardTenantService,
    private readonly destroyRef: DestroyRef,
  ) {
    this.form = forms.group({
      name: '',
      slug: '',
      environment: forms.control<TenantEnvironment | null>(null),
      issuer: '',
    });
  }

  ngOnInit(): void {
    this.load();
  }

  protected load(): void {
    const active = this.dashboard.activeTenant();
    if (!active || this.loading() || this.saving()) {
      return;
    }
    this.loading.set(true);
    this.clearFeedback();
    this.service.getAll(active.organizationId).pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.loading.set(false)),
    ).subscribe({
      next: (tenants) => {
        this.tenants.set(tenants);
        this.loaded.set(true);
      },
      error: (error: unknown) => this.showError(error),
    });
  }

  protected openEditor(tenant: Tenant | null): void {
    this.clearFeedback();
    this.editing.set(tenant);
    this.form.reset({
      name: tenant?.name ?? '',
      slug: tenant?.slug ?? '',
      environment: tenant?.environment ?? null,
      issuer: tenant?.issuer ?? '',
    });
    this.editorOpen.set(true);
  }

  protected closeEditor(): void {
    this.editorOpen.set(false);
    this.editing.set(null);
    this.form.reset();
    this.clearFeedback();
  }

  protected save(): void {
    const active = this.dashboard.activeTenant();
    if (!active || this.saving() || this.loading()) {
      return;
    }
    const editing = this.editing();
    const { issuer, ...details } = this.form.getRawValue();
    const operation = editing
      ? this.service.update(editing.id, details)
      : this.service.create(active.organizationId, { ...details, issuer });
    this.saving.set(true);
    this.clearFeedback();
    operation.pipe(
      tap((saved) => {
        this.tenants.update((tenants) =>
          editing ? tenants.map((tenant) => tenant.id === saved.id ? saved : tenant) : [...tenants, saved],
        );
        this.editorOpen.set(false);
        this.editing.set(null);
        this.form.reset();
        this.successMessage.set(editing ? 'Tenant updated.' : 'Tenant created.');
      }),
      switchMap(() =>
        this.dashboard.refreshChoices().pipe(
          catchError(() => {
            this.refreshWarning.set(
              'Tenant saved, but dashboard choices could not be updated. Reload the page to try again.',
            );
            return of(undefined);
          }),
        ),
      ),
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.saving.set(false)),
    ).subscribe({ error: (error: unknown) => this.showError(error) });
  }

  private clearFeedback(): void {
    this.errorMessage.set(null);
    this.errorDetails.set([]);
    this.successMessage.set(null);
    this.refreshWarning.set(null);
  }

  private showError(error: unknown): void {
    const failure = requestErrorDetails(error, 'Could not load or save tenants. Please try again.');
    this.errorMessage.set(failure.message);
    this.errorDetails.set(failure.details);
  }
}
