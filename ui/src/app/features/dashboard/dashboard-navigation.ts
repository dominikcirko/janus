import { DashboardNavigationItem } from './dashboard-navigation.model';

export const WORKSPACE_NAVIGATION: readonly DashboardNavigationItem[] = [
  { label: 'Dashboard', path: '/dashboard', icon: 'tenants' },
  { label: 'Organization', path: '/organizations', icon: 'organizations' },
  { label: 'Tenants', path: '/tenants', icon: 'tenants' },
];

export const tenantNavigation = (tenantId: string): readonly DashboardNavigationItem[] => [
  { label: 'Applications', path: '/applications', icon: 'applications' },
  { label: 'Users', path: '/users', icon: 'users' },
  { label: 'Members', path: `/tenants/${tenantId}/members`, icon: 'members' },
  { label: 'Logs', path: '/logs', icon: 'logs' },
  { label: 'Settings', path: '/settings', icon: 'settings' },
];
