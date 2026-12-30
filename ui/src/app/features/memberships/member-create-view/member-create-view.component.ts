import { ChangeDetectionStrategy, Component, computed, DestroyRef, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { NonNullableFormBuilder, ReactiveFormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import {
  catchError, distinctUntilChanged, EMPTY, finalize, map, skip,
  startWith, Subject, switchMap, takeUntil, tap,
} from 'rxjs';
import { requestErrorDetails } from '../../../core/http/request-error';
import { ButtonDirective } from '../../../shared/button/button.directive';
import { DropdownComponent } from '../../../shared/dropdown/dropdown.component';
import { InlineErrorComponent } from '../../../shared/inline-error/inline-error.component';
import { NotificationService } from '../../../shared/notification/notification.service';
import { PageHeaderComponent } from '../../../shared/page-header/page-header.component';
import { SearchPickerComponent } from '../../../shared/search-picker/search-picker.component';
import { SearchOption } from '../../../shared/search-picker/search-picker.model';
import { memberDisplayName } from '../member-display-name';
import { membershipRoleOptions, organizationMembershipRoleOptions } from '../membership-role-options';
import { MemberAccount, MembershipOwner, MembershipRole, MembershipScope } from '../membership.model';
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
export class MemberCreateViewComponent implements OnInit {
  protected readonly scope: MembershipScope;
  protected readonly ownerId;
  protected readonly owner = signal<MembershipOwner | null>(null);
  protected readonly loading = signal(false);
  protected readonly membersPath = computed(() => [`/${this.scope}s`, this.ownerId(), 'members']);
  protected readonly form;
  protected readonly roles;
  protected readonly selectedAccount = signal<SearchOption<MemberAccount> | null>(null);
  protected readonly saving = signal(false);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly errorDetails = signal<readonly string[]>([]);
  protected readonly searchAccounts = (query: string) =>
    this.service.searchCandidates(this.scope, this.ownerId(), query).pipe(
      map((accounts) => accounts.map((account) => ({
        value: account,
        label: memberDisplayName(account),
        description: account.email,
        picture: account.pictureUri,
      }))),
    );

  private readonly reload = new Subject<void>();

  constructor(
    forms: NonNullableFormBuilder,
    private readonly service: MembershipService,
    private readonly route: ActivatedRoute,
    private readonly notifications: NotificationService,
    private readonly router: Router,
    private readonly destroyRef: DestroyRef,
  ) {
    this.scope = route.snapshot.data['membershipScope'] as MembershipScope;
    this.ownerId = toSignal(
      route.paramMap.pipe(map((parameters) => parameters.get(`${this.scope}Id`)!)),
      { requireSync: true },
    );
    this.roles = this.scope === 'tenant' ? membershipRoleOptions : organizationMembershipRoleOptions;
    this.form = forms.group({ role: forms.control<MembershipRole | null>(null) });
  }

  ngOnInit(): void {
    this.route.paramMap.pipe(
      map((parameters) => parameters.get(`${this.scope}Id`)!),
      distinctUntilChanged(),
      switchMap((ownerId) => this.reload.pipe(
        startWith(undefined),
        switchMap(() => {
          this.owner.set(null);
          this.selectedAccount.set(null);
          this.form.reset();
          this.loading.set(true);
          this.errorMessage.set(null);
          this.errorDetails.set([]);
          return this.service.getOwner(this.scope, ownerId).pipe(
            tap((owner) => this.owner.set(owner)),
            catchError((error: unknown) => {
              const failure = requestErrorDetails(
                error, 'Could not load membership details. Please try again.',
              );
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
    this.reload.next();
  }

  protected save(): void {
    const account = this.selectedAccount();
    if (!this.owner() || !account || this.saving()) {
      return;
    }
    this.saving.set(true);
    this.errorMessage.set(null);
    this.errorDetails.set([]);
    this.notifications.dismiss();
    this.service.create(this.scope, this.ownerId(), {
      userId: account.value.userId,
      role: this.form.getRawValue().role,
    }).pipe(
      takeUntil(this.route.paramMap.pipe(skip(1))),
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.saving.set(false)),
    ).subscribe({
      next: () => {
        this.notifications.success('Member added successfully.');
        void this.router.navigate(this.membersPath());
      },
      error: (error: unknown) => {
        const failure = requestErrorDetails(error, 'Could not add this member. Please try again.');
        this.errorMessage.set(failure.message);
        this.errorDetails.set(failure.details);
      },
    });
  }
}
