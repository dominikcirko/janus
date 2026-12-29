import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { IconComponent } from '../../../shared/icon/icon.component';
import { TENANT_NAVIGATION, WORKSPACE_NAVIGATION } from '../dashboard-navigation';

@Component({
  selector: 'janus-dashboard-shell',
  imports: [IconComponent, RouterLink, RouterLinkActive, RouterOutlet],
  templateUrl: './dashboard-shell.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DashboardShellComponent {
  protected readonly workspaceNavigation = WORKSPACE_NAVIGATION;
  protected readonly tenantNavigation = TENANT_NAVIGATION;

  protected focusContent(event: MouseEvent, content: HTMLElement): void {
    event.preventDefault();
    content.focus();
  }
}
