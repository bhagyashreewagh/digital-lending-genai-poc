import { createFeatureSelector, createSelector } from '@ngrx/store';
import { DocumentReviewState } from './document-review.state';
import { FieldAction } from '../../models/extraction.models';

export const selectDocumentReviewState =
  createFeatureSelector<DocumentReviewState>('documentReview');

export const selectJob = createSelector(
  selectDocumentReviewState, s => s.job
);

export const selectLoadingState = createSelector(
  selectDocumentReviewState, s => s.loadingState
);

export const selectIsProcessing = createSelector(
  selectLoadingState, state => state === 'processing' || state === 'triggering'
);

export const selectIsSubmitting = createSelector(
  selectLoadingState, state => state === 'submitting'
);

export const selectError = createSelector(
  selectDocumentReviewState, s => s.error
);

export const selectFieldRows = createSelector(
  selectDocumentReviewState, s => s.fieldRows
);

export const selectReviewNotes = createSelector(
  selectDocumentReviewState, s => s.reviewNotes
);

export const selectDiscrepancies = createSelector(
  selectJob, job => job?.discrepancies ?? []
);

export const selectReviewSummary = createSelector(
  selectJob, job => job?.reviewSummary ?? null
);

export const selectHasHighSeverityFlags = createSelector(
  selectReviewSummary, summary => (summary?.highSeverityCount ?? 0) > 0
);

export const selectExtractedData = createSelector(
  selectJob, job => job?.extractedData ?? null
);

export const selectJobStatus = createSelector(
  selectJob, job => job?.status ?? null
);

export const selectIsPendingReview = createSelector(
  selectJobStatus, status => status === 'PENDING_REVIEW'
);

export const selectIsApproved = createSelector(
  selectJobStatus, status => status === 'APPROVED' || status === 'APPROVED_WITH_EDITS'
);

/** True when all HIGH severity discrepancies have been explicitly actioned (not just accepted by default). */
export const selectAllHighFlagsAddressed = createSelector(
  selectFieldRows,
  selectDiscrepancies,
  (rows, discrepancies) => {
    const highFlagTypes = new Set(
      discrepancies
        .filter(d => d.severity === 'HIGH')
        .map(d => d.type)
    );
    if (highFlagTypes.size === 0) return true;

    // At least one row that is related to a HIGH flag must have been explicitly actioned
    return rows.every(row => {
      if (!row.discrepancy || row.discrepancy.severity !== 'HIGH') return true;
      // Default 'ACCEPTED' without any edit is acceptable  -  it means the officer reviewed and accepted
      return row.currentAction !== null;
    });
  }
);

/** Derived field decisions for building the ApprovalRequest payload. */
export const selectFieldDecisions = createSelector(
  selectFieldRows,
  rows => rows.map(row => ({
    fieldName: row.fieldName,
    action: row.currentAction as FieldAction,
    overriddenValue: row.editedValue,
  }))
);

/** Whether any field was edited  -  drives APPROVED vs APPROVED_WITH_EDITS decision. */
export const selectHasAnyEdits = createSelector(
  selectFieldRows,
  rows => rows.some(r => r.currentAction === 'EDITED')
);
