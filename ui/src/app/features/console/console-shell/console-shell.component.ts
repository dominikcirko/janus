import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { IconComponent } from '../../../shared/icon/icon.component';
import { TENANT_NAVIGATION, WORKSPACE_NAVIGATION } from '../console-navigation';

@Component({
  selector: 'janus-console-shell',
  imports: [IconComponent, RouterLink, RouterLinkActive, RouterOutlet],
  templateUrl: './console-shell.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ConsoleShellComponent {
  protected readonly workspaceNavigation = WORKSPACE_NAVIGATION;
  protected readonly tenantNavigation = TENANT_NAVIGATION;

  protected focusContent(event: MouseEvent, content: HTMLElement): void {
    event.preventDefault();
    content.focus();
  }
}
