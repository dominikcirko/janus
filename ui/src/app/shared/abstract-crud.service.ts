import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

export abstract class AbstractCrudService<TResource, TCreate, TUpdate> {
  protected constructor(
    protected readonly http: HttpClient,
    protected readonly resourceUrl: string,
  ) {}

  getAll(): Observable<readonly TResource[]> {
    return this.http.get<readonly TResource[]>(this.resourceUrl);
  }

  getById(id: string): Observable<TResource> {
    return this.http.get<TResource>(this.entityUrl(id));
  }

  create(request: TCreate): Observable<TResource> {
    return this.http.post<TResource>(this.resourceUrl, request);
  }

  update(id: string, request: TUpdate): Observable<TResource> {
    return this.http.put<TResource>(this.entityUrl(id), request);
  }

  delete(id: string): Observable<void> {
    return this.http.delete<void>(this.entityUrl(id));
  }

  private entityUrl(id: string): string {
    return `${this.resourceUrl}/${encodeURIComponent(id)}`;
  }
}
