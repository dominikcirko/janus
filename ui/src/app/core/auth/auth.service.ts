import {
  HttpClient,
  HttpContext,
  HttpErrorResponse,
  HttpHeaders,
  HttpParams,
  HttpStatusCode,
} from '@angular/common/http';
import { computed, Inject, Injectable, signal } from '@angular/core';
import {
  catchError,
  defer,
  finalize,
  from,
  map,
  Observable,
  of,
  shareReplay,
  switchMap,
  tap,
  throwError,
} from 'rxjs';
import { AUTH_CONFIG } from './auth.config';
import { SKIP_AUTH_INTERCEPTOR } from './auth-context';
import {
  AuthConfig,
  AuthSession,
  AuthorizationAttempt,
  AuthorizationCompletion,
  DashboardLogin,
  PendingLogin,
  TokenResponse,
} from './auth.model';
import { createPkce, randomOAuthToken } from './pkce';

const SESSION_KEY = 'janus.dashboard.session';
const PENDING_LOGIN_KEY = 'janus.dashboard.authorization';
const DASHBOARD_SCOPE = 'dashboard:access';
const REQUEST_TIMEOUT_MS = 60_000;

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly session = signal<AuthSession | null>(null);
  private readonly attempt = signal<AuthorizationAttempt | null>(null);
  private readonly credentialsAccepted = signal(false);
  private refreshRequest: Observable<AuthSession> | null = null;
  private selectionRequest: Observable<AuthSession> | null = null;
  private selectionTarget: string | null = null;

  readonly hasSession = computed(() => this.session() !== null);
  readonly sessionContext = computed(() => this.session()?.contextId ?? null);
  readonly activeTenantId = computed(() => this.session()?.tenantId ?? null);
  readonly canLogin = computed(() => this.attempt() !== null && !this.credentialsAccepted());
  readonly canConsent = this.credentialsAccepted.asReadonly();

  constructor(
    private readonly http: HttpClient,
    @Inject(AUTH_CONFIG) private readonly config: AuthConfig,
  ) {
    this.session.set(this.readSession());
  }

  beginLogin(): Observable<void> {
    return defer(() => {
      this.clearSession();
      this.attempt.set(null);
      this.credentialsAccepted.set(false);
      sessionStorage.removeItem(PENDING_LOGIN_KEY);
      return from(createPkce());
    }).pipe(
      switchMap((pkce) =>
        this.http.get<DashboardLogin>(this.url('/api/v1/dashboard/login'), {
          headers: { Accept: 'application/json' },
          timeout: REQUEST_TIMEOUT_MS,
        }).pipe(map((login) => ({ login, pkce }))),
      ),
      switchMap(({ login, pkce }) => {
        const pending: PendingLogin = {
          clientId: login.clientId,
          state: randomOAuthToken(),
          verifier: pkce.verifier,
          redirectUri: this.config.redirectUri,
        };
        sessionStorage.setItem(PENDING_LOGIN_KEY, JSON.stringify(pending));
        return this.http.get<AuthorizationAttempt | AuthorizationCompletion>(
          this.url('/oauth2/authorize'),
          {
            params: new HttpParams({
              fromObject: {
                response_type: 'code',
                client_id: pending.clientId,
                redirect_uri: pending.redirectUri,
                scope: DASHBOARD_SCOPE,
                state: pending.state,
                code_challenge: pkce.challenge,
                code_challenge_method: 'S256',
              },
            }),
            headers: { Accept: 'application/json' },
            withCredentials: true,
            timeout: REQUEST_TIMEOUT_MS,
          },
        );
      }),
      tap((response) => {
        if ('redirectUrl' in response) {
          this.navigateToCallback(response);
        } else {
          this.attempt.set(response);
        }
      }),
      map(() => undefined),
    );
  }

  login(email: string, password: string): Observable<void> {
    return defer(() => {
      const attempt = this.attempt();
      if (!attempt || !this.canLogin()) {
        throw new Error('Your sign-in attempt has expired. Please start again.');
      }
      return this.http.post(
        this.url('/oauth2/login'),
        { attemptId: attempt.attemptId, email, password },
        {
          headers: this.csrfHeaders(attempt),
          withCredentials: true,
          observe: 'response',
          timeout: REQUEST_TIMEOUT_MS,
        },
      ).pipe(
        tap((response) => {
          const csrfToken = response.headers.get(attempt.csrfHeaderName);
          if (!csrfToken) {
            throw new Error('Janus did not return the updated sign-in session. Please start again.');
          }
          this.attempt.set({ ...attempt, csrfToken });
          this.credentialsAccepted.set(true);
        }),
        map(() => undefined),
      );
    });
  }

  consent(approved: boolean): Observable<void> {
    return defer(() => {
      const attempt = this.attempt();
      if (!attempt || !this.canConsent()) {
        throw new Error('Your sign-in attempt has expired. Please start again.');
      }
      return this.http.post<AuthorizationCompletion>(
        this.url('/oauth2/consent'),
        { attemptId: attempt.attemptId, approved },
        {
          headers: this.csrfHeaders(attempt),
          withCredentials: true,
          timeout: REQUEST_TIMEOUT_MS,
        },
      );
    }).pipe(tap((response) => this.navigateToCallback(response)), map(() => undefined));
  }

  completeLogin(parameters: URLSearchParams): Observable<void> {
    return defer(() => {
      const pending = this.readPendingLogin();
      if (parameters.getAll('state').length !== 1 || parameters.get('state') !== pending.state) {
        throw new Error('The sign-in response could not be verified. Please start again.');
      }
      sessionStorage.removeItem(PENDING_LOGIN_KEY);
      this.attempt.set(null);
      this.credentialsAccepted.set(false);
      if (parameters.has('error')) {
        throw new Error(
          parameters.get('error') === 'access_denied'
            ? 'Sign-in was cancelled.'
            : 'The authorization request was rejected. Please start again.',
        );
      }
      const code = parameters.get('code');
      if (!code || parameters.getAll('code').length !== 1) {
        throw new Error('The sign-in response did not contain a valid authorization code.');
      }
      return this.http.post<TokenResponse>(this.url('/oauth2/token'), new HttpParams({
        fromObject: {
          grant_type: 'authorization_code',
          client_id: pending.clientId,
          code,
          redirect_uri: pending.redirectUri,
          code_verifier: pending.verifier,
        },
      }), { timeout: REQUEST_TIMEOUT_MS }).pipe(
        tap((tokens) => this.saveTokens(pending.clientId, tokens, null, crypto.randomUUID())),
        map(() => undefined),
      );
    });
  }

  accessToken(): Observable<string> {
    return defer(() => {
      if (this.selectionRequest) {
        return this.selectionRequest.pipe(map((selected) => selected.accessToken));
      }
      if (this.refreshRequest) {
        return this.refreshRequest.pipe(map((refreshed) => refreshed.accessToken));
      }
      const session = this.session();
      if (!session) {
        throw new Error('Please sign in to continue.');
      }
      return of(session.accessToken);
    });
  }

  tokenAfterRejection(rejectedToken: string, contextId: string | null): Observable<string> {
    return defer(() => this.selectionRequest ?? this.refreshRequest ?? of(this.session())).pipe(
      switchMap((session) => {
        this.assertSessionContext(contextId);
        if (!session) {
          throw new Error('Please sign in to continue.');
        }
        return session.accessToken !== rejectedToken
          ? of(session.accessToken)
          : this.refresh().pipe(map((refreshed) => refreshed.accessToken));
      }),
    );
  }

  assertSessionContext(contextId: string | null): void {
    if (!contextId || this.sessionContext() !== contextId) {
      throw new Error('Your sign-in or tenant has changed. Please try again in the current tenant.');
    }
  }

  selectTenant(tenantId: string): Observable<void> {
    return defer(() => {
      if (this.selectionRequest) {
        if (this.selectionTarget !== tenantId) {
          throw new Error('Please wait for the current tenant switch to finish.');
        }
        return this.selectionRequest;
      }
      const current = this.session();
      if (!current) {
        throw new Error('Please sign in to continue.');
      }
      if (current.tenantId === tenantId) {
        return of(current);
      }
      const ready = this.refreshRequest ?? of(current);
      this.selectionTarget = tenantId;
      this.selectionRequest = ready.pipe(
        switchMap((previous) =>
          this.issueTenantSession(previous, tenantId).pipe(
            catchError((error: unknown) => {
              if (!(error instanceof HttpErrorResponse) || error.status !== HttpStatusCode.Unauthorized) {
                return throwError(() => error);
              }
              return this.refresh().pipe(
                switchMap((refreshed) => this.issueTenantSession(refreshed, tenantId)),
              );
            }),
          ),
        ),
        catchError((error: unknown) => {
          if (
            error instanceof HttpErrorResponse &&
            error.status === HttpStatusCode.Unauthorized &&
            this.sessionContext() === current.contextId
          ) {
            this.clearSession();
          }
          return throwError(() => error);
        }),
        finalize(() => {
          this.selectionRequest = null;
          this.selectionTarget = null;
        }),
        shareReplay({ bufferSize: 1, refCount: false }),
      );
      return this.selectionRequest;
    }).pipe(map(() => undefined));
  }

  rejectToken(rejectedToken: string): void {
    if (this.session()?.accessToken === rejectedToken) {
      this.clearSession();
    }
  }

  private refresh(): Observable<AuthSession> {
    if (this.refreshRequest) {
      return this.refreshRequest;
    }
    const previous = this.session();
    if (!previous) {
      return throwError(() => new Error('Please sign in to continue.'));
    }
    this.refreshRequest = this.http.post<TokenResponse>(this.url('/oauth2/token'), new HttpParams({
      fromObject: {
        grant_type: 'refresh_token',
        client_id: previous.clientId,
        refresh_token: previous.refreshToken,
      },
    }), { timeout: REQUEST_TIMEOUT_MS }).pipe(
      map((tokens) => {
        if (this.session() !== previous) {
          throw new Error('Your sign-in session has changed. Please try again.');
        }
        return this.saveTokens(previous.clientId, tokens, previous.tenantId, previous.contextId);
      }),
      catchError((error: unknown) => {
        if (this.session() === previous) {
          this.clearSession();
        }
        return throwError(() => error);
      }),
      finalize(() => {
        this.refreshRequest = null;
      }),
      shareReplay({ bufferSize: 1, refCount: false }),
    );
    return this.refreshRequest;
  }

  private issueTenantSession(previous: AuthSession, tenantId: string): Observable<AuthSession> {
    if (this.session() !== previous) {
      return throwError(() => new Error('Your sign-in session has changed. Please try again.'));
    }
    return this.http.post<TokenResponse>(
      this.url(`/api/v1/dashboard/tenants/${encodeURIComponent(tenantId)}/select`),
      null,
      {
        headers: { Authorization: `Bearer ${previous.accessToken}` },
        context: new HttpContext().set(SKIP_AUTH_INTERCEPTOR, true),
        timeout: REQUEST_TIMEOUT_MS,
      },
    ).pipe(map((tokens) => {
      if (this.session() !== previous) {
        throw new Error('Your sign-in session has changed. Please try again.');
      }
      return this.saveTokens(previous.clientId, tokens, tenantId, crypto.randomUUID());
    }));
  }

  private saveTokens(
    clientId: string,
    tokens: TokenResponse,
    tenantId: string | null,
    contextId: string,
  ): AuthSession {
    const session: AuthSession = {
      contextId,
      clientId,
      tenantId,
      accessToken: tokens.access_token,
      refreshToken: tokens.refresh_token,
    };
    sessionStorage.setItem(SESSION_KEY, JSON.stringify(session));
    this.session.set(session);
    return session;
  }

  private clearSession(): void {
    this.session.set(null);
    sessionStorage.removeItem(SESSION_KEY);
  }

  private readSession(): AuthSession | null {
    try {
      const stored: AuthSession | null = JSON.parse(sessionStorage.getItem(SESSION_KEY) ?? 'null');
      if (
        stored &&
        typeof stored.contextId === 'string' && stored.contextId &&
        (stored.tenantId === null || (typeof stored.tenantId === 'string' && stored.tenantId)) &&
        typeof stored.clientId === 'string' && stored.clientId &&
        typeof stored.accessToken === 'string' && stored.accessToken &&
        typeof stored.refreshToken === 'string' && stored.refreshToken
      ) {
        return stored;
      }
    } catch {
      sessionStorage.removeItem(SESSION_KEY);
    }
    return null;
  }

  private readPendingLogin(): PendingLogin {
    const raw = sessionStorage.getItem(PENDING_LOGIN_KEY);
    if (raw) {
      try {
        const pending: PendingLogin = JSON.parse(raw);
        if (
          typeof pending.clientId === 'string' && pending.clientId &&
          typeof pending.state === 'string' && pending.state &&
          typeof pending.verifier === 'string' && pending.verifier &&
          pending.redirectUri === this.config.redirectUri
        ) {
          return pending;
        }
      } catch {
        sessionStorage.removeItem(PENDING_LOGIN_KEY);
      }
    }
    throw new Error('Your sign-in attempt has expired. Please start again.');
  }

  private navigateToCallback(response: AuthorizationCompletion): void {
    const redirect = new URL(response.redirectUrl);
    const expected = new URL(this.config.redirectUri);
    const pending = this.readPendingLogin();
    if (
      redirect.origin !== expected.origin ||
      redirect.pathname !== expected.pathname ||
      redirect.hash || redirect.username || redirect.password ||
      redirect.searchParams.getAll('state').length !== 1 ||
      redirect.searchParams.get('state') !== pending.state
    ) {
      throw new Error('Janus returned an unexpected sign-in callback. Please start again.');
    }
    window.location.assign(redirect.href);
  }

  private csrfHeaders(attempt: AuthorizationAttempt): HttpHeaders {
    return new HttpHeaders({ Accept: 'application/json', [attempt.csrfHeaderName]: attempt.csrfToken });
  }

  private url(path: string): string {
    return new URL(path, this.config.authorizationServerBaseUrl).href;
  }
}
