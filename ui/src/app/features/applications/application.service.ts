import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { ApiPage } from '../../core/http/api-page.model';
import {
  ClientMetadata,
  ClientRegistrationRequest,
  ClientRegistrationResponse,
  ClientUpdateRequest,
} from './application.model';

@Injectable({ providedIn: 'root' })
export class ApplicationService {
  private readonly resourceUrl = '/api/v1/clients';

  constructor(private readonly http: HttpClient) {}

  getPage(page: number, sort: string): Observable<ApiPage<ClientMetadata>> {
    return this.http.get<ApiPage<ClientMetadata>>(this.resourceUrl, {
      params: new HttpParams({ fromObject: { page, sort } }),
    });
  }

  getById(clientId: string): Observable<ClientMetadata> {
    return this.http.get<ClientMetadata>(`${this.resourceUrl}/${encodeURIComponent(clientId)}`);
  }

  register(request: ClientRegistrationRequest): Observable<ClientRegistrationResponse> {
    return this.http.post<ClientRegistrationResponse>(this.resourceUrl, request);
  }

  update(clientId: string, request: ClientUpdateRequest): Observable<ClientMetadata> {
    return this.http.put<ClientMetadata>(
      `${this.resourceUrl}/${encodeURIComponent(clientId)}`,
      request,
    );
  }
}
