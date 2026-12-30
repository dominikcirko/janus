import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { IconComponent } from '../icon/icon.component';
import { IconName } from '../icon/icon.model';

@Component({
  selector: 'janus-empty-state',
  imports: [IconComponent],
  templateUrl: './empty-state.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
})
export class EmptyStateComponent {
  readonly heading = input.required<string>();
  readonly description = input<string | null>(null);
  readonly icon = input.required<IconName>();
}
