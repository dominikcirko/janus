import { HttpClient } from '@angular/common/http';
import { Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import {
  OrganizationRegistrationRequest,
  OrganizationRegistrationResponse,
} from './organization-registration.model';

const REGISTRATION_TIMEOUT_MS = 60_000;

@Injectable({ providedIn: 'root' })
export class OrganizationRegistrationService {
  constructor(private readonly http: HttpClient) {}

  register(request: OrganizationRegistrationRequest): Observable<OrganizationRegistrationResponse> {
    return this.http.post<OrganizationRegistrationResponse>('/api/v1/organizations/register', request, {
      timeout: REGISTRATION_TIMEOUT_MS,
    });
  }
}
