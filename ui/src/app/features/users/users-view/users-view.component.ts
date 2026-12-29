import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { requestErrorDetails } from '../../../core/http/request-error';
import { ButtonDirective } from '../../../shared/button/button.directive';
import { EmptyStateComponent } from '../../../shared/empty-state/empty-state.component';
import { PageHeaderComponent } from '../../../shared/page-header/page-header.component';
import { User } from '../user.model';
import { UserService } from '../user.service';

@Component({
  selector: 'janus-users-view',
  imports: [RouterLink, PageHeaderComponent, EmptyStateComponent, ButtonDirective],
  templateUrl: './users-view.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class UsersViewComponent implements OnInit {
  protected readonly users = signal<readonly User[] | null>(null);
  protected readonly loading = signal(false);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly errorDetails = signal<readonly string[]>([]);

  constructor(
    private readonly service: UserService,
    private readonly destroyRef: DestroyRef,
  ) {}

  ngOnInit(): void {
    this.load();
  }

  protected load(): void {
    if (this.loading()) {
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
}
