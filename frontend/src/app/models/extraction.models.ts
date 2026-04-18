// ============================================================
// Domain models  -  mirror the Spring Boot API contracts exactly
// ============================================================

export type PayFrequency = 'WEEKLY' | 'BIWEEKLY' | 'SEMIMONTHLY' | 'MONTHLY';

export type JobStatus =
  | 'QUEUED'
  | 'PROCESSING'
  | 'PENDING_REVIEW'
  | 'APPROVED'
  | 'APPROVED_WITH_EDITS'
  | 'REJECTED'
  | 'FAILED';

export type DiscrepancyType =
  | 'INCOME_MISMATCH'
  | 'EMPLOYER_NAME_MISMATCH'
  | 'LOW_CONFIDENCE_EXTRACTION'
  | 'MISSING_REQUIRED_FIELD'
  | 'DATE_RANGE_ANOMALY'
  | 'YTD_INCONSISTENCY';

export type DiscrepancySeverity = 'HIGH' | 'MEDIUM' | 'LOW';

export type ApprovalDecision = 'APPROVED' | 'APPROVED_WITH_EDITS' | 'REJECTED';
export type FieldAction = 'ACCEPTED' | 'EDITED' | 'REJECTED';

// ── API Response Types ─────────────────────────────────────

export interface ExtractedPayStubData {
  employerName: string | null;
  employerId: string | null;
  employeeName: string | null;
  payPeriodStart: string | null;    // YYYY-MM-DD
  payPeriodEnd: string | null;
  payDate: string | null;
  grossPay: number | null;
  netPay: number | null;
  ytdGrossEarnings: number | null;
  ytdNetEarnings: number | null;
  regularHours: number | null;
  overtimeHours: number | null;
  hourlyRate: number | null;
  payFrequency: PayFrequency | null;
  confidence: number | null;
}

export interface DiscrepancyFlag {
  type: DiscrepancyType;
  description: string;
  severity: DiscrepancySeverity;
  extractedValue: string | null;
  reportedValue: string | null;
  absoluteDifference: number | null;
  percentageDifference: number | null;
}

export interface ReviewSummary {
  totalDiscrepancies: number;
  highSeverityCount: number;
  mediumSeverityCount: number;
  lowSeverityCount: number;
  requiresImmediateAttention: boolean;
  overallConfidence: number | null;
}

export interface ExtractionJobResponse {
  jobId: string;
  applicationId: string;
  documentId: string;
  status: JobStatus;
  extractedData: ExtractedPayStubData | null;
  discrepancies: DiscrepancyFlag[];
  reviewSummary: ReviewSummary | null;
  createdAt: string;
  completedAt: string | null;
  errorMessage: string | null;
}

// ── Request Types ──────────────────────────────────────────

export interface TriggerExtractionRequest {
  applicationId: string;
  documentId: string;
  selfReportedAnnualIncome: number;
  selfReportedEmployerName: string;
}

export interface FieldDecision {
  fieldName: string;
  action: FieldAction;
  overriddenValue: string | null;
}

export interface ApprovalRequest {
  jobId: string;
  overallDecision: ApprovalDecision;
  fieldDecisions: FieldDecision[];
  reviewNotes: string | null;
}

// ── UI View Models (enriched for the component layer) ─────

export interface FieldReviewRow {
  fieldName: string;
  displayLabel: string;
  extractedValue: string | null;
  reportedValue: string | null;
  discrepancy: DiscrepancyFlag | null;
  currentAction: FieldAction;
  editedValue: string | null;
  isEditing: boolean;
}
