import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  input,
  output,
  viewChild,
} from '@angular/core';
import { ButtonDirective } from '../button/button.directive';
import { InlineErrorComponent } from '../inline-error/inline-error.component';

@Component({
  selector: 'janus-confirmation-dialog',
  imports: [ButtonDirective, InlineErrorComponent],
  templateUrl: './confirmation-dialog.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ConfirmationDialogComponent {
  readonly dialogId = input.required<string>();
  readonly heading = input.required<string>();
  readonly description = input.required<string>();
  readonly confirmLabel = input.required<string>();
  readonly busyLabel = input('Deleting…');
  readonly busy = input(false);
  readonly errorMessage = input<string | null>(null);
  readonly errorDetails = input<readonly string[]>([]);
  readonly confirmed = output<void>();
  readonly dismissed = output<void>();

  private readonly dialog = viewChild.required<ElementRef<HTMLDialogElement>>('dialog');

  constructor() {
    afterNextRender(() => this.dialog().nativeElement.showModal());
  }

  close(): void {
    this.dialog().nativeElement.close();
  }

  protected cancel(event?: Event): void {
    event?.preventDefault();
    if (!this.busy()) {
      this.close();
    }
  }
}
