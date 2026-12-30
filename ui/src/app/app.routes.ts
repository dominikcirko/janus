import { Routes } from '@angular/router';
import { authGuard } from './core/auth/auth.guard';
import { tenantGuard } from './features/dashboard/tenant.guard';
import { DashboardTenantService } from './features/dashboard/dashboard-tenant.service';

const loadFeaturePlaceholder = () =>
  import('./shared/feature-placeholder/feature-placeholder.component').then(
    (component) => component.FeaturePlaceholderComponent,
  );

export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'auth/register' },
  {
    path: 'auth/register',
    title: 'Create organization | Janus',
    loadComponent: () =>
      import('./features/organizations/organization-registration-view/organization-registration-view.component').then(
        (component) => component.OrganizationRegistrationViewComponent,
      ),
  },
  {
    path: 'auth/login',
    title: 'Sign in | Janus',
    loadComponent: () =>
      import('./features/authentication/login-view/login-view.component').then(
        (component) => component.LoginViewComponent,
      ),
  },
  {
    path: 'auth/consent',
    title: 'Dashboard access | Janus',
    loadComponent: () =>
      import('./features/authentication/consent-view/consent-view.component').then(
        (component) => component.ConsentViewComponent,
      ),
  },
  {
    path: 'auth/callback',
    title: 'Signing in | Janus',
    loadComponent: () =>
      import('./features/authentication/callback-view/callback-view.component').then(
        (component) => component.CallbackViewComponent,
      ),
  },
  {
    path: '',
    providers: [DashboardTenantService],
    canActivate: [authGuard],
    canActivateChild: [authGuard, tenantGuard],
    loadComponent: () =>
      import('./features/dashboard/dashboard-shell/dashboard-shell.component').then(
        (component) => component.DashboardShellComponent,
      ),
    children: [
      {
        path: 'dashboard',
        title: 'Dashboard | Janus',
        loadComponent: () =>
          import('./features/dashboard/dashboard-view/dashboard-view.component').then(
            (component) => component.DashboardViewComponent,
          ),
      },
      {
        path: 'organizations',
        title: 'Organization | Janus',
        loadComponent: () =>
          import('./features/organizations/organization-view/organization-view.component').then(
            (component) => component.OrganizationViewComponent,
          ),
      },
      {
        path: 'tenants',
        title: 'Tenants | Janus',
        loadComponent: () =>
          import('./features/tenants/tenants-view/tenants-view.component').then(
            (component) => component.TenantsViewComponent,
          ),
      },
      {
        path: 'applications',
        title: 'Applications | Janus',
        loadComponent: () =>
          import('./features/applications/applications-view/applications-view.component').then(
            (component) => component.ApplicationsViewComponent,
          ),
      },
      {
        path: 'applications/new',
        title: 'Register application | Janus',
        loadComponent: () =>
          import('./features/applications/application-view/application-view.component').then(
            (component) => component.ApplicationViewComponent,
          ),
      },
      {
        path: 'applications/:clientId',
        title: 'Application | Janus',
        loadComponent: () =>
          import('./features/applications/application-view/application-view.component').then(
            (component) => component.ApplicationViewComponent,
          ),
      },
      {
        path: 'users',
        title: 'Users | Janus',
        loadComponent: () =>
          import('./features/users/users-view/users-view.component').then(
            (component) => component.UsersViewComponent,
          ),
      },
      {
        path: 'users/new',
        title: 'Create user | Janus',
        loadComponent: () =>
          import('./features/users/user-view/user-view.component').then(
            (component) => component.UserViewComponent,
          ),
      },
      {
        path: 'users/:userId',
        title: 'User profile | Janus',
        loadComponent: () =>
          import('./features/users/user-view/user-view.component').then(
            (component) => component.UserViewComponent,
          ),
      },
      {
        path: 'tenants/:tenantId/members/new',
        title: 'Add member | Janus',
        data: { membershipScope: 'tenant' },
        loadComponent: () =>
          import('./features/memberships/member-create-view/member-create-view.component').then(
            (component) => component.MemberCreateViewComponent,
          ),
      },
      {
        path: 'tenants/:tenantId/members',
        title: 'Tenant members | Janus',
        data: { membershipScope: 'tenant' },
        loadComponent: () =>
          import('./features/memberships/members-view/members-view.component').then(
            (component) => component.MembersViewComponent,
          ),
      },
      {
        path: 'organizations/:organizationId/members/new',
        title: 'Add member | Janus',
        data: { membershipScope: 'organization' },
        loadComponent: () =>
          import('./features/memberships/member-create-view/member-create-view.component').then(
            (component) => component.MemberCreateViewComponent,
          ),
      },
      {
        path: 'organizations/:organizationId/members',
        title: 'Organization members | Janus',
        data: { membershipScope: 'organization' },
        loadComponent: () =>
          import('./features/memberships/members-view/members-view.component').then(
            (component) => component.MembersViewComponent,
          ),
      },
      {
        path: 'logs',
        title: 'Logs | Janus',
        loadComponent: () =>
          import('./features/logs/logs-view/logs-view.component').then(
            (component) => component.LogsViewComponent,
          ),
      },
      {
        path: 'logs/:eventId',
        title: 'Log details | Janus',
        loadComponent: () =>
          import('./features/logs/log-detail-view/log-detail-view.component').then(
            (component) => component.LogDetailViewComponent,
          ),
      },
      {
        path: 'settings',
        title: 'Settings | Janus',
        loadComponent: loadFeaturePlaceholder,
        data: {
          heading: 'Settings',
          description: 'Manage settings for the selected tenant.',
          icon: 'settings',
        },
      },
      {
        path: '**',
        title: 'Page not found | Janus',
        loadComponent: loadFeaturePlaceholder,
        data: {
          heading: 'Page not found',
          description: 'Use the navigation to return to the dashboard.',
          icon: 'tenants',
          message: 'This page does not exist.',
        },
      },
    ],
  },
];
