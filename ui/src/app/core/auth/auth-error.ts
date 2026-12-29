import { HttpErrorResponse, HttpStatusCode } from '@angular/common/http';
import { requestErrorDetails } from '../http/request-error';

export function authenticationErrorMessage(error: unknown): string {
  let fallback = 'Sign-in could not be completed. Please start again.';
  if (error instanceof HttpErrorResponse) {
    if (error.status === 0) {
      fallback = 'Could not reach Janus. Please try again.';
    } else if (error.status === HttpStatusCode.TooManyRequests) {
      fallback = 'Too many sign-in attempts. Please wait before trying again.';
    } else if (error.status >= HttpStatusCode.InternalServerError) {
      fallback = 'Janus could not complete the request. Please try again.';
    } else if (error.status === HttpStatusCode.Forbidden) {
      fallback = 'Email or password is incorrect.';
    }
  }
  return requestErrorDetails(error, fallback).message;
}
