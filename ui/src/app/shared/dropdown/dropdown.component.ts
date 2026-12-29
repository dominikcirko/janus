import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  ElementRef,
  input,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { DropdownOption } from './dropdown.model';

@Component({
  selector: 'janus-dropdown',
  templateUrl: './dropdown.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: {
    class: 'relative block',
    '(document:pointerdown)': 'closeOutside($event)',
    '(focusout)': 'closeOnBlur($event)',
    '(keydown.escape)': 'closeWithKeyboard($event)',
  },
})
export class DropdownComponent<T> {
  readonly inputId = input.required<string>();
  readonly label = input.required<string>();
  readonly options = input.required<readonly DropdownOption<T>[]>();
  readonly placeholder = input('Select an option');
  readonly multiple = input(false);
  readonly disabled = input(false);
  readonly value = input<T | null>(null);
  readonly values = input<readonly T[] | null>(null);
  readonly valueChange = output<T>();
  readonly valuesChange = output<readonly T[]>();

  protected readonly open = signal(false);
  protected readonly summary = computed(() => {
    if (!this.multiple()) {
      return this.options().find((option) => Object.is(option.value, this.value()))?.label
        ?? this.placeholder();
    }
    const selected = this.values();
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
    const selected = this.values() ?? [];
    this.valuesChange.emit(checked ? [...selected, value] : selected.filter((item) => item !== value));
  }

  protected choose(value: T): void {
    this.valueChange.emit(value);
    this.open.set(false);
    this.trigger().nativeElement.focus();
  }

  protected isSelected(value: T): boolean {
    return this.multiple()
      ? this.values()?.includes(value) ?? false
      : Object.is(this.value(), value);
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
