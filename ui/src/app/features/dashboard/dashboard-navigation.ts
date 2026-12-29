import { DashboardNavigationItem } from './dashboard-navigation.model';

export const WORKSPACE_NAVIGATION: readonly DashboardNavigationItem[] = [
  { label: 'Dashboard', path: '/dashboard', icon: 'tenants' },
  { label: 'Organizations', path: '/organizations', icon: 'organizations' },
  { label: 'Tenants', path: '/tenants', icon: 'tenants' },
];

export const TENANT_NAVIGATION: readonly DashboardNavigationItem[] = [
  { label: 'Applications', path: '/applications', icon: 'applications' },
  { label: 'Users', path: '/users', icon: 'users' },
  { label: 'Members', path: '/members', icon: 'members' },
  { label: 'Logs', path: '/logs', icon: 'logs' },
  { label: 'Settings', path: '/settings', icon: 'settings' },
];
