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
import { memberDisplayName } from '../member-display-name';
import { Membership, MembershipScope } from '../membership.model';
import { MembershipService } from '../membership.service';

@Component({
  selector: 'janus-member-delete-dialog',
  imports: [ConfirmationDialogComponent],
  templateUrl: './member-delete-dialog.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class MemberDeleteDialogComponent {
  protected readonly displayName = memberDisplayName;
  readonly member = input.required<Membership>();
  readonly scope = input.required<MembershipScope>();
  readonly dismissed = output<void>();
  readonly deleted = output<Membership>();

  protected readonly deleting = signal(false);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly errorDetails = signal<readonly string[]>([]);
  private readonly dialog = viewChild.required(ConfirmationDialogComponent);

  constructor(
    private readonly service: MembershipService,
    private readonly destroyRef: DestroyRef,
  ) {}

  protected confirm(): void {
    if (this.deleting()) {
      return;
    }
    const member = this.member();
    this.deleting.set(true);
    this.errorMessage.set(null);
    this.errorDetails.set([]);
    this.service.delete(this.scope(), member.id).pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.deleting.set(false)),
    ).subscribe({
      next: () => {
        this.dialog().close();
        this.deleted.emit(member);
      },
      error: (error: unknown) => {
        const failure = requestErrorDetails(error, 'Could not remove this member. Please try again.');
        this.errorMessage.set(failure.message);
        this.errorDetails.set(failure.details);
      },
    });
  }
}
