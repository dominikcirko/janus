import { HttpErrorResponse, HttpStatusCode } from '@angular/common/http';
import { Router } from '@angular/router';
import { catchError, Observable, switchMap, tap, throwError } from 'rxjs';
import { AuthService } from './auth.service';

export function authenticatedRequest<T>(
  auth: AuthService,
  router: Router,
  send: (token: string) => Observable<T>,
): Observable<T> {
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
      return send(token).pipe(
        tap(() => auth.assertSessionContext(contextId)),
        catchError((error: unknown) => {
          if (!(error instanceof HttpErrorResponse) || error.status !== HttpStatusCode.Unauthorized) {
            return throwError(() => error);
          }
          return auth.tokenAfterRejection(token, contextId).pipe(
            catchError(requireLogin),
            switchMap((replacement) => send(replacement).pipe(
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
            )),
          );
        }),
      );
    }),
  );
}
