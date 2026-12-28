import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { ButtonDirective } from '../button/button.directive';
import { IconComponent } from '../icon/icon.component';

@Component({
  selector: 'janus-page-nav',
  imports: [ButtonDirective, IconComponent],
  templateUrl: './page-nav.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
})
export class PageNavComponent {
  readonly page = input.required<number>();
  readonly hasNext = input.required<boolean>();
  readonly disabled = input(false);
  readonly pageChange = output<number>();

  protected readonly firstPage = 0;
  protected readonly pageStep = 1;
  protected readonly displayPage = computed(() => this.page() + this.pageStep);
}
