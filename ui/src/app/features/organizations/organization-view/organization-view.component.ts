import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NonNullableFormBuilder, ReactiveFormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { requestErrorDetails } from '../../../core/http/request-error';
import { ButtonDirective } from '../../../shared/button/button.directive';
import { InputDirective } from '../../../shared/input/input.directive';
import { InlineErrorComponent } from '../../../shared/inline-error/inline-error.component';
import { PageHeaderComponent } from '../../../shared/page-header/page-header.component';
import { DashboardTenantService } from '../../dashboard/dashboard-tenant.service';
import { Organization } from '../organization.model';
import { OrganizationService } from '../organization.service';

@Component({
  selector: 'janus-organization-view',
  imports: [
    ReactiveFormsModule,
    RouterLink,
    PageHeaderComponent,
    ButtonDirective,
    InputDirective,
    InlineErrorComponent,
  ],
  templateUrl: './organization-view.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class OrganizationViewComponent implements OnInit {
  protected readonly form;
  protected readonly organization = signal<Organization | null>(null);
  protected readonly loading = signal(false);
  protected readonly saving = signal(false);
  protected readonly saved = signal(false);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly errorDetails = signal<readonly string[]>([]);

  constructor(
    forms: NonNullableFormBuilder,
    private readonly organizations: OrganizationService,
    private readonly dashboard: DashboardTenantService,
    private readonly destroyRef: DestroyRef,
  ) {
    this.form = forms.group({ name: '', slug: '' });
  }

  ngOnInit(): void {
    this.load();
  }

  protected load(): void {
    const tenant = this.dashboard.activeTenant();
    if (!tenant || this.loading() || this.saving()) {
      return;
    }
    this.loading.set(true);
    this.saved.set(false);
    this.errorMessage.set(null);
    this.errorDetails.set([]);
    this.organizations.getById(tenant.organizationId).pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.loading.set(false)),
    ).subscribe({
      next: (organization) => {
        this.organization.set(organization);
        this.resetForm();
      },
      error: (error: unknown) => this.showError(error),
    });
  }

  protected save(): void {
    const organization = this.organization();
    if (!organization || this.loading() || this.saving()) {
      return;
    }
    this.saving.set(true);
    this.saved.set(false);
    this.errorMessage.set(null);
    this.errorDetails.set([]);
    this.organizations.update(organization.id, this.form.getRawValue()).pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.saving.set(false)),
    ).subscribe({
      next: (updated) => {
        this.organization.set(updated);
        this.resetForm();
        this.dashboard.updateOrganizationName(updated.id, updated.name);
        this.saved.set(true);
      },
      error: (error: unknown) => this.showError(error),
    });
  }

  protected resetForm(): void {
    const organization = this.organization();
    if (organization) {
      this.form.reset({ name: organization.name, slug: organization.slug });
    }
    this.errorMessage.set(null);
    this.errorDetails.set([]);
    this.saved.set(false);
  }

  private showError(error: unknown): void {
    const failure = requestErrorDetails(error, 'Could not load or update your organization. Please try again.');
    this.errorMessage.set(failure.message);
    this.errorDetails.set(failure.details);
  }
}
