import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { EmptyStateComponent } from '../empty-state/empty-state.component';
import { IconName } from '../icon/icon.model';
import { PageHeaderComponent } from '../page-header/page-header.component';

@Component({
  selector: 'janus-feature-placeholder',
  imports: [EmptyStateComponent, PageHeaderComponent],
  templateUrl: './feature-placeholder.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class FeaturePlaceholderComponent {
  readonly heading = input.required<string>();
  readonly description = input.required<string>();
  readonly icon = input.required<IconName>();
  readonly message = input<string>();

  protected readonly placeholderMessage = computed(
    () => this.message() ?? 'This section is not available yet.',
  );
}
