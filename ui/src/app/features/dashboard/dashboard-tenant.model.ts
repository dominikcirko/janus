export interface DashboardTenant {
  readonly tenantId: string;
  readonly organizationId: string;
  readonly organizationName: string;
  readonly tenantName: string;
  readonly environment: 'DEVELOPMENT' | 'STAGING' | 'PRODUCTION';
  readonly role: 'OWNER' | 'ADMIN' | 'MEMBER';
}
