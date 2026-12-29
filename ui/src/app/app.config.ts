import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { ApplicationConfig, provideBrowserGlobalErrorListeners } from '@angular/core';
import { provideRouter, withComponentInputBinding } from '@angular/router';

import { routes } from './app.routes';
import { AUTH_CONFIG } from './core/auth/auth.config';
import { authInterceptor } from './core/auth/auth.interceptor';
import { AuthConfig } from './core/auth/auth.model';

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideHttpClient(withInterceptors([authInterceptor])),
    {
      provide: AUTH_CONFIG,
      useValue: {
        authorizationServerBaseUrl: window.location.origin,
        redirectUri: new URL('/auth/callback', window.location.origin).href,
      } satisfies AuthConfig,
    },
    provideRouter(routes, withComponentInputBinding()),
  ],
};
