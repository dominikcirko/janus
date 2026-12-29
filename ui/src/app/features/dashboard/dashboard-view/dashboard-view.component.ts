import { ChangeDetectionStrategy, Component } from '@angular/core';
import { PageHeaderComponent } from '../../../shared/page-header/page-header.component';
import { DashboardTenantService } from '../dashboard-tenant.service';

@Component({
  selector: 'janus-dashboard-view',
  imports: [PageHeaderComponent],
  templateUrl: './dashboard-view.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DashboardViewComponent {
  constructor(protected readonly dashboard: DashboardTenantService) {}
}
