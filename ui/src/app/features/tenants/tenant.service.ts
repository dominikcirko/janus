import { HttpClient } from '@angular/common/http';
import { Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { Tenant, TenantCreateRequest, TenantUpdateRequest } from './tenant.model';

@Injectable({ providedIn: 'root' })
export class TenantService {
  constructor(private readonly http: HttpClient) {}

  getAll(organizationId: string): Observable<readonly Tenant[]> {
    return this.http.get<readonly Tenant[]>(
      `/api/v1/organizations/${encodeURIComponent(organizationId)}/tenants`,
    );
  }

  create(organizationId: string, request: TenantCreateRequest): Observable<Tenant> {
    return this.http.post<Tenant>(
      `/api/v1/organizations/${encodeURIComponent(organizationId)}/tenants`,
      request,
    );
  }

  update(tenantId: string, request: TenantUpdateRequest): Observable<Tenant> {
    return this.http.put<Tenant>(`/api/v1/tenants/${encodeURIComponent(tenantId)}`, request);
  }

  delete(tenantId: string): Observable<void> {
    return this.http.delete<void>(`/api/v1/tenants/${encodeURIComponent(tenantId)}`);
  }
}
