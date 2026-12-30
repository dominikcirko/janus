import {
  ChangeDetectionStrategy,
  Component,
  computed,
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
import { Tenant } from '../tenant.model';
import { TenantService } from '../tenant.service';

@Component({
  selector: 'janus-tenant-delete-dialog',
  imports: [ConfirmationDialogComponent],
  templateUrl: './tenant-delete-dialog.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class TenantDeleteDialogComponent {
  readonly tenant = input.required<Tenant>();
  readonly selected = input(false);
  readonly dismissed = output<void>();
  readonly deleted = output<Tenant>();

  protected readonly deleting = signal(false);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly errorDetails = signal<readonly string[]>([]);
  protected readonly description = computed(() =>
    `This permanently deletes ${this.tenant().name}.` + (this.selected()
      ? ' You will return to sign-in because this is the selected tenant.'
      : ''),
  );

  private readonly dialog = viewChild.required(ConfirmationDialogComponent);

  constructor(
    private readonly service: TenantService,
    private readonly destroyRef: DestroyRef,
  ) {}

  protected confirm(): void {
    if (this.deleting()) {
      return;
    }
    const tenant = this.tenant();
    this.deleting.set(true);
    this.errorMessage.set(null);
    this.errorDetails.set([]);
    this.service.delete(tenant.id).pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.deleting.set(false)),
    ).subscribe({
      next: () => {
        this.dialog().close();
        this.deleted.emit(tenant);
      },
      error: (error: unknown) => {
        const failure = requestErrorDetails(error, 'Could not delete this tenant. Please try again.');
        this.errorMessage.set(failure.message);
        this.errorDetails.set(failure.details);
      },
    });
  }
}
