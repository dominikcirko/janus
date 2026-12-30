import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { LogEntry } from './log-entry.model';

@Injectable({ providedIn: 'root' })
export class LogService {
  readonly pageSize = 50;
  private readonly resourceUrl = '/api/v1/logs';

  constructor(private readonly http: HttpClient) {}

  getPage(page: number): Observable<readonly LogEntry[]> {
    return this.http.get<readonly LogEntry[]>(this.resourceUrl, {
      params: new HttpParams({ fromObject: { page, size: this.pageSize } }),
    });
  }

  getById(eventId: string): Observable<LogEntry> {
    return this.http.get<LogEntry>(`${this.resourceUrl}/${encodeURIComponent(eventId)}`);
  }
}
