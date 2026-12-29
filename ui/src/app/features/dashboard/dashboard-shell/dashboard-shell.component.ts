import { ChangeDetectionStrategy, Component, DestroyRef, effect, OnInit } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { Observable } from 'rxjs';
import { AuthService } from '../../../core/auth/auth.service';
import { ButtonDirective } from '../../../shared/button/button.directive';
import { EmptyStateComponent } from '../../../shared/empty-state/empty-state.component';
import { IconComponent } from '../../../shared/icon/icon.component';
import { InputDirective } from '../../../shared/input/input.directive';
import { TENANT_NAVIGATION, WORKSPACE_NAVIGATION } from '../dashboard-navigation';
import { DashboardTenantService } from '../dashboard-tenant.service';

@Component({
  selector: 'janus-dashboard-shell',
  imports: [
    IconComponent,
    RouterLink,
    RouterLinkActive,
    RouterOutlet,
    ReactiveFormsModule,
    InputDirective,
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
  protected readonly tenantControl = new FormControl('', { nonNullable: true });

  constructor(
    protected readonly dashboard: DashboardTenantService,
    private readonly auth: AuthService,
    private readonly router: Router,
    private readonly destroyRef: DestroyRef,
  ) {
    effect(() => {
      this.tenantControl.setValue(this.dashboard.activeTenant()?.tenantId ?? '', { emitEvent: false });
      if (
        this.dashboard.loading() || this.dashboard.switching() ||
        !this.dashboard.tenants().length || this.dashboard.loadError()
      ) {
        this.tenantControl.disable({ emitEvent: false });
      } else {
        this.tenantControl.enable({ emitEvent: false });
      }
    });
    this.tenantControl.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe((tenantId) => {
      this.tenantControl.setValue(this.dashboard.activeTenant()?.tenantId ?? '', { emitEvent: false });
      this.observe(this.dashboard.select(tenantId));
    });
  }

  ngOnInit(): void {
    this.reloadTenants();
  }

  protected reloadTenants(): void {
    this.observe(this.dashboard.load());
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
