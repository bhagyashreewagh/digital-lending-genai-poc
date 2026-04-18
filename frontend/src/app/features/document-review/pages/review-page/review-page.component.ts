import { Component, OnInit, OnDestroy, ChangeDetectionStrategy } from '@angular/core';
import { CommonModule } from '@angular/common';
import { ActivatedRoute } from '@angular/router';
import { Store } from '@ngrx/store';
import { Observable, Subject, takeUntil } from 'rxjs';

import { DocumentReviewActions } from '../../../../store/document-review/document-review.actions';
import {
  selectFieldRows,
  selectIsProcessing,
  selectIsSubmitting,
  selectJobStatus,
  selectReviewSummary,
  selectError,
  selectHasHighSeverityFlags,
  selectAllHighFlagsAddressed,
  selectHasAnyEdits,
  selectFieldDecisions,
  selectReviewNotes,
  selectJob,
  selectIsPendingReview,
} from '../../../../store/document-review/document-review.selectors';
import {
  FieldReviewRow,
  ReviewSummary,
  ApprovalRequest,
} from '../../../../models/extraction.models';
import { FieldComparisonTableComponent, FieldActionEvent } from '../../components/field-comparison-table/field-comparison-table.component';
import { ApprovalPanelComponent, ApprovalSubmitEvent } from '../../components/approval-panel/approval-panel.component';

/**
 * Review Page  -  the primary loan officer workspace.
 *
 * Route params:
 *   applicationId  -  the loan application being reviewed
 *   jobId          -  the extraction job (optional; if absent, shows trigger UI)
 *
 * Layout:
 *   ┌────────────────────────────────────────┐
 *   │  Page Header (Application info + badge) │
 *   ├────────────────────────────────────────┤
 *   │  Processing spinner (while LLM runs)    │
 *   ├────────────────────────────────────────┤
 *   │  FieldComparisonTable (main review UI)  │
 *   ├────────────────────────────────────────┤
 *   │  ApprovalPanel (sticky, decision UI)    │
 *   └────────────────────────────────────────┘
 */
