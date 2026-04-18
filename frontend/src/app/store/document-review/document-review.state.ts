import { ExtractionJobResponse, FieldReviewRow } from '../../models/extraction.models';

export type ReviewLoadingState =
  | 'idle'
  | 'triggering'
  | 'processing'   // LLM running  -  showing spinner
  | 'loaded'
  | 'submitting'
  | 'error';

export interface DocumentReviewState {
  job: ExtractionJobResponse | null;
  loadingState: ReviewLoadingState;
  error: string | null;
  /** Enriched rows built from job.extractedData + job.discrepancies */
  fieldRows: FieldReviewRow[];
  reviewNotes: string;
}

export const initialDocumentReviewState: DocumentReviewState = {
  job: null,
  loadingState: 'idle',
  error: null,
  fieldRows: [],
  reviewNotes: '',
};
