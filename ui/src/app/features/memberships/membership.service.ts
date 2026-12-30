import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import {
  MemberAccount,
  Membership,
  MembershipCreateRequest,
  MembershipOwner,
  MembershipRole,
  MembershipScope,
  MembershipStatus,
  TenantMembership,
} from './membership.model';

@Injectable({ providedIn: 'root' })
export class MembershipService {
  constructor(private readonly http: HttpClient) {}

  getOwner(scope: MembershipScope, ownerId: string): Observable<MembershipOwner> {
    return this.http.get<MembershipOwner>(`/api/v1/${scope}s/${encodeURIComponent(ownerId)}`);
  }

  getAll(scope: MembershipScope, ownerId: string, query = ''): Observable<readonly Membership[]> {
    return this.http.get<readonly Membership[]>(
      `/api/v1/${scope}s/${encodeURIComponent(ownerId)}/memberships`,
      { params: new HttpParams({ fromObject: { query } }) },
    );
  }

  searchCandidates(
    scope: MembershipScope,
    ownerId: string,
    query: string,
  ): Observable<readonly MemberAccount[]> {
    return this.http.get<readonly MemberAccount[]>(
      `/api/v1/${scope}s/${encodeURIComponent(ownerId)}/member-candidates`,
      { params: new HttpParams({ fromObject: { query } }) },
    );
  }

  create(
    scope: MembershipScope,
    ownerId: string,
    request: MembershipCreateRequest,
  ): Observable<Membership> {
    return this.http.post<Membership>(
      `/api/v1/${scope}s/${encodeURIComponent(ownerId)}/memberships`,
      scope === 'tenant' ? { ...request, metadata: {} } : request,
    );
  }

  update(
    scope: MembershipScope,
    member: Membership,
    role: MembershipRole | null,
  ): Observable<Membership> {
    return this.http.put<Membership>(
      `/api/v1/${scope}-memberships/${encodeURIComponent(member.id)}`,
      'metadata' in member ? { role, metadata: member.metadata } : { role },
    );
  }

  changeStatus(membershipId: string, status: MembershipStatus): Observable<TenantMembership> {
    return this.http.patch<TenantMembership>(
      `/api/v1/tenant-memberships/${encodeURIComponent(membershipId)}/status`,
      { status },
    );
  }

  delete(scope: MembershipScope, membershipId: string): Observable<void> {
    return this.http.delete<void>(
      `/api/v1/${scope}-memberships/${encodeURIComponent(membershipId)}`,
    );
  }
}
