import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  ElementRef,
  input,
  model,
  signal,
  viewChild,
} from '@angular/core';
import { DropdownOption } from './dropdown.model';

@Component({
  selector: 'janus-multi-select-dropdown',
  templateUrl: './multi-select-dropdown.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: {
    class: 'relative block',
    '(document:pointerdown)': 'closeOutside($event)',
    '(focusout)': 'closeOnBlur($event)',
    '(keydown.escape)': 'closeWithKeyboard($event)',
  },
})
export class MultiSelectDropdownComponent<T extends string> {
  readonly inputId = input.required<string>();
  readonly label = input.required<string>();
  readonly options = input.required<readonly DropdownOption<T>[]>();
  readonly placeholder = input('Select options');
  readonly disabled = input(false);
  readonly value = model<readonly T[] | null>(null);

  protected readonly open = signal(false);
  protected readonly summary = computed(() => {
    const selected = this.value();
    if (selected === null) {
      return this.placeholder();
    }
    return this.options()
      .filter((option) => selected.includes(option.value))
      .map((option) => option.label)
      .join(', ') || 'None selected';
  });

  private readonly trigger = viewChild.required<ElementRef<HTMLButtonElement>>('trigger');

  constructor(private readonly element: ElementRef<HTMLElement>) {
    effect(() => {
      if (this.disabled()) {
        this.open.set(false);
      }
    });
  }

  protected toggle(value: T, checked: boolean): void {
    const selected = this.value() ?? [];
    this.value.set(checked ? [...selected, value] : selected.filter((item) => item !== value));
  }

  protected closeOutside(event: PointerEvent): void {
    if (event.target instanceof Node && !this.element.nativeElement.contains(event.target)) {
      this.open.set(false);
    }
  }

  protected closeOnBlur(event: FocusEvent): void {
    if (!(event.relatedTarget instanceof Node) || !this.element.nativeElement.contains(event.relatedTarget)) {
      this.open.set(false);
    }
  }

  protected closeWithKeyboard(event: Event): void {
    if (this.open()) {
      this.open.set(false);
      this.trigger().nativeElement.focus();
      event.preventDefault();
      event.stopPropagation();
    }
  }
}
