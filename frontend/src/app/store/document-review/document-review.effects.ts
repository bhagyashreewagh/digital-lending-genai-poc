import { Injectable } from '@angular/core';
import { Actions, createEffect, ofType } from '@ngrx/effects';
import { Store } from '@ngrx/store';
import { catchError, map, of, switchMap, tap, filter } from 'rxjs';
import { Router } from '@angular/router';
import { DocumentReviewActions } from './document-review.actions';
import { ExtractionApiService } from '../../services/extraction-api.service';
import { selectFieldDecisions, selectHasAnyEdits, selectReviewNotes } from './document-review.selectors';
import { ApprovalDecision } from '../../models/extraction.models';

@Injectable()
export class DocumentReviewEffects {

  constructor(
    private actions$: Actions,
    private api: ExtractionApiService,
    private store: Store,
    private router: Router,
  ) {}

  // ── Trigger new extraction ─────────────────────────────────

  triggerExtraction$ = createEffect(() =>
    this.actions$.pipe(
      ofType(DocumentReviewActions.triggerExtraction),
      switchMap(({ request }) =>
        this.api.triggerExtraction(request).pipe(
          map(job => DocumentReviewActions.triggerExtractionSuccess({ job })),
          catchError(err => of(DocumentReviewActions.triggerExtractionFailure({
            error: err.error?.detail ?? 'Failed to trigger extraction'
          })))
        )
      )
    )
  );

  // ── Start polling once job is queued ──────────────────────

  startPolling$ = createEffect(() =>
    this.actions$.pipe(
      ofType(DocumentReviewActions.triggerExtractionSuccess),
      switchMap(({ job }) =>
        this.api.pollUntilComplete(job.jobId).pipe(
          map(polledJob => {
            const isTerminal = !['QUEUED', 'PROCESSING'].includes(polledJob.status);
            return isTerminal
              ? DocumentReviewActions.pollJobComplete({ job: polledJob })
              : DocumentReviewActions.pollJobUpdate({ job: polledJob });
          }),
          catchError(err => of(DocumentReviewActions.pollJobFailure({
            error: err.error?.detail ?? 'Polling error'
          })))
        )
      )
    )
  );

  // ── Load existing job (deep-link / page refresh) ─────────

  loadJob$ = createEffect(() =>
    this.actions$.pipe(
      ofType(DocumentReviewActions.loadJob),
      switchMap(({ jobId }) =>
        this.api.getJob(jobId).pipe(
          map(job => {
            // If we land on a job that is still processing, start polling
            if (job.status === 'QUEUED' || job.status === 'PROCESSING') {
              return DocumentReviewActions.triggerExtractionSuccess({ job });
            }
            return DocumentReviewActions.loadJobSuccess({ job });
          }),
          catchError(err => of(DocumentReviewActions.loadJobFailure({
            error: err.error?.detail ?? 'Failed to load job'
          })))
        )
      )
    )
  );

  // ── Submit approval ────────────────────────────────────────

  submitApproval$ = createEffect(() =>
    this.actions$.pipe(
      ofType(DocumentReviewActions.submitApproval),
      switchMap(({ approval }) =>
        this.api.submitApproval(approval.jobId, approval).pipe(
          map(job => DocumentReviewActions.submitApprovalSuccess({ job })),
          catchError(err => of(DocumentReviewActions.submitApprovalFailure({
            error: err.error?.detail ?? 'Approval submission failed'
          })))
        )
      )
    )
  );
}
