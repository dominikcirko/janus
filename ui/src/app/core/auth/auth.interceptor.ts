import { HttpErrorResponse, HttpInterceptorFn, HttpStatusCode } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, switchMap, tap, throwError } from 'rxjs';
import { SKIP_AUTH_INTERCEPTOR } from './auth-context';
import { AuthService } from './auth.service';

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

  const auth = inject(AuthService);
  const router = inject(Router);
  const contextId = auth.sessionContext();
  const requireLogin = (error: unknown) => {
    if (!auth.hasSession()) {
      void router.navigate(['/auth/login']);
    }
    return throwError(() => error);
  };
  return auth.accessToken().pipe(
    catchError(requireLogin),
    switchMap((token) => {
      auth.assertSessionContext(contextId);
      return next(request.clone({ setHeaders: { Authorization: `Bearer ${token}` } })).pipe(
        tap(() => auth.assertSessionContext(contextId)),
        catchError((error: unknown) => {
          if (!(error instanceof HttpErrorResponse) || error.status !== HttpStatusCode.Unauthorized) {
            return throwError(() => error);
          }
          return auth.tokenAfterRejection(token, contextId).pipe(
            catchError(requireLogin),
            switchMap((replacement) =>
              next(request.clone({ setHeaders: { Authorization: `Bearer ${replacement}` } })).pipe(
                tap(() => auth.assertSessionContext(contextId)),
                catchError((retryError: unknown) => {
                  if (
                    retryError instanceof HttpErrorResponse &&
                    retryError.status === HttpStatusCode.Unauthorized
                  ) {
                    auth.rejectToken(replacement);
                    return requireLogin(retryError);
                  }
                  return throwError(() => retryError);
                }),
              ),
            ),
          );
        }),
      );
    }),
  );
};
