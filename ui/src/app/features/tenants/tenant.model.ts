export type TenantEnvironment = 'DEVELOPMENT' | 'STAGING' | 'PRODUCTION';

export interface Tenant {
  readonly id: string;
  readonly organizationId: string;
  readonly name: string;
  readonly slug: string;
  readonly environment: TenantEnvironment;
  readonly status: 'ACTIVE' | 'SUSPENDED';
  readonly issuer: string;
}

export interface TenantUpdateRequest {
  readonly name: string;
  readonly slug: string;
  readonly environment: TenantEnvironment | null;
}

export interface TenantCreateRequest extends TenantUpdateRequest {
  readonly issuer: string;
}
