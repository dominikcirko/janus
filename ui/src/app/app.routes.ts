import { Routes } from '@angular/router';

const loadFeaturePlaceholder = () =>
  import('./shared/feature-placeholder/feature-placeholder.component').then(
    (component) => component.FeaturePlaceholderComponent,
  );

export const routes: Routes = [
  {
    path: '',
    loadComponent: () =>
      import('./features/console/console-shell/console-shell.component').then(
        (component) => component.ConsoleShellComponent,
      ),
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'organizations' },
      {
        path: 'organizations',
        title: 'Organizations | Janus',
        loadComponent: loadFeaturePlaceholder,
        data: {
          heading: 'Organizations',
          description: 'Manage your organizations and their administrators.',
          icon: 'organizations',
        },
      },
      {
        path: 'tenants',
        title: 'Tenants | Janus',
        loadComponent: loadFeaturePlaceholder,
        data: {
          heading: 'Tenants',
          description: 'Manage the isolated environments within your organization.',
          icon: 'tenants',
        },
      },
      {
        path: 'applications',
        title: 'Applications | Janus',
        loadComponent: loadFeaturePlaceholder,
        data: {
          heading: 'Applications',
          description: 'Connect your applications to Janus to authenticate their users.',
          icon: 'applications',
        },
      },
      {
        path: 'users',
        title: 'Users | Janus',
        loadComponent: loadFeaturePlaceholder,
        data: {
          heading: 'Users',
          description: 'Manage user identities in the selected tenant.',
          icon: 'users',
        },
      },
      {
        path: 'members',
        title: 'Members | Janus',
        loadComponent: loadFeaturePlaceholder,
        data: {
          heading: 'Members',
          description: 'Manage tenant memberships and access roles.',
          icon: 'members',
        },
      },
      {
        path: 'logs',
        title: 'Logs | Janus',
        loadComponent: loadFeaturePlaceholder,
        data: {
          heading: 'Logs',
          description: 'Review tenant security events and follow new events live.',
          icon: 'logs',
        },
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
          description: 'Use the navigation to return to the console.',
          icon: 'tenants',
          message: 'This page does not exist.',
        },
      },
    ],
  },
];
