import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { IconComponent } from '../icon/icon.component';

@Component({
  selector: 'janus-inline-error',
  imports: [IconComponent],
  templateUrl: './inline-error.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block', role: 'alert' },
})
export class InlineErrorComponent {
  readonly heading = input<string | null>(null);
  readonly message = input<string | null>(null);
  readonly details = input<readonly string[]>([]);
}
