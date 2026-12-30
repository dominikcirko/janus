import { inject } from '@angular/core';
import { CanActivateChildFn, Router } from '@angular/router';
import { catchError, map, of } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { DashboardTenantService } from './dashboard-tenant.service';

export const tenantGuard: CanActivateChildFn = (route) => {
  if (route.routeConfig?.path === 'dashboard' || route.routeConfig?.path === '**') {
    return true;
  }
  const auth = inject(AuthService);
  const router = inject(Router);
  const tenantId = route.paramMap.get('tenantId');
  if (tenantId && auth.activeTenantId() !== tenantId) {
    return inject(DashboardTenantService).select(tenantId).pipe(
      map(() => auth.activeTenantId() === tenantId || router.createUrlTree(['/dashboard'])),
      catchError(() => of(router.createUrlTree([auth.hasSession() ? '/dashboard' : '/auth/login']))),
    );
  }
  return auth.activeTenantId() !== null || router.createUrlTree(['/dashboard']);
};
