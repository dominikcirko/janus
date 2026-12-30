import { ChangeDetectionStrategy, Component, computed, DestroyRef, OnInit } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { Observable } from 'rxjs';
import { AuthService } from '../../../core/auth/auth.service';
import { ButtonDirective } from '../../../shared/button/button.directive';
import { DropdownComponent } from '../../../shared/dropdown/dropdown.component';
import { EmptyStateComponent } from '../../../shared/empty-state/empty-state.component';
import { IconComponent } from '../../../shared/icon/icon.component';
import { InlineErrorComponent } from '../../../shared/inline-error/inline-error.component';
import { TENANT_NAVIGATION, WORKSPACE_NAVIGATION } from '../dashboard-navigation';
import { DashboardTenantService } from '../dashboard-tenant.service';

@Component({
  selector: 'janus-dashboard-shell',
  imports: [
    IconComponent,
    InlineErrorComponent,
    RouterLink,
    RouterLinkActive,
    RouterOutlet,
    DropdownComponent,
    ButtonDirective,
    EmptyStateComponent,
  ],
  providers: [DashboardTenantService],
  templateUrl: './dashboard-shell.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DashboardShellComponent implements OnInit {
  protected readonly workspaceNavigation = WORKSPACE_NAVIGATION;
  protected readonly tenantNavigation = TENANT_NAVIGATION;
  protected readonly tenantOptions = computed(() => this.dashboard.tenants().map((tenant) => ({
    value: tenant.tenantId,
    label: `${tenant.organizationName} / ${tenant.tenantName} (${tenant.environment})`,
  })));

  constructor(
    protected readonly dashboard: DashboardTenantService,
    private readonly auth: AuthService,
    private readonly router: Router,
    private readonly destroyRef: DestroyRef,
  ) {}

  ngOnInit(): void {
    this.reloadTenants();
  }

  protected reloadTenants(): void {
    this.observe(this.dashboard.load());
  }

  protected selectTenant(tenantId: string): void {
    this.observe(this.dashboard.select(tenantId));
  }

  private observe(operation: Observable<void>): void {
    operation.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      error: () => {
        if (!this.auth.hasSession()) {
          void this.router.navigateByUrl('/auth/login');
        }
      },
    });
  }

  protected focusContent(event: MouseEvent, content: HTMLElement): void {
    event.preventDefault();
    content.focus();
  }
}
