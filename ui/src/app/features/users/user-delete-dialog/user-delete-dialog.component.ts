import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  input,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs';
import { requestErrorDetails } from '../../../core/http/request-error';
import { ConfirmationDialogComponent } from '../../../shared/confirmation-dialog/confirmation-dialog.component';
import { User } from '../user.model';
import { UserService } from '../user.service';

@Component({
  selector: 'janus-user-delete-dialog',
  imports: [ConfirmationDialogComponent],
  templateUrl: './user-delete-dialog.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class UserDeleteDialogComponent {
  readonly user = input.required<User>();
  readonly dismissed = output<void>();
  readonly deleted = output<User>();

  protected readonly deleting = signal(false);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly errorDetails = signal<readonly string[]>([]);

  private readonly dialog = viewChild.required(ConfirmationDialogComponent);

  constructor(
    private readonly service: UserService,
    private readonly destroyRef: DestroyRef,
  ) {}

  protected confirm(): void {
    if (this.deleting()) {
      return;
    }
    const user = this.user();
    this.deleting.set(true);
    this.errorMessage.set(null);
    this.errorDetails.set([]);
    this.service.delete(user.id).pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.deleting.set(false)),
    ).subscribe({
      next: () => {
        this.dialog().close();
        this.deleted.emit(user);
      },
      error: (error: unknown) => {
        const failure = requestErrorDetails(error, 'Could not delete this user. Please try again.');
        this.errorMessage.set(failure.message);
        this.errorDetails.set(failure.details);
      },
    });
  }
}
