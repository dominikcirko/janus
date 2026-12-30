import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { catchError, EMPTY, finalize, startWith, Subject, switchMap, timer } from 'rxjs';
import { requestErrorDetails } from '../../../core/http/request-error';
import { ActionMenuComponent } from '../../../shared/action-menu/action-menu.component';
import { AvatarComponent } from '../../../shared/avatar/avatar.component';
import { ButtonDirective } from '../../../shared/button/button.directive';
import { EmptyStateComponent } from '../../../shared/empty-state/empty-state.component';
import { InlineErrorComponent } from '../../../shared/inline-error/inline-error.component';
import { NotificationService } from '../../../shared/notification/notification.service';
import { PageHeaderComponent } from '../../../shared/page-header/page-header.component';
import { SEARCH_DELAY_MS } from '../../../shared/search-input/search-delay';
import { SearchInputComponent } from '../../../shared/search-input/search-input.component';
import { UserDeleteDialogComponent } from '../user-delete-dialog/user-delete-dialog.component';
import { userDisplayName } from '../user-display-name';
import { User } from '../user.model';
import { UserService } from '../user.service';

@Component({
  selector: 'janus-users-view',
  imports: [
    RouterLink,
    PageHeaderComponent,
    SearchInputComponent,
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
  protected readonly query = signal('');
  private readonly searches = new Subject<{ query: string; delay: number }>();

  constructor(
    private readonly service: UserService,
    private readonly notifications: NotificationService,
    private readonly destroyRef: DestroyRef,
  ) {}

  ngOnInit(): void {
    this.searches.pipe(
      startWith({ query: '', delay: 0 }),
      switchMap(({ query, delay }) => {
        this.users.set(null);
        this.errorMessage.set(null);
        this.errorDetails.set([]);
        this.loading.set(true);
        return timer(delay).pipe(
          switchMap(() => this.service.getAll(query)),
          catchError((error: unknown) => {
            const failure = requestErrorDetails(error, 'Could not load users. Please try again.');
            this.errorMessage.set(failure.message);
            this.errorDetails.set(failure.details);
            return EMPTY;
          }),
          finalize(() => this.loading.set(false)),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe((users) => this.users.set(users));
  }

  protected search(query: string): void {
    this.query.set(query);
    this.searches.next({ query, delay: query ? SEARCH_DELAY_MS : 0 });
  }

  protected load(): void {
    this.searches.next({ query: this.query(), delay: 0 });
  }

  protected userDeleted(user: User): void {
    this.pendingDelete.set(null);
    this.users.update((users) => users?.filter((item) => item.id !== user.id) ?? null);
    this.notifications.success('User deleted successfully.');
  }
}
