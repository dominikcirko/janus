import { HttpErrorResponse } from '@angular/common/http';

export function requestErrorDetails(
  error: unknown,
  fallback: string,
): { message: string; details: readonly string[] } {
  if (!(error instanceof HttpErrorResponse)) {
    return { message: error instanceof Error ? error.message : fallback, details: [] };
  }

  const body: unknown = error.error;
  if (body && typeof body === 'object') {
    if ('error' in body && body.error && typeof body.error === 'object') {
      const apiError = body.error;
      return {
        message:
          'message' in apiError && typeof apiError.message === 'string' ? apiError.message : fallback,
        details:
          'details' in apiError && Array.isArray(apiError.details)
            ? apiError.details.filter((detail): detail is string => typeof detail === 'string')
            : [],
      };
    }
    if ('error_description' in body && typeof body.error_description === 'string') {
      return { message: body.error_description, details: [] };
    }
  }
  return { message: fallback, details: [] };
}
