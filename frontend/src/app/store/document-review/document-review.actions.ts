import { createActionGroup, emptyProps, props } from '@ngrx/store';
import {
  ApprovalRequest,
  ExtractionJobResponse,
  FieldDecision,
  TriggerExtractionRequest,
} from '../../models/extraction.models';

export const DocumentReviewActions = createActionGroup({
  source: 'Document Review',
  events: {
    // ── Trigger extraction ─────────────────────────────────
    'Trigger Extraction': props<{ request: TriggerExtractionRequest }>(),
    'Trigger Extraction Success': props<{ job: ExtractionJobResponse }>(),
    'Trigger Extraction Failure': props<{ error: string }>(),

    // ── Polling ────────────────────────────────────────────
    'Poll Job Update': props<{ job: ExtractionJobResponse }>(),
    'Poll Job Complete': props<{ job: ExtractionJobResponse }>(),
    'Poll Job Failure': props<{ error: string }>(),

    // ── Load existing job (navigate to review page directly) ─
    'Load Job': props<{ jobId: string }>(),
    'Load Job Success': props<{ job: ExtractionJobResponse }>(),
    'Load Job Failure': props<{ error: string }>(),

    // ── Per-field review actions ───────────────────────────
    'Accept Field': props<{ fieldName: string }>(),
    'Edit Field': props<{ fieldName: string; value: string }>(),
    'Reject Field': props<{ fieldName: string }>(),
    'Begin Editing Field': props<{ fieldName: string }>(),
    'Cancel Editing Field': props<{ fieldName: string }>(),

    // ── Approval submission ────────────────────────────────
    'Submit Approval': props<{ approval: ApprovalRequest }>(),
    'Submit Approval Success': props<{ job: ExtractionJobResponse }>(),
    'Submit Approval Failure': props<{ error: string }>(),

    // ── UI ─────────────────────────────────────────────────
    'Set Review Notes': props<{ notes: string }>(),
    'Reset State': emptyProps(),
  },
});
