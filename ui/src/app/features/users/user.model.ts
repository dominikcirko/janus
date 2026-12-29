export type UserStatus = 'PENDING_ACTIVATION' | 'ACTIVE' | 'SUSPENDED' | 'DISABLED';

export interface User {
  readonly id: string;
  readonly status: UserStatus;
  readonly email: string;
  readonly emailVerified: boolean;
  readonly displayName: string | null;
  readonly givenName: string | null;
  readonly familyName: string | null;
  readonly pictureUri: string | null;
  readonly userMetadata: Readonly<Record<string, unknown>>;
  readonly systemMetadata: Readonly<Record<string, unknown>>;
}

export interface UserUpdateRequest {
  readonly displayName: string | null;
  readonly givenName: string | null;
  readonly familyName: string | null;
  readonly pictureUri: string | null;
  readonly userMetadata: Readonly<Record<string, unknown>>;
}

export interface UserCreateRequest extends UserUpdateRequest {
  readonly email: string;
  readonly password: string;
}
