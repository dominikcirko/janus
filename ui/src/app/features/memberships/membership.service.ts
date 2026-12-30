import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import {
  MemberAccount,
  Membership,
  MembershipCreateRequest,
  MembershipStatus,
  MembershipUpdateRequest,
} from './membership.model';

@Injectable({ providedIn: 'root' })
export class MembershipService {
  constructor(private readonly http: HttpClient) {}

  getAll(tenantId: string): Observable<readonly Membership[]> {
    return this.http.get<readonly Membership[]>(
      `/api/v1/tenants/${encodeURIComponent(tenantId)}/memberships`,
    );
  }

  searchCandidates(tenantId: string, query: string): Observable<readonly MemberAccount[]> {
    return this.http.get<readonly MemberAccount[]>(
      `/api/v1/tenants/${encodeURIComponent(tenantId)}/member-candidates`,
      { params: new HttpParams({ fromObject: { query } }) },
    );
  }

  create(tenantId: string, request: MembershipCreateRequest): Observable<Membership> {
    return this.http.post<Membership>(
      `/api/v1/tenants/${encodeURIComponent(tenantId)}/memberships`,
      request,
    );
  }

  update(membershipId: string, request: MembershipUpdateRequest): Observable<Membership> {
    return this.http.put<Membership>(
      `/api/v1/tenant-memberships/${encodeURIComponent(membershipId)}`,
      request,
    );
  }

  changeStatus(membershipId: string, status: MembershipStatus): Observable<Membership> {
    return this.http.patch<Membership>(
      `/api/v1/tenant-memberships/${encodeURIComponent(membershipId)}/status`,
      { status },
    );
  }

  delete(membershipId: string): Observable<void> {
    return this.http.delete<void>(
      `/api/v1/tenant-memberships/${encodeURIComponent(membershipId)}`,
    );
  }
}
