export interface Organization {
  readonly id: string;
  readonly name: string;
  readonly slug: string;
  readonly status: 'ACTIVE' | 'SUSPENDED';
}

export interface OrganizationInput {
  readonly name: string;
  readonly slug: string;
}
