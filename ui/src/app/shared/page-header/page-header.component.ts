import { ChangeDetectionStrategy, Component, input } from '@angular/core';

@Component({
  selector: 'janus-page-header',
  templateUrl: './page-header.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'mb-8 block' },
})
export class PageHeaderComponent {
  readonly heading = input.required<string>();
  readonly description = input<string | null>(null);
}
