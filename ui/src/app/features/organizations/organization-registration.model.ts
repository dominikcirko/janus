export interface OrganizationRegistrationDetails {
  readonly organizationName: string;
  readonly organizationSlug: string;
  readonly tenantName: string;
  readonly tenantSlug: string;
  readonly email: string;
  readonly password: string;
  readonly displayName: string | null;
}

export interface OrganizationRegistrationRequest extends OrganizationRegistrationDetails {
  readonly requestId: string;
}

export interface OrganizationRegistrationResponse {
  readonly organizationId: string;
  readonly tenantId: string;
  readonly ownerId: string;
  readonly clientId: string;
  readonly issuer: string;
}
