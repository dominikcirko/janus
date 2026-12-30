import { ChangeDetectionStrategy, Component, computed, DestroyRef, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { NonNullableFormBuilder, ReactiveFormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import {
  catchError, distinctUntilChanged, EMPTY, finalize, forkJoin, map, of,
  skip, startWith, Subject, switchMap, takeUntil, tap, timer,
} from 'rxjs';
import { requestErrorDetails } from '../../../core/http/request-error';
import { ActionMenuComponent } from '../../../shared/action-menu/action-menu.component';
import { AvatarComponent } from '../../../shared/avatar/avatar.component';
import { ButtonDirective } from '../../../shared/button/button.directive';
import { DropdownComponent } from '../../../shared/dropdown/dropdown.component';
import { EmptyStateComponent } from '../../../shared/empty-state/empty-state.component';
import { InlineErrorComponent } from '../../../shared/inline-error/inline-error.component';
import { NotificationService } from '../../../shared/notification/notification.service';
import { PageHeaderComponent } from '../../../shared/page-header/page-header.component';
import { SEARCH_DELAY_MS } from '../../../shared/search-input/search-delay';
import { SearchInputComponent } from '../../../shared/search-input/search-input.component';
import { DashboardTenantService } from '../../dashboard/dashboard-tenant.service';
import { MemberDeleteDialogComponent } from '../member-delete-dialog/member-delete-dialog.component';
import { memberDisplayName } from '../member-display-name';
import {
  membershipRoleLabels, membershipRoleOptions, organizationMembershipRoleOptions,
} from '../membership-role-options';
import {
  Membership, MembershipOwner, MembershipRole, MembershipScope, TenantMembership,
} from '../membership.model';
import { MembershipService } from '../membership.service';

@Component({
  selector: 'janus-members-view',
  imports: [
    ReactiveFormsModule,
    RouterLink,
    PageHeaderComponent,
    SearchInputComponent,
    ButtonDirective,
    DropdownComponent,
    EmptyStateComponent,
    InlineErrorComponent,
    ActionMenuComponent,
    AvatarComponent,
    MemberDeleteDialogComponent,
  ],
  templateUrl: './members-view.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class MembersViewComponent implements OnInit {
  protected readonly displayName = memberDisplayName;
  protected readonly scope: MembershipScope;
  protected readonly ownerId;
  protected readonly owner = signal<MembershipOwner | null>(null);
  protected readonly membersPath = computed(() => [`/${this.scope}s`, this.ownerId(), 'members']);
  protected readonly createPath = computed(() => [...this.membersPath(), 'new']);
  protected readonly form;
  protected readonly members = signal<readonly Membership[] | null>(null);
  protected readonly loading = signal(false);
  protected readonly saving = signal(false);
  protected readonly editorOpen = signal(false);
  protected readonly editing = signal<Membership | null>(null);
  protected readonly pendingDelete = signal<Membership | null>(null);
  protected readonly loadError = signal<string | null>(null);
  protected readonly loadErrorDetails = signal<readonly string[]>([]);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly errorDetails = signal<readonly string[]>([]);
  protected readonly syncWarning = signal<string | null>(null);
  protected readonly roles;
  protected readonly roleLabels = membershipRoleLabels;
  protected readonly query = signal('');
  private readonly searches = new Subject<{ query: string; delay: number }>();

  constructor(
    forms: NonNullableFormBuilder,
    private readonly service: MembershipService,
    private readonly route: ActivatedRoute,
    private readonly dashboard: DashboardTenantService,
    private readonly notifications: NotificationService,
    private readonly destroyRef: DestroyRef,
  ) {
    this.scope = route.snapshot.data['membershipScope'] as MembershipScope;
    this.ownerId = toSignal(
      route.paramMap.pipe(map((parameters) => parameters.get(`${this.scope}Id`)!)),
      { requireSync: true },
    );
    this.roles = this.scope === 'tenant' ? membershipRoleOptions : organizationMembershipRoleOptions;
    this.form = forms.group({
      role: forms.control<MembershipRole | null>(null),
    });
  }

  ngOnInit(): void {
    this.route.paramMap.pipe(
      map((parameters) => parameters.get(`${this.scope}Id`)!),
      distinctUntilChanged(),
      switchMap((ownerId) => {
        this.query.set('');
        this.editorOpen.set(false);
        this.editing.set(null);
        this.form.reset();
        this.pendingDelete.set(null);
        this.owner.set(null);
        return this.searches.pipe(
          startWith({ query: '', delay: 0 }),
          switchMap(({ query, delay }) => {
            const owner = this.owner();
            this.errorMessage.set(null);
            this.errorDetails.set([]);
            this.syncWarning.set(null);
            this.members.set(null);
            this.loading.set(true);
            this.loadError.set(null);
            this.loadErrorDetails.set([]);
            return timer(delay).pipe(
              switchMap(() => forkJoin({
                owner: owner ? of(owner) : this.service.getOwner(this.scope, ownerId),
                members: this.service.getAll(this.scope, ownerId, query),
              })),
              tap(({ owner, members }) => {
                this.owner.set(owner);
                this.members.set(members);
              }),
              catchError((error: unknown) => {
                const failure = requestErrorDetails(error, 'Could not load members. Please try again.');
                this.loadError.set(failure.message);
                this.loadErrorDetails.set(failure.details);
                return EMPTY;
              }),
              finalize(() => this.loading.set(false)),
            );
          }),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe();
  }

  protected load(): void {
    this.searches.next({ query: this.query(), delay: 0 });
  }

  protected search(query: string): void {
    this.query.set(query);
    this.searches.next({ query, delay: query ? SEARCH_DELAY_MS : 0 });
  }

  protected tenantMember(member: Membership): TenantMembership | null {
    return 'tenantId' in member ? member : null;
  }

  protected openEditor(member: Membership): void {
    this.clearFeedback();
    this.editing.set(member);
    this.form.reset({ role: member.role });
    this.editorOpen.set(true);
  }

  protected closeEditor(): void {
    this.editorOpen.set(false);
    this.editing.set(null);
    this.form.reset();
    this.clearFeedback();
  }

  protected save(): void {
    const member = this.editing();
    if (!member || this.saving()) {
      return;
    }
    const values = this.form.getRawValue();
    this.clearFeedback();
    this.saving.set(true);
    this.service.update(this.scope, member, values.role).pipe(
      tap((saved) => {
        this.members.update((members) =>
          members?.map((item) => item.id === saved.id ? saved : item) ?? null,
        );
        this.closeEditor();
        this.notifications.success('Member updated successfully.');
      }),
      switchMap(() => this.synchronizeChoices()),
      takeUntil(this.route.paramMap.pipe(skip(1))),
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.saving.set(false)),
    ).subscribe({ error: (error: unknown) => this.showError(error) });
  }

  protected changeStatus(member: TenantMembership): void {
    if (this.saving()) {
      return;
    }
    const status = member.status === 'ACTIVE' ? 'SUSPENDED' : 'ACTIVE';
    this.clearFeedback();
    this.saving.set(true);
    this.service.changeStatus(member.id, status).pipe(
      tap((saved) => {
        this.members.update((members) =>
          members?.map((item) => item.id === saved.id ? saved : item) ?? null,
        );
        this.notifications.success(status === 'ACTIVE' ? 'Member activated.' : 'Member suspended.');
      }),
      switchMap(() => this.synchronizeChoices()),
      takeUntil(this.route.paramMap.pipe(skip(1))),
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.saving.set(false)),
    ).subscribe({ error: (error: unknown) => this.showError(error) });
  }

  protected memberDeleted(member: Membership): void {
    this.pendingDelete.set(null);
    this.clearFeedback();
    this.members.update((members) => members?.filter((item) => item.id !== member.id) ?? null);
    this.notifications.success('Member removed successfully.');
    this.saving.set(true);
    this.synchronizeChoices().pipe(
      takeUntil(this.route.paramMap.pipe(skip(1))),
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.saving.set(false)),
    ).subscribe();
  }

  private synchronizeChoices() {
    return this.dashboard.refreshChoices().pipe(
      catchError(() => {
        this.syncWarning.set(
          'The change was saved, but tenant access could not be updated. Reload the page to try again.',
        );
        return of(undefined);
      }),
    );
  }

  private clearFeedback(): void {
    this.errorMessage.set(null);
    this.errorDetails.set([]);
    this.syncWarning.set(null);
    this.notifications.dismiss();
  }

  private showError(error: unknown): void {
    const failure = requestErrorDetails(error, 'Could not update members. Please try again.');
    this.errorMessage.set(failure.message);
    this.errorDetails.set(failure.details);
  }
}
