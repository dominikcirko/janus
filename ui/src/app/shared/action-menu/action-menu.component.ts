import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  input,
  signal,
  viewChild,
} from '@angular/core';
import { IconComponent } from '../icon/icon.component';

const MENU_GAP = 4;

@Component({
  selector: 'janus-action-menu',
  imports: [IconComponent],
  templateUrl: './action-menu.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'inline-flex', '(window:resize)': 'close()' },
})
export class ActionMenuComponent {
  readonly menuId = input.required<string>();
  readonly label = input.required<string>();
  readonly disabled = input(false);

  protected readonly top = signal(0);
  protected readonly left = signal(0);
  protected readonly open = signal(false);

  private readonly trigger = viewChild.required<ElementRef<HTMLButtonElement>>('trigger');
  private readonly panel = viewChild.required<ElementRef<HTMLDivElement>>('panel');
  private readonly closeOnScroll = () => this.close();

  constructor(destroyRef: DestroyRef) {
    destroyRef.onDestroy(() => document.removeEventListener('scroll', this.closeOnScroll, true));
  }

  protected toggle(event: Event): void {
    event.preventDefault();
    const panel = this.panel().nativeElement;
    if (panel.matches(':popover-open')) {
      this.close();
      return;
    }
    panel.showPopover({ source: this.trigger().nativeElement });
    const trigger = this.trigger().nativeElement.getBoundingClientRect();
    const bounds = panel.getBoundingClientRect();
    this.left.set(Math.max(MENU_GAP, trigger.right - bounds.width));
    this.top.set(trigger.bottom + MENU_GAP + bounds.height <= window.innerHeight
      ? trigger.bottom + MENU_GAP
      : Math.max(MENU_GAP, trigger.top - bounds.height - MENU_GAP));
  }

  protected close(): void {
    const panel = this.panel().nativeElement;
    if (panel.matches(':popover-open')) {
      panel.hidePopover();
    }
  }

  protected visibilityChanged(): void {
    const open = this.panel().nativeElement.matches(':popover-open');
    this.open.set(open);
    if (open) {
      document.addEventListener('scroll', this.closeOnScroll, true);
    } else {
      document.removeEventListener('scroll', this.closeOnScroll, true);
    }
  }
}
