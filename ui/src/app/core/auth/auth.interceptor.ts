import { HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { SKIP_AUTH_INTERCEPTOR } from './auth-context';
import { AuthService } from './auth.service';
import { authenticatedRequest } from './authenticated-request';

const PUBLIC_PATHS = new Set([
  '/api/v1/dashboard/login',
  '/api/v1/organizations/register',
  '/api/v1/users/register',
]);

export const authInterceptor: HttpInterceptorFn = (request, next) => {
  if (request.context.get(SKIP_AUTH_INTERCEPTOR)) {
    return next(request);
  }
  const url = new URL(request.url, window.location.origin);
  if (
    url.origin !== window.location.origin ||
    !url.pathname.startsWith('/api/') ||
    PUBLIC_PATHS.has(url.pathname)
  ) {
    return next(request);
  }

  return authenticatedRequest(
    inject(AuthService),
    inject(Router),
    (token) => next(request.clone({ setHeaders: { Authorization: `Bearer ${token}` } })),
  );
};
