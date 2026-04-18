import { createReducer, on } from '@ngrx/store';
import { DocumentReviewActions } from './document-review.actions';
import { DocumentReviewState, initialDocumentReviewState } from './document-review.state';
import { buildFieldRows } from './field-row.builder';
import { ExtractionJobResponse, FieldAction, FieldReviewRow } from '../../models/extraction.models';

export const documentReviewReducer = createReducer(
  initialDocumentReviewState,

  // ── Trigger ──────────────────────────────────────────────
  on(DocumentReviewActions.triggerExtraction, state => ({
    ...state,
    loadingState: 'triggering' as const,
    error: null,
  })),
  on(DocumentReviewActions.triggerExtractionSuccess, (state, { job }) => ({
    ...state,
    job,
    loadingState: 'processing' as const,
  })),
  on(DocumentReviewActions.triggerExtractionFailure, (state, { error }) => ({
    ...state,
    loadingState: 'error' as const,
    error,
  })),

  // ── Polling ───────────────────────────────────────────────
  on(DocumentReviewActions.pollJobUpdate, (state, { job }) => ({
    ...state,
    job,
    loadingState: 'processing' as const,
  })),
  on(DocumentReviewActions.pollJobComplete, (state, { job }) => ({
    ...state,
    job,
    loadingState: job.status === 'FAILED' ? 'error' as const : 'loaded' as const,
    error: job.errorMessage ?? null,
    fieldRows: job.extractedData ? buildFieldRows(job) : [],
  })),
  on(DocumentReviewActions.pollJobFailure, (state, { error }) => ({
    ...state,
    loadingState: 'error' as const,
    error,
  })),

  // ── Load existing job ─────────────────────────────────────
  on(DocumentReviewActions.loadJob, state => ({
    ...state,
    loadingState: 'processing' as const,
    error: null,
  })),
  on(DocumentReviewActions.loadJobSuccess, (state, { job }) => ({
    ...state,
    job,
    loadingState: 'loaded' as const,
    fieldRows: job.extractedData ? buildFieldRows(job) : [],
  })),
  on(DocumentReviewActions.loadJobFailure, (state, { error }) => ({
    ...state,
    loadingState: 'error' as const,
    error,
  })),

  // ── Field-level actions ───────────────────────────────────
  on(DocumentReviewActions.acceptField, (state, { fieldName }) =>
    updateRow(state, fieldName, row => ({
      ...row,
      currentAction: 'ACCEPTED' as FieldAction,
      editedValue: null,
      isEditing: false,
    }))
  ),
  on(DocumentReviewActions.editField, (state, { fieldName, value }) =>
    updateRow(state, fieldName, row => ({
      ...row,
      currentAction: 'EDITED' as FieldAction,
      editedValue: value,
      isEditing: false,
    }))
  ),
  on(DocumentReviewActions.rejectField, (state, { fieldName }) =>
    updateRow(state, fieldName, row => ({
      ...row,
      currentAction: 'REJECTED' as FieldAction,
      editedValue: null,
      isEditing: false,
    }))
  ),
  on(DocumentReviewActions.beginEditingField, (state, { fieldName }) =>
    updateRow(state, fieldName, row => ({ ...row, isEditing: true }))
  ),
  on(DocumentReviewActions.cancelEditingField, (state, { fieldName }) =>
    updateRow(state, fieldName, row => ({ ...row, isEditing: false }))
  ),

  // ── Approval submission ───────────────────────────────────
  on(DocumentReviewActions.submitApproval, state => ({
    ...state,
    loadingState: 'submitting' as const,
  })),
  on(DocumentReviewActions.submitApprovalSuccess, (state, { job }) => ({
    ...state,
    job,
    loadingState: 'loaded' as const,
  })),
  on(DocumentReviewActions.submitApprovalFailure, (state, { error }) => ({
    ...state,
    loadingState: 'error' as const,
    error,
  })),

  // ── Notes & Reset ─────────────────────────────────────────
  on(DocumentReviewActions.setReviewNotes, (state, { notes }) => ({
    ...state,
    reviewNotes: notes,
  })),
  on(DocumentReviewActions.resetState, () => initialDocumentReviewState),
);

// ── Helper ────────────────────────────────────────────────

function updateRow(
  state: DocumentReviewState,
  fieldName: string,
  updater: (row: FieldReviewRow) => FieldReviewRow
): DocumentReviewState {
  return {
    ...state,
    fieldRows: state.fieldRows.map(row =>
      row.fieldName === fieldName ? updater(row) : row
    ),
  };
}
