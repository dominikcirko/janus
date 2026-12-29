import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  input,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs';
import { requestErrorDetails } from '../../../core/http/request-error';
import { ButtonDirective } from '../../../shared/button/button.directive';
import { User } from '../user.model';
import { UserService } from '../user.service';

@Component({
  selector: 'janus-user-delete-dialog',
  imports: [ButtonDirective],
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

  private readonly dialog = viewChild.required<ElementRef<HTMLDialogElement>>('dialog');

  constructor(
    private readonly service: UserService,
    private readonly destroyRef: DestroyRef,
  ) {
    afterNextRender(() => this.dialog().nativeElement.showModal());
  }

  protected cancel(event?: Event): void {
    event?.preventDefault();
    if (!this.deleting()) {
      this.dialog().nativeElement.close();
    }
  }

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
        this.dialog().nativeElement.close();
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
