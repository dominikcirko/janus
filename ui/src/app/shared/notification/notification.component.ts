import { ChangeDetectionStrategy, Component } from '@angular/core';
import { IconComponent } from '../icon/icon.component';
import { NotificationService } from './notification.service';

@Component({
  selector: 'janus-notification',
  imports: [IconComponent],
  templateUrl: './notification.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { role: 'status', 'aria-live': 'polite', 'aria-atomic': 'true' },
})
export class NotificationComponent {
  constructor(protected readonly notifications: NotificationService) {}
}
