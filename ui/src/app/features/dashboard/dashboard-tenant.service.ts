import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { computed, Injectable, signal } from '@angular/core';
import { catchError, defer, finalize, Observable, of, switchMap, tap, throwError } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { DashboardTenant } from './dashboard-tenant.model';

const REQUEST_TIMEOUT_MS = 60_000;
const SINGLE_TENANT_COUNT = 1;

@Injectable()
export class DashboardTenantService {
  private readonly tenantList = signal<readonly DashboardTenant[]>([]);
  private readonly loadingState = signal(false);
  private readonly switchingState = signal(false);
  private readonly loadErrorState = signal<string | null>(null);
  private readonly selectionErrorState = signal<string | null>(null);

  readonly tenants = this.tenantList.asReadonly();
  readonly loading = this.loadingState.asReadonly();
  readonly switching = this.switchingState.asReadonly();
  readonly loadError = this.loadErrorState.asReadonly();
  readonly selectionError = this.selectionErrorState.asReadonly();
  readonly activeTenant = computed(() =>
    this.tenantList().find((tenant) => tenant.tenantId === this.auth.activeTenantId()) ?? null,
  );
  readonly canManage = computed(() =>
    this.activeTenant() !== null && !this.loading() && !this.switching() && !this.loadError(),
  );

  constructor(
    private readonly http: HttpClient,
    private readonly auth: AuthService,
  ) {}

  load(): Observable<void> {
    return defer(() => {
      if (this.loading() || this.switching()) {
        return of(undefined);
      }
      this.loadingState.set(true);
      this.loadErrorState.set(null);
      this.selectionErrorState.set(null);
      return this.http.get<readonly DashboardTenant[]>('/api/v1/dashboard/tenants', {
        timeout: REQUEST_TIMEOUT_MS,
      }).pipe(
        tap((tenants) => this.tenantList.set(tenants)),
        catchError((error: unknown) => {
          this.loadErrorState.set(this.errorMessage(error, 'Could not load your tenants. Please try again.'));
          return throwError(() => error);
        }),
        switchMap((tenants) => {
          if (!this.activeTenant() && tenants.length === SINGLE_TENANT_COUNT) {
            const [tenant] = tenants;
            return this.select(tenant.tenantId);
          }
          return of(undefined);
        }),
        finalize(() => this.loadingState.set(false)),
      );
    });
  }

  select(tenantId: string): Observable<void> {
    return defer(() => {
      if (this.switching()) {
        return of(undefined);
      }
      if (!this.tenantList().some((tenant) => tenant.tenantId === tenantId)) {
        const error = new Error('Choose a tenant from the list.');
        this.selectionErrorState.set(error.message);
        throw error;
      }
      this.switchingState.set(true);
      this.selectionErrorState.set(null);
      return this.auth.selectTenant(tenantId).pipe(
        catchError((error: unknown) => {
          this.selectionErrorState.set(this.errorMessage(error, 'Could not switch tenants. Please try again.'));
          return throwError(() => error);
        }),
        finalize(() => this.switchingState.set(false)),
      );
    });
  }

  private errorMessage(error: unknown, fallback: string): string {
    if (error instanceof HttpErrorResponse) {
      const body: unknown = error.error;
      if (
        body && typeof body === 'object' && 'error' in body && body.error &&
        typeof body.error === 'object' && 'message' in body.error &&
        typeof body.error.message === 'string'
      ) {
        return body.error.message;
      }
    } else if (error instanceof Error) {
      return error.message;
    }
    return fallback;
  }
}
