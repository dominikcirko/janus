import { ChangeDetectionStrategy, Component, input, model, output } from '@angular/core';
import { ButtonDirective } from '../button/button.directive';
import { IconComponent } from '../icon/icon.component';
import { InputDirective } from '../input/input.directive';

@Component({
  selector: 'janus-search-input',
  imports: [ButtonDirective, IconComponent, InputDirective],
  templateUrl: './search-input.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
})
export class SearchInputComponent {
  readonly inputId = input.required<string>();
  readonly label = input.required<string>();
  readonly placeholder = input('');
  readonly disabled = input(false);
  readonly query = model('');
  readonly submitted = output<string>();

  protected submit(event: Event): void {
    event.preventDefault();
    if (!this.disabled()) {
      this.submitted.emit(this.query());
    }
  }
}
