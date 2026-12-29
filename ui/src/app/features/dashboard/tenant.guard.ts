import { inject } from '@angular/core';
import { CanActivateChildFn, Router } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';

export const tenantGuard: CanActivateChildFn = (route) => {
  if (route.routeConfig?.path === 'dashboard' || route.routeConfig?.path === '**') {
    return true;
  }
  return inject(AuthService).activeTenantId() !== null || inject(Router).createUrlTree(['/dashboard']);
};
