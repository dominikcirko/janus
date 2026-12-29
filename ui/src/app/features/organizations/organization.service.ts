import { HttpClient } from '@angular/common/http';
import { Injectable } from '@angular/core';
import { AbstractCrudService } from '../../shared/abstract-crud.service';
import { Organization, OrganizationInput } from './organization.model';

@Injectable({ providedIn: 'root' })
export class OrganizationService extends AbstractCrudService<Organization, OrganizationInput, OrganizationInput> {
  constructor(http: HttpClient) {
    super(http, '/api/v1/organizations');
  }
}
