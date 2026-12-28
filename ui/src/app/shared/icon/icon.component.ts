import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { IconName } from './icon.model';

@Component({
  selector: 'janus-icon',
  templateUrl: './icon.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: {
    class: 'inline-flex shrink-0 align-middle',
    'aria-hidden': 'true',
  },
})
export class IconComponent {
  readonly name = input.required<IconName>();
}
