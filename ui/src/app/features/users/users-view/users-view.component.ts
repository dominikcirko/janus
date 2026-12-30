import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { requestErrorDetails } from '../../../core/http/request-error';
import { ActionMenuComponent } from '../../../shared/action-menu/action-menu.component';
import { AvatarComponent } from '../../../shared/avatar/avatar.component';
import { ButtonDirective } from '../../../shared/button/button.directive';
import { EmptyStateComponent } from '../../../shared/empty-state/empty-state.component';
import { InlineErrorComponent } from '../../../shared/inline-error/inline-error.component';
import { NotificationService } from '../../../shared/notification/notification.service';
import { PageHeaderComponent } from '../../../shared/page-header/page-header.component';
import { UserDeleteDialogComponent } from '../user-delete-dialog/user-delete-dialog.component';
import { userDisplayName } from '../user-display-name';
import { User } from '../user.model';
import { UserService } from '../user.service';

@Component({
  selector: 'janus-users-view',
  imports: [
    RouterLink,
    PageHeaderComponent,
    EmptyStateComponent,
    InlineErrorComponent,
    ButtonDirective,
    AvatarComponent,
    ActionMenuComponent,
    UserDeleteDialogComponent,
  ],
  templateUrl: './users-view.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class UsersViewComponent implements OnInit {
  protected readonly displayName = userDisplayName;
  protected readonly users = signal<readonly User[] | null>(null);
  protected readonly loading = signal(false);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly errorDetails = signal<readonly string[]>([]);
  protected readonly pendingDelete = signal<User | null>(null);

  constructor(
    private readonly service: UserService,
    private readonly notifications: NotificationService,
    private readonly destroyRef: DestroyRef,
  ) {}

  ngOnInit(): void {
    this.load();
  }

  protected load(): void {
    if (this.loading() || this.pendingDelete()) {
      return;
    }
    this.users.set(null);
    this.errorMessage.set(null);
    this.errorDetails.set([]);
    this.loading.set(true);
    this.service.getAll().pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.loading.set(false)),
    ).subscribe({
      next: (users) => this.users.set(users),
      error: (error: unknown) => {
        const failure = requestErrorDetails(error, 'Could not load users. Please try again.');
        this.errorMessage.set(failure.message);
        this.errorDetails.set(failure.details);
      },
    });
  }

  protected userDeleted(user: User): void {
    this.pendingDelete.set(null);
    this.users.update((users) => users?.filter((item) => item.id !== user.id) ?? null);
    this.notifications.success('User deleted successfully.');
  }
}
