import { Injectable } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable, timer, switchMap, takeWhile, share } from 'rxjs';
import {
  ApprovalRequest,
  ExtractionJobResponse,
  TriggerExtractionRequest,
} from '../models/extraction.models';
import { environment } from '../../environments/environment';

/**
 * HTTP client for the AI Extraction Service REST API.
 *
 * Provides a pollUntilComplete() helper so the review page can show a loading
 * state while the async extraction job processes, transitioning to PENDING_REVIEW
 * without requiring the user to manually refresh.
 */
@Injectable({ providedIn: 'root' })
export class ExtractionApiService {

  private readonly base = `${environment.apiBaseUrl}/api/v1/extractions`;

  constructor(private http: HttpClient) {}

  triggerExtraction(req: TriggerExtractionRequest): Observable<ExtractionJobResponse> {
    return this.http.post<ExtractionJobResponse>(this.base, req);
  }

  getJob(jobId: string): Observable<ExtractionJobResponse> {
    return this.http.get<ExtractionJobResponse>(`${this.base}/${jobId}`);
  }

  getJobsForApplication(applicationId: string): Observable<ExtractionJobResponse[]> {
    const params = new HttpParams().set('applicationId', applicationId);
    return this.http.get<ExtractionJobResponse[]>(this.base, { params });
  }

  submitApproval(jobId: string, req: ApprovalRequest): Observable<ExtractionJobResponse> {
    return this.http.post<ExtractionJobResponse>(`${this.base}/${jobId}/approve`, req);
  }

  /**
   * Polls the job endpoint every 2 seconds until the job exits QUEUED/PROCESSING.
   * The observable completes once a terminal status is reached.
   *
   * Used by the review page to show a real-time spinner while the LLM processes.
   */
  pollUntilComplete(jobId: string, intervalMs = 2000): Observable<ExtractionJobResponse> {
    const PROCESSING_STATUSES = new Set(['QUEUED', 'PROCESSING']);
    return timer(0, intervalMs).pipe(
      switchMap(() => this.getJob(jobId)),
      takeWhile(job => PROCESSING_STATUSES.has(job.status), true),
      share()
    );
  }
}
