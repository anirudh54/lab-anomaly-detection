import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, throwError } from 'rxjs';
import { catchError } from 'rxjs/operators';
import { ApiError, BaselineView, ConfigRow, Flag, ProcessResponse, TuningResponse } from './models';

/** The backend origin. CORS on the API is open for the dev server only (see WebConfig). */
export const API_BASE = 'http://localhost:8080/api';

/**
 * Turns a failed response into the message the backend actually wrote.
 *
 * The API returns a consistent {@link ApiError} body, and its `message` names the exact config
 * table and key that needs attention — surfacing that beats "500 Internal Server Error".
 */
export function describeError(error: unknown): string {
  if (error instanceof HttpErrorResponse) {
    const body = error.error as ApiError | string | null;
    if (body && typeof body === 'object' && 'message' in body && body.message) {
      return body.message;
    }
    if (error.status === 0) {
      return 'Could not reach the API at ' + API_BASE + '. Is `mvn spring-boot:run` running?';
    }
    return `${error.status} ${error.statusText}`;
  }
  return error instanceof Error ? error.message : String(error);
}

@Injectable({ providedIn: 'root' })
export class ApiService {
  private readonly http = inject(HttpClient);

  private fail<T>(source: Observable<T>): Observable<T> {
    return source.pipe(catchError((e) => throwError(() => new Error(describeError(e)))));
  }

  // -- batches -------------------------------------------------------------------------

  processBatch(file: File, batchId: string): Observable<ProcessResponse> {
    const form = new FormData();
    form.append('file', file);
    if (batchId.trim()) form.append('batchId', batchId.trim());
    return this.fail(this.http.post<ProcessResponse>(`${API_BASE}/batches/process`, form));
  }

  batchFlags(batchId: string): Observable<Flag[]> {
    return this.fail(this.http.get<Flag[]>(`${API_BASE}/batches/${encodeURIComponent(batchId)}/flags`));
  }

  reportUrl(batchId: string): string {
    return `${API_BASE}/batches/${encodeURIComponent(batchId)}/report`;
  }

  downloadReport(batchId: string): Observable<Blob> {
    return this.fail(this.http.get(this.reportUrl(batchId), { responseType: 'blob' }));
  }

  // -- tuning --------------------------------------------------------------------------

  tuneBaseline(
    file: File,
    testCode: string,
    instrumentId: string,
    reagentLot: string,
    detectBias: number,
  ): Observable<TuningResponse> {
    const form = new FormData();
    form.append('file', file);
    form.append('testCode', testCode);
    form.append('instrumentId', instrumentId);
    form.append('reagentLot', reagentLot);
    form.append('detectBias', String(detectBias));
    return this.fail(this.http.post<TuningResponse>(`${API_BASE}/tuning/baselines`, form));
  }

  baselines(): Observable<BaselineView[]> {
    return this.fail(this.http.get<BaselineView[]>(`${API_BASE}/baselines`));
  }

  // -- config CRUD ---------------------------------------------------------------------

  listConfig<T extends ConfigRow>(resource: string): Observable<T[]> {
    return this.fail(this.http.get<T[]>(`${API_BASE}/config/${resource}`));
  }

  createConfig<T extends ConfigRow>(resource: string, body: Partial<T>): Observable<T> {
    return this.fail(this.http.post<T>(`${API_BASE}/config/${resource}`, body));
  }

  updateConfig<T extends ConfigRow>(resource: string, id: string, body: Partial<T>): Observable<T> {
    return this.fail(
      this.http.put<T>(`${API_BASE}/config/${resource}/${encodeURIComponent(id)}`, body),
    );
  }

  deleteConfig(resource: string, id: string): Observable<void> {
    return this.fail(
      this.http.delete<void>(`${API_BASE}/config/${resource}/${encodeURIComponent(id)}`),
    );
  }
}