@Component({
  selector: 'app-review-page',
  standalone: true,
  imports: [CommonModule, FieldComparisonTableComponent, ApprovalPanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="review-page">

      <!-- ── Page Header ─────────────────────────────────── -->
      <header class="page-header">
        <div class="page-header__left">
          <div class="breadcrumb">
            <span>Pipeline</span>
            <span class="breadcrumb-sep">›</span>
            <span>Application {{ applicationId }}</span>
            <span class="breadcrumb-sep">›</span>
            <span class="breadcrumb-current">AI Document Review</span>
          </div>
          <h1 class="page-title">
            Pay Stub Extraction Review
            <span class="status-chip status-chip--{{ (jobStatus$ | async) | lowercase }}"
                  *ngIf="jobStatus$ | async">
              {{ jobStatus$ | async | statusLabel }}
            </span>
          </h1>
        </div>
        <div class="page-header__right">
          <div class="ai-badge">
            <span class="ai-badge__icon">⚡</span>
            <span>AI-Assisted Review</span>
          </div>
        </div>
      </header>

      <!-- ── Error banner ───────────────────────────────── -->
      <div class="error-banner" *ngIf="error$ | async as err">
        <span>⚠</span> {{ err }}
      </div>

      <!-- ── Processing state ───────────────────────────── -->
      <div class="processing-state" *ngIf="isProcessing$ | async">
        <div class="processing-card">
          <div class="spinner-large"></div>
          <div class="processing-text">
            <h2>AI Extraction in Progress</h2>
            <p>Analyzing pay stub document with language model…</p>
            <p class="processing-sub">PII redaction applied  -  no sensitive data transmitted externally</p>
          </div>
        </div>
      </div>

      <!-- ── Main review UI ─────────────────────────────── -->
      <div class="review-content" *ngIf="(fieldRows$ | async)?.length">

        <!-- Discrepancy alert bar -->
        <div class="alert-bar alert-bar--danger"
             *ngIf="hasHighSeverityFlags$ | async">
          <span class="alert-bar__icon">🚨</span>
          <div>
            <strong>Action Required:</strong>
            High-severity discrepancies detected. Review all flagged fields before approving.
          </div>
        </div>

        <!-- Comparison table -->
        <section class="table-section">
          <div class="section-header">
            <h2 class="section-title">Extracted Field Review</h2>
            <p class="section-subtitle">
              Review each AI-extracted field. Accept, correct, or reject before approving.
            </p>
          </div>
          <app-field-comparison-table
            [rows]="(fieldRows$ | async) ?? []"
            [readonly]="(isPendingReview$ | async) === false"
            (fieldAction)="onFieldAction($event)"
            (beginEdit)="onBeginEdit($event)"
            (cancelEdit$)="onCancelEdit($event)"
          />
        </section>
      </div>

      <!-- ── Approval Panel ─────────────────────────────── -->
      <div class="approval-panel-wrapper"
           *ngIf="(fieldRows$ | async)?.length">
        <app-approval-panel
          [summary]="reviewSummary$ | async"
          [allHighAddressed]="(allHighFlagsAddressed$ | async) ?? false"
          [hasEdits]="(hasAnyEdits$ | async) ?? false"
          [isSubmitting]="(isSubmitting$ | async) ?? false"
          [readonly]="(isPendingReview$ | async) === false"
          [finalStatus]="(jobStatus$ | async)"
          [notes]="(reviewNotes$ | async) ?? ''"
          (approve)="onApprovalSubmit($event)"
        />
      </div>

    </div>
  `,
  styles: [`
    .review-page {
      display: flex;
      flex-direction: column;
      min-height: 100vh;
      background: #f1f5f9;
    }

    /* Header */
    .page-header {
      background: #fff;
      border-bottom: 1px solid #e5e7eb;
      padding: 1.25rem 2rem;
      display: flex;
      justify-content: space-between;
      align-items: center;
    }

    .breadcrumb {
      font-size: 0.75rem;
      color: #6b7280;
      margin-bottom: 0.375rem;
      display: flex;
      gap: 0.375rem;
    }
    .breadcrumb-sep { color: #d1d5db; }
    .breadcrumb-current { color: #374151; font-weight: 500; }

    .page-title {
      margin: 0;
      font-size: 1.25rem;
      font-weight: 700;
      color: #111827;
      display: flex;
      align-items: center;
      gap: 0.75rem;
    }

    .status-chip {
      font-size: 0.7rem;
      font-weight: 600;
      padding: 0.2rem 0.6rem;
      border-radius: 999px;
      text-transform: uppercase;
      letter-spacing: 0.04em;
    }
    .status-chip--pending_review { background: #fffbeb; color: #92400e; }
    .status-chip--approved,
    .status-chip--approved_with_edits { background: #f0fdf4; color: #166534; }
    .status-chip--rejected { background: #fef2f2; color: #991b1b; }
    .status-chip--processing,
    .status-chip--queued { background: #eff6ff; color: #1d4ed8; }

    .ai-badge {
      display: flex;
      align-items: center;
      gap: 0.375rem;
      font-size: 0.75rem;
      font-weight: 600;
      color: #4f46e5;
      background: #eef2ff;
      padding: 0.375rem 0.75rem;
      border-radius: 999px;
    }

    /* Error */
    .error-banner {
      background: #fef2f2;
      border-bottom: 2px solid #fca5a5;
      color: #991b1b;
      padding: 0.875rem 2rem;
      display: flex;
      gap: 0.5rem;
      font-size: 0.875rem;
    }

    /* Processing state */
    .processing-state {
      flex: 1;
      display: flex;
      align-items: center;
      justify-content: center;
      padding: 4rem 2rem;
    }

    .processing-card {
      background: #fff;
      border-radius: 16px;
      padding: 3rem 4rem;
      display: flex;
      align-items: center;
      gap: 2rem;
      box-shadow: 0 4px 24px rgba(0,0,0,0.08);
    }

    .spinner-large {
      width: 48px; height: 48px;
      border: 4px solid #e5e7eb;
      border-top-color: #4f46e5;
      border-radius: 50%;
      animation: spin 0.9s linear infinite;
      flex-shrink: 0;
    }
    @keyframes spin { to { transform: rotate(360deg); } }

    .processing-text h2 { margin: 0 0 0.375rem; font-size: 1.1rem; color: #111827; }
    .processing-text p  { margin: 0.125rem 0; font-size: 0.875rem; color: #6b7280; }
    .processing-sub { font-size: 0.75rem !important; color: #10b981 !important; margin-top: 0.5rem !important; }

    /* Review content */
    .review-content { padding: 1.5rem 2rem 0; flex: 1; }

    .alert-bar {
      display: flex;
      align-items: flex-start;
      gap: 0.75rem;
      padding: 0.875rem 1.25rem;
      border-radius: 8px;
      margin-bottom: 1.25rem;
      font-size: 0.875rem;
    }
    .alert-bar--danger { background: #fef2f2; border: 1px solid #fca5a5; color: #991b1b; }
    .alert-bar__icon { font-size: 1rem; }

    .table-section {
      background: #fff;
      border-radius: 12px;
      box-shadow: 0 1px 4px rgba(0,0,0,0.06);
      overflow: hidden;
    }

    .section-header { padding: 1.25rem 1.5rem; border-bottom: 1px solid #f3f4f6; }
    .section-title  { margin: 0 0 0.25rem; font-size: 1rem; font-weight: 700; color: #111827; }
    .section-subtitle { margin: 0; font-size: 0.8rem; color: #6b7280; }

    /* Approval panel */
    .approval-panel-wrapper {
      position: sticky;
      bottom: 0;
      background: #fff;
      box-shadow: 0 -4px 16px rgba(0,0,0,0.08);
      z-index: 10;
    }
  `]
})
export class ReviewPageComponent implements OnInit, OnDestroy {

  private destroy$ = new Subject<void>();

  applicationId = '';
  jobId = '';

  fieldRows$:             Observable<FieldReviewRow[]>;
  isProcessing$:          Observable<boolean>;
  isSubmitting$:          Observable<boolean>;
  jobStatus$:             Observable<string | null>;
  reviewSummary$:         Observable<ReviewSummary | null>;
  error$:                 Observable<string | null>;
  hasHighSeverityFlags$:  Observable<boolean>;
  allHighFlagsAddressed$: Observable<boolean>;
  hasAnyEdits$:           Observable<boolean>;
  reviewNotes$:           Observable<string>;
  isPendingReview$:       Observable<boolean>;

  constructor(
    private route: ActivatedRoute,
    private store: Store
  ) {
    this.fieldRows$             = this.store.select(selectFieldRows);
    this.isProcessing$          = this.store.select(selectIsProcessing);
    this.isSubmitting$          = this.store.select(selectIsSubmitting);
    this.jobStatus$             = this.store.select(selectJobStatus);
    this.reviewSummary$         = this.store.select(selectReviewSummary);
    this.error$                 = this.store.select(selectError);
    this.hasHighSeverityFlags$  = this.store.select(selectHasHighSeverityFlags);
    this.allHighFlagsAddressed$ = this.store.select(selectAllHighFlagsAddressed);
    this.hasAnyEdits$           = this.store.select(selectHasAnyEdits);
    this.reviewNotes$           = this.store.select(selectReviewNotes);
    this.isPendingReview$       = this.store.select(selectIsPendingReview);
  }

  ngOnInit(): void {
    this.applicationId = this.route.snapshot.params['applicationId'] ?? '';
    this.jobId         = this.route.snapshot.params['jobId'] ?? '';

    if (this.jobId) {
      this.store.dispatch(DocumentReviewActions.loadJob({ jobId: this.jobId }));
    }
  }

  ngOnDestroy(): void {
    this.destroy$.next();
    this.destroy$.complete();
    this.store.dispatch(DocumentReviewActions.resetState());
  }

  // ── Field actions (dispatched to store) ───────────────────

  onFieldAction(event: FieldActionEvent): void {
    switch (event.action) {
      case 'ACCEPTED':
        this.store.dispatch(DocumentReviewActions.acceptField({ fieldName: event.fieldName }));
        break;
      case 'EDITED':
        this.store.dispatch(DocumentReviewActions.editField({
          fieldName: event.fieldName,
          value: event.value ?? ''
        }));
        break;
      case 'REJECTED':
        this.store.dispatch(DocumentReviewActions.rejectField({ fieldName: event.fieldName }));
        break;
    }
  }

  onBeginEdit(fieldName: string): void {
    this.store.dispatch(DocumentReviewActions.beginEditingField({ fieldName }));
  }

  onCancelEdit(fieldName: string): void {
    this.store.dispatch(DocumentReviewActions.cancelEditingField({ fieldName }));
  }

  // ── Approval submission ───────────────────────────────────

  onApprovalSubmit(event: ApprovalSubmitEvent): void {
    this.store.select(selectFieldDecisions).pipe(takeUntil(this.destroy$)).subscribe(decisions => {
      const approval: ApprovalRequest = {
        jobId: this.jobId,
        overallDecision: event.decision,
        fieldDecisions: decisions,
        reviewNotes: event.notes || null,
      };
      this.store.dispatch(DocumentReviewActions.submitApproval({ approval }));
    }).unsubscribe();
  }
}
