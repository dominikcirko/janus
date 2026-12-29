import { InjectionToken } from '@angular/core';
import { AuthConfig } from './auth.model';

export const AUTH_CONFIG = new InjectionToken<AuthConfig>('JANUS_AUTH_CONFIG');
