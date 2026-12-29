export interface AuthConfig {
  readonly authorizationServerBaseUrl: string;
  readonly redirectUri: string;
}

export interface DashboardLogin {
  readonly clientId: string;
  readonly issuer: string;
}

export interface AuthorizationAttempt {
  readonly attemptId: string;
  readonly csrfToken: string;
  readonly csrfHeaderName: string;
}

export interface AuthorizationCompletion {
  readonly redirectUrl: string;
}

export interface PendingLogin {
  readonly clientId: string;
  readonly state: string;
  readonly verifier: string;
  readonly redirectUri: string;
}

export interface TokenResponse {
  readonly access_token: string;
  readonly token_type: string;
  readonly expires_in: number;
  readonly scope: string;
  readonly refresh_token: string;
}

export interface AuthSession {
  readonly contextId: string;
  readonly clientId: string;
  readonly tenantId: string | null;
  readonly accessToken: string;
  readonly refreshToken: string;
  readonly expiresAt: number;
  readonly scope: string;
}
