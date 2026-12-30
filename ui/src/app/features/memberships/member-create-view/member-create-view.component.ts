import { ChangeDetectionStrategy, Component, DestroyRef, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NonNullableFormBuilder, ReactiveFormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { finalize, map, of } from 'rxjs';
import { requestErrorDetails } from '../../../core/http/request-error';
import { ButtonDirective } from '../../../shared/button/button.directive';
import { DropdownComponent } from '../../../shared/dropdown/dropdown.component';
import { InlineErrorComponent } from '../../../shared/inline-error/inline-error.component';
import { NotificationService } from '../../../shared/notification/notification.service';
import { PageHeaderComponent } from '../../../shared/page-header/page-header.component';
import { SearchPickerComponent } from '../../../shared/search-picker/search-picker.component';
import { SearchOption } from '../../../shared/search-picker/search-picker.model';
import { DashboardTenantService } from '../../dashboard/dashboard-tenant.service';
import { memberDisplayName } from '../member-display-name';
import { membershipRoleOptions } from '../membership-role-options';
import { MemberAccount, MembershipRole } from '../membership.model';
import { MembershipService } from '../membership.service';

@Component({
  selector: 'janus-member-create-view',
  imports: [
    ReactiveFormsModule,
    RouterLink,
    PageHeaderComponent,
    ButtonDirective,
    DropdownComponent,
    InlineErrorComponent,
    SearchPickerComponent,
  ],
  templateUrl: './member-create-view.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class MemberCreateViewComponent {
  protected readonly form;
  protected readonly roles = membershipRoleOptions;
  protected readonly selectedAccount = signal<SearchOption<MemberAccount> | null>(null);
  protected readonly saving = signal(false);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly errorDetails = signal<readonly string[]>([]);
  protected readonly searchAccounts = (query: string) => {
    const tenant = this.dashboard.activeTenant();
    if (!tenant) {
      return of<readonly SearchOption<MemberAccount>[]>([]);
    }
    return this.service.searchCandidates(tenant.tenantId, query).pipe(
      map((accounts) => accounts.map((account) => ({
        value: account,
        label: memberDisplayName(account),
        description: account.email,
        picture: account.pictureUri,
      }))),
    );
  };

  constructor(
    forms: NonNullableFormBuilder,
    private readonly service: MembershipService,
    private readonly dashboard: DashboardTenantService,
    private readonly notifications: NotificationService,
    private readonly router: Router,
    private readonly destroyRef: DestroyRef,
  ) {
    this.form = forms.group({ role: forms.control<MembershipRole | null>(null) });
  }

  protected save(): void {
    const tenant = this.dashboard.activeTenant();
    const account = this.selectedAccount();
    if (!tenant || !account || this.saving()) {
      return;
    }
    this.saving.set(true);
    this.errorMessage.set(null);
    this.errorDetails.set([]);
    this.notifications.dismiss();
    this.service.create(tenant.tenantId, {
      userId: account.value.userId,
      role: this.form.getRawValue().role,
      metadata: {},
    }).pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.saving.set(false)),
    ).subscribe({
      next: () => {
        this.notifications.success('Member added successfully.');
        void this.router.navigate(['/members']);
      },
      error: (error: unknown) => {
        const failure = requestErrorDetails(error, 'Could not add this member. Please try again.');
        this.errorMessage.set(failure.message);
        this.errorDetails.set(failure.details);
      },
    });
  }
}
