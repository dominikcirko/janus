import { HttpClient } from '@angular/common/http';
import { computed, Injectable, signal } from '@angular/core';
import { catchError, defer, finalize, Observable, of, shareReplay, switchMap, tap, throwError } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { requestErrorDetails } from '../../core/http/request-error';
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

  updateOrganizationName(organizationId: string, organizationName: string): void {
    this.tenantList.update((tenants) => tenants.map((tenant) =>
      tenant.organizationId === organizationId ? { ...tenant, organizationName } : tenant,
    ));
  }

  refreshChoices(): Observable<readonly DashboardTenant[]> {
    return this.http.get<readonly DashboardTenant[]>('/api/v1/dashboard/tenants', {
      timeout: REQUEST_TIMEOUT_MS,
    }).pipe(tap((tenants) => this.tenantList.set(tenants)));
  }

  load(): Observable<void> {
    return defer(() => {
      if (this.loading() || this.switching()) {
        return of(undefined);
      }
      this.loadingState.set(true);
      this.loadErrorState.set(null);
      this.selectionErrorState.set(null);
      return this.refreshChoices().pipe(
        catchError((error: unknown) => {
          this.loadErrorState.set(
            requestErrorDetails(error, 'Could not load your tenants. Please try again.').message,
          );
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
      this.switchingState.set(true);
      this.selectionErrorState.set(null);
      return this.auth.selectTenant(tenantId).pipe(
        catchError((error: unknown) => {
          this.selectionErrorState.set(
            requestErrorDetails(error, 'Could not switch tenants. Please try again.').message,
          );
          return throwError(() => error);
        }),
        finalize(() => this.switchingState.set(false)),
      );
    }).pipe(shareReplay({ bufferSize: 1, refCount: false }));
  }
}
