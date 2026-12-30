export type MembershipRole = 'OWNER' | 'ADMIN' | 'MEMBER';
export type MembershipStatus = 'ACTIVE' | 'SUSPENDED';
export type MembershipScope = 'tenant' | 'organization';

export interface MemberAccount {
  readonly userId: string;
  readonly displayName: string | null;
  readonly email: string;
  readonly pictureUri: string | null;
}

export interface TenantMembership extends MemberAccount {
  readonly id: string;
  readonly tenantId: string;
  readonly role: MembershipRole;
  readonly status: MembershipStatus;
  readonly metadata: Readonly<Record<string, unknown>>;
}

export interface OrganizationMembership extends MemberAccount {
  readonly id: string;
  readonly organizationId: string;
  readonly role: 'OWNER' | 'ADMIN';
}

export type Membership = TenantMembership | OrganizationMembership;

export interface MembershipOwner {
  readonly id: string;
  readonly name: string;
}

export interface MembershipCreateRequest {
  readonly userId: string;
  readonly role: MembershipRole | null;
}
