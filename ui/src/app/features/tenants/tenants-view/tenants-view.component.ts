import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NonNullableFormBuilder, ReactiveFormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { catchError, finalize, of, switchMap, tap } from 'rxjs';
import { AuthService } from '../../../core/auth/auth.service';
import { requestErrorDetails } from '../../../core/http/request-error';
import { ActionMenuComponent } from '../../../shared/action-menu/action-menu.component';
import { ButtonDirective } from '../../../shared/button/button.directive';
import { DropdownComponent } from '../../../shared/dropdown/dropdown.component';
import { DropdownOption } from '../../../shared/dropdown/dropdown.model';
import { EmptyStateComponent } from '../../../shared/empty-state/empty-state.component';
import { InputDirective } from '../../../shared/input/input.directive';
import { InlineErrorComponent } from '../../../shared/inline-error/inline-error.component';
import { NotificationService } from '../../../shared/notification/notification.service';
import { PageHeaderComponent } from '../../../shared/page-header/page-header.component';
import { DashboardTenantService } from '../../dashboard/dashboard-tenant.service';
import { TenantDeleteDialogComponent } from '../tenant-delete-dialog/tenant-delete-dialog.component';
import { Tenant, TenantEnvironment } from '../tenant.model';
import { TenantService } from '../tenant.service';

@Component({
  selector: 'janus-tenants-view',
  imports: [
    ReactiveFormsModule,
    RouterLink,
    PageHeaderComponent,
    EmptyStateComponent,
    ButtonDirective,
    InputDirective,
    InlineErrorComponent,
    DropdownComponent,
    ActionMenuComponent,
    TenantDeleteDialogComponent,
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
  protected readonly pendingDelete = signal<Tenant | null>(null);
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
    protected readonly dashboard: DashboardTenantService,
    private readonly router: Router,
    private readonly auth: AuthService,
    private readonly notifications: NotificationService,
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
      switchMap(() => this.synchronizeChoices()),
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.saving.set(false)),
    ).subscribe({ error: (error: unknown) => this.showError(error) });
  }

  protected tenantDeleted(tenant: Tenant): void {
    this.pendingDelete.set(null);
    this.clearFeedback();
    this.tenants.update((tenants) => tenants.filter((item) => item.id !== tenant.id));
    if (this.editing()?.id === tenant.id) {
      this.closeEditor();
    }
    this.notifications.success('Tenant deleted successfully.');
    if (this.dashboard.activeTenant()?.tenantId === tenant.id) {
      this.auth.clearSession();
      void this.router.navigate(['/auth/login']);
      return;
    }
    this.saving.set(true);
    this.synchronizeChoices().pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.saving.set(false)),
    ).subscribe();
  }

  private synchronizeChoices() {
    return this.dashboard.refreshChoices().pipe(
      catchError(() => {
        this.refreshWarning.set(
          'The change was saved, but tenant choices could not be updated. Reload the page to try again.',
        );
        return of(undefined);
      }),
    );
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
