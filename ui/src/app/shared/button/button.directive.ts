import { computed, Directive, input } from '@angular/core';
import { ButtonVariant } from './button.model';

const BASE_CLASSES =
  'inline-flex min-h-10 items-center justify-center gap-2 rounded-control border px-4 py-2 ' +
  'text-sm font-semibold transition-colors motion-reduce:transition-none ' +
  'disabled:cursor-not-allowed disabled:opacity-50';

const VARIANT_CLASSES: Record<ButtonVariant, string> = {
  primary: 'border-action bg-action text-on-action enabled:hover:bg-action-hover',
  secondary: 'border-border bg-surface text-content enabled:hover:bg-surface-muted',
  text: 'border-transparent bg-transparent text-link enabled:hover:text-link-hover',
};

@Directive({
  selector: 'button[janusButton]',
  host: { '[class]': 'classes()' },
})
export class ButtonDirective {
  readonly variant = input<ButtonVariant>('primary');

  protected readonly classes = computed(() => `${BASE_CLASSES} ${VARIANT_CLASSES[this.variant()]}`);
}
