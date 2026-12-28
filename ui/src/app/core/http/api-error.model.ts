export interface ApiError {
  readonly errorCode: string;
  readonly message: string;
  readonly statusCode: number;
  readonly details?: readonly string[];
  readonly suggestions?: readonly string[];
  readonly debugMessage?: string;
}
