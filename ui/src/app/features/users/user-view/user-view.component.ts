import { JsonPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, DestroyRef, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { NonNullableFormBuilder, ReactiveFormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { catchError, EMPTY, finalize, map, skip, startWith, Subject, switchMap, takeUntil, tap } from 'rxjs';
import { requestErrorDetails } from '../../../core/http/request-error';
import { ActionMenuComponent } from '../../../shared/action-menu/action-menu.component';
import { AvatarComponent } from '../../../shared/avatar/avatar.component';
import { ButtonDirective } from '../../../shared/button/button.directive';
import { InputDirective } from '../../../shared/input/input.directive';
import { InlineErrorComponent } from '../../../shared/inline-error/inline-error.component';
import { NotificationService } from '../../../shared/notification/notification.service';
import { PageHeaderComponent } from '../../../shared/page-header/page-header.component';
import { UserDeleteDialogComponent } from '../user-delete-dialog/user-delete-dialog.component';
import { userDisplayName } from '../user-display-name';
import { User } from '../user.model';
import { UserService } from '../user.service';

@Component({
  selector: 'janus-user-view',
  imports: [
    ReactiveFormsModule,
    RouterLink,
    JsonPipe,
    PageHeaderComponent,
    ButtonDirective,
    InputDirective,
    InlineErrorComponent,
    AvatarComponent,
    UserDeleteDialogComponent,
    ActionMenuComponent,
  ],
  templateUrl: './user-view.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class UserViewComponent implements OnInit {
  protected readonly displayName = userDisplayName;
  protected readonly form;
  protected readonly credentialsForm;
  protected readonly editing;
  protected readonly userId = signal<string | null>(null);
  protected readonly user = signal<User | null>(null);
  protected readonly created = computed(() => this.userId() === null && this.user() !== null);
  protected readonly loading = signal(false);
  protected readonly saving = signal(false);
  protected readonly pendingDelete = signal<User | null>(null);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly errorDetails = signal<readonly string[]>([]);
  protected readonly profileFields = [
    { key: 'displayName', label: 'Display name' },
    { key: 'givenName', label: 'Given name' },
    { key: 'familyName', label: 'Family name' },
    { key: 'pictureUri', label: 'Picture URL' },
  ] as const;

  private readonly reload = new Subject<void>();

  constructor(
    forms: NonNullableFormBuilder,
    private readonly service: UserService,
    private readonly route: ActivatedRoute,
    private readonly router: Router,
    private readonly notifications: NotificationService,
    private readonly destroyRef: DestroyRef,
  ) {
    this.form = forms.group({
      displayName: forms.control<string | null>(null),
      givenName: forms.control<string | null>(null),
      familyName: forms.control<string | null>(null),
      pictureUri: forms.control<string | null>(null),
    });
    this.credentialsForm = forms.group({ email: '', password: '' });
    this.editing = toSignal(
      route.queryParamMap.pipe(map((parameters) => parameters.get('edit') === 'true')),
      { initialValue: false },
    );
  }

  ngOnInit(): void {
    this.route.paramMap.pipe(
      switchMap((parameters) => {
        const userId = parameters.get('userId');
        this.userId.set(userId);
        this.user.set(null);
        this.credentialsForm.reset();
        this.resetForm();
        if (userId === null) {
          return EMPTY;
        }
        return this.reload.pipe(
          startWith(undefined),
          switchMap(() => {
            this.loading.set(true);
            this.clearFeedback();
            return this.service.getById(userId).pipe(
              tap((user) => {
                this.user.set(user);
                this.resetForm();
              }),
              catchError((error: unknown) => {
                this.showError(error, 'Could not load this user. Please try again.');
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
    this.reload.next();
  }

  protected resetForm(): void {
    const user = this.user();
    this.form.reset({
      displayName: user?.displayName ?? null,
      givenName: user?.givenName ?? null,
      familyName: user?.familyName ?? null,
      pictureUri: user?.pictureUri ?? null,
    });
    this.clearFeedback();
  }

  protected setEditing(editing: boolean): void {
    this.resetForm();
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: { edit: editing ? 'true' : null },
      queryParamsHandling: 'merge',
      replaceUrl: true,
    });
  }

  protected userDeleted(): void {
    this.pendingDelete.set(null);
    this.notifications.success('User deleted successfully.');
    void this.router.navigate(['/users']);
  }

  protected save(): void {
    const userId = this.userId();
    const current = this.user();
    if (this.loading() || this.saving() || this.created() || (userId !== null && current === null)) {
      return;
    }
    const profile = this.form.getRawValue();
    const operation = userId !== null && current !== null
      ? this.service.update(userId, { ...profile, userMetadata: current.userMetadata })
      : this.service.create({ ...profile, ...this.credentialsForm.getRawValue(), userMetadata: {} });
    this.saving.set(true);
    this.notifications.dismiss();
    this.clearFeedback();
    operation.pipe(
      takeUntil(this.route.paramMap.pipe(skip(1))),
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.saving.set(false)),
    ).subscribe({
      next: (user) => {
        this.user.set(user);
        this.credentialsForm.reset();
        if (userId !== null) {
          this.setEditing(false);
          this.notifications.success('User updated successfully.');
        } else {
          this.resetForm();
        }
      },
      error: (error: unknown) => this.showError(
        error,
        userId !== null
          ? 'Could not save this user. Please try again.'
          : 'Could not confirm user creation. Check the user list before submitting again.',
      ),
    });
  }

  private clearFeedback(): void {
    this.errorMessage.set(null);
    this.errorDetails.set([]);
  }

  private showError(error: unknown, fallback: string): void {
    const failure = requestErrorDetails(error, fallback);
    this.errorMessage.set(failure.message);
    this.errorDetails.set(failure.details);
  }
}
