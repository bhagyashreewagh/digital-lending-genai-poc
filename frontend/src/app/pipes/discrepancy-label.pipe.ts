import { Pipe, PipeTransform } from '@angular/core';
import { DiscrepancyType } from '../models/extraction.models';

@Pipe({ name: 'discrepancyLabel', standalone: true })
export class DiscrepancyLabelPipe implements PipeTransform {
  private static readonly LABELS: Record<DiscrepancyType, string> = {
    INCOME_MISMATCH:            'Income Mismatch',
    EMPLOYER_NAME_MISMATCH:     'Employer Mismatch',
    LOW_CONFIDENCE_EXTRACTION:  'Low Confidence',
    MISSING_REQUIRED_FIELD:     'Missing Field',
    DATE_RANGE_ANOMALY:         'Date Anomaly',
    YTD_INCONSISTENCY:          'YTD Inconsistency',
  };

  transform(value: DiscrepancyType): string {
    return DiscrepancyLabelPipe.LABELS[value] ?? value;
  }
}
