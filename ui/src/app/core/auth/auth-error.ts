import { HttpErrorResponse, HttpStatusCode } from '@angular/common/http';

export function authenticationErrorMessage(error: unknown): string {
  if (error instanceof HttpErrorResponse) {
    if (error.status === 0) {
      return 'Could not reach Janus. Please try again.';
    }
    if (error.status === HttpStatusCode.TooManyRequests) {
      return 'Too many sign-in attempts. Please wait before trying again.';
    }
    if (error.status >= HttpStatusCode.InternalServerError) {
      return 'Janus could not complete the request. Please try again.';
    }
    const body: unknown = error.error;
    if (body !== null && typeof body === 'object' && 'error' in body) {
      if (
        typeof body.error === 'object' &&
        body.error !== null &&
        'message' in body.error &&
        typeof body.error.message === 'string'
      ) {
        return body.error.message;
      }
      if ('error_description' in body && typeof body.error_description === 'string') {
        return body.error_description;
      }
    }
    if (error.status === HttpStatusCode.Forbidden) {
      return 'Email or password is incorrect.';
    }
  } else if (error instanceof Error) {
    return error.message;
  }
  return 'Sign-in could not be completed. Please start again.';
}
