import { ExtractionJobResponse, FieldReviewRow, DiscrepancyFlag } from '../../models/extraction.models';

/** Maps field names to human-readable dashboard labels. */
const FIELD_LABELS: Record<string, string> = {
  employerName:     'Employer Name',
  employerId:       'Employer EIN',
  employeeName:     'Employee Name',
  payPeriodStart:   'Pay Period Start',
  payPeriodEnd:     'Pay Period End',
  payDate:          'Pay Date',
  grossPay:         'Gross Pay (Period)',
  netPay:           'Net Pay (Period)',
  ytdGrossEarnings: 'YTD Gross Earnings',
  ytdNetEarnings:   'YTD Net Earnings',
  regularHours:     'Regular Hours',
  overtimeHours:    'Overtime Hours',
  hourlyRate:       'Hourly Rate',
  payFrequency:     'Pay Frequency',
};

/** The fields we surface for review  -  ordered by importance. */
const REVIEW_FIELDS: (keyof typeof FIELD_LABELS)[] = [
  'employerName', 'employeeName', 'payFrequency',
  'payPeriodStart', 'payPeriodEnd', 'payDate',
  'grossPay', 'netPay', 'ytdGrossEarnings', 'ytdNetEarnings',
];

/**
 * Builds FieldReviewRow[] from a completed extraction job.
 * Each row pairs the extracted value with the discrepancy (if any)
 * so the comparison table can render both alongside each other.
 */
export function buildFieldRows(job: ExtractionJobResponse): FieldReviewRow[] {
  const data = job.extractedData!;
  const discrepanciesByType = indexDiscrepancies(job.discrepancies ?? []);

  return REVIEW_FIELDS.map(field => {
    const rawValue = (data as any)[field];
    const extractedValue = rawValue != null ? String(rawValue) : null;

    // Match discrepancy flags that relate to this field
    const discrepancy = findDiscrepancyForField(field, job.discrepancies ?? []);

    // Determine self-reported value for comparison columns (income + employer only)
    const reportedValue = discrepancy?.reportedValue ?? null;

    return {
      fieldName: field,
      displayLabel: FIELD_LABELS[field] ?? field,
      extractedValue,
      reportedValue,
      discrepancy: discrepancy ?? null,
      currentAction: 'ACCEPTED',  // Default all to accepted; officer overrides as needed
      editedValue: null,
      isEditing: false,
    } satisfies FieldReviewRow;
  });
}

function findDiscrepancyForField(
  field: string,
  flags: DiscrepancyFlag[]
): DiscrepancyFlag | undefined {
  // Map field names to the discrepancy type that covers them
  const FIELD_TO_DISCREPANCY: Record<string, string> = {
    grossPay:         'INCOME_MISMATCH',
    ytdGrossEarnings: 'YTD_INCONSISTENCY',
    employerName:     'EMPLOYER_NAME_MISMATCH',
  };
  const targetType = FIELD_TO_DISCREPANCY[field];
  if (!targetType) return undefined;
  return flags.find(f => f.type === targetType);
}

function indexDiscrepancies(flags: DiscrepancyFlag[]): Map<string, DiscrepancyFlag> {
  return new Map(flags.map(f => [f.type, f]));
}
