export type MembershipRole = 'OWNER' | 'ADMIN' | 'MEMBER';
export type MembershipStatus = 'ACTIVE' | 'SUSPENDED';

export interface MemberAccount {
  readonly userId: string;
  readonly displayName: string | null;
  readonly email: string;
  readonly pictureUri: string | null;
}

export interface Membership extends MemberAccount {
  readonly id: string;
  readonly tenantId: string;
  readonly role: MembershipRole;
  readonly status: MembershipStatus;
  readonly metadata: Readonly<Record<string, unknown>>;
}

export interface MembershipUpdateRequest {
  readonly role: MembershipRole | null;
  readonly metadata: Readonly<Record<string, unknown>>;
}

export interface MembershipCreateRequest extends MembershipUpdateRequest {
  readonly userId: string;
}
