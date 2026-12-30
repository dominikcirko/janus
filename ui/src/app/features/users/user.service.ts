import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { AbstractCrudService } from '../../shared/abstract-crud.service';
import { User, UserCreateRequest, UserUpdateRequest } from './user.model';

@Injectable({ providedIn: 'root' })
export class UserService extends AbstractCrudService<User, UserCreateRequest, UserUpdateRequest> {
  constructor(http: HttpClient) {
    super(http, '/api/v1/users');
  }

  override getAll(query = ''): Observable<readonly User[]> {
    return this.http.get<readonly User[]>(this.resourceUrl, {
      params: new HttpParams({ fromObject: { query } }),
    });
  }
}
