import { ApiError } from './api-error.model';

export interface ApiResponse<T> {
  readonly success: boolean;
  readonly message?: string;
  readonly data?: T;
  readonly error?: ApiError;
  readonly timestamp?: string;
  readonly path?: string;
}
