import {
  Component, Input, Output, EventEmitter, ChangeDetectionStrategy
} from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ReviewSummary, ApprovalDecision } from '../../../../models/extraction.models';

export interface ApprovalSubmitEvent {
  decision: ApprovalDecision;
  notes: string;
}

/**
 * Approval panel  -  sticky bottom section of the review page.
 *
 * Shows a risk summary (discrepancy counts by severity) and presents
 * the three approval outcomes to the loan officer:
 *   APPROVED            -  all extracted data accepted as-is
 *   APPROVED_WITH_EDITS -  at least one field was manually corrected
 *   REJECTED            -  document requires manual review
 *
 * HIGH severity flags must be acknowledged before the Approve button is enabled.
 */
@Component({
  selector: 'app-approval-panel',
  standalone: true,
  imports: [CommonModule, FormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="approval-panel">

      <!-- Risk Summary Banner -->
      <div class="risk-summary" *ngIf="summary">
        <div class="risk-summary__header">
          <span class="risk-summary__title">Extraction Summary</span>
          <span *ngIf="summary.overallConfidence" class="confidence-chip"
                [class.confidence-chip--high]="summary.overallConfidence >= 0.8"
                [class.confidence-chip--medium]="summary.overallConfidence >= 0.6 && summary.overallConfidence < 0.8"
                [class.confidence-chip--low]="summary.overallConfidence < 0.6">
            AI Confidence: {{ summary.overallConfidence * 100 | number:'1.0-0' }}%
          </span>
        </div>
        <div class="risk-summary__badges">
          <div class="risk-badge risk-badge--high" *ngIf="summary.highSeverityCount > 0">
            <span class="risk-badge__count">{{ summary.highSeverityCount }}</span>
            <span class="risk-badge__label">High</span>
          </div>
          <div class="risk-badge risk-badge--medium" *ngIf="summary.mediumSeverityCount > 0">
            <span class="risk-badge__count">{{ summary.mediumSeverityCount }}</span>
            <span class="risk-badge__label">Medium</span>
          </div>
          <div class="risk-badge risk-badge--low" *ngIf="summary.lowSeverityCount > 0">
            <span class="risk-badge__count">{{ summary.lowSeverityCount }}</span>
            <span class="risk-badge__label">Low</span>
          </div>
          <div class="risk-badge risk-badge--clear" *ngIf="summary.totalDiscrepancies === 0">
            <span class="risk-badge__count">✓</span>
            <span class="risk-badge__label">Clean</span>
          </div>
        </div>

        <!-- High severity warning -->
        <div class="high-severity-warning" *ngIf="summary.highSeverityCount > 0 && !allHighAddressed">
          <span class="warning-icon">⚠</span>
          {{ summary.highSeverityCount }} high-severity flag(s) require your review before approval.
          Please accept, edit, or reject the flagged fields above.
        </div>
      </div>

      <!-- Notes -->
      <div class="notes-section">
        <label class="notes-label" for="reviewNotes">Loan Officer Notes (optional)</label>
        <textarea
          id="reviewNotes"
          class="notes-input"
          rows="2"
          placeholder="Document any overrides, observations, or escalation reasons…"
          [value]="notes"
          (input)="onNotesChange($event)"
          [disabled]="readonly"
        ></textarea>
      </div>

      <!-- Decision buttons -->
      <div class="decision-row" *ngIf="!readonly">
        <button
          class="decision-btn decision-btn--approve"
          [disabled]="!canApprove || isSubmitting"
          (click)="submit('APPROVED')"
          title="{{ !canApprove ? 'Address all HIGH severity flags before approving' : '' }}"
        >
          <span class="btn-icon">✓</span>
          {{ hasEdits ? 'Approve with Edits' : 'Approve' }}
        </button>

        <button
          class="decision-btn decision-btn--reject"
          [disabled]="isSubmitting"
          (click)="submit('REJECTED')"
        >
          <span class="btn-icon">✕</span>
          Reject  -  Manual Review
        </button>

        <div class="submitting-indicator" *ngIf="isSubmitting">
          <span class="spinner"></span> Submitting…
        </div>
      </div>

      <!-- Read-only outcome banner -->
      <div class="outcome-banner" *ngIf="readonly && finalStatus">
        <div class="outcome-banner__inner outcome-banner--{{ finalStatus | lowercase }}">
          <span class="outcome-icon">
            {{ finalStatus === 'REJECTED' ? '✕' : '✓' }}
          </span>
          <div>
            <div class="outcome-title">{{ outcomeLabel }}</div>
            <div class="outcome-sub" *ngIf="notes">{{ notes }}</div>
          </div>
        </div>
      </div>

    </div>
  `,
  styles: [`
    .approval-panel {
      background: #fff;
      border-top: 2px solid #e5e7eb;
      padding: 1.5rem 2rem;
      display: flex;
      flex-direction: column;
      gap: 1.25rem;
    }

    /* Risk summary */
    .risk-summary { background: #f8fafc; border-radius: 8px; padding: 1rem 1.25rem; }
    .risk-summary__header { display: flex; justify-content: space-between; align-items: center; margin-bottom: 0.75rem; }
    .risk-summary__title { font-weight: 700; font-size: 0.875rem; color: #374151; text-transform: uppercase; letter-spacing: 0.05em; }

    .confidence-chip {
      font-size: 0.75rem;
      font-weight: 600;
      padding: 0.2rem 0.6rem;
      border-radius: 999px;
    }
    .confidence-chip--high   { background: #f0fdf4; color: #166534; }
    .confidence-chip--medium { background: #fffbeb; color: #92400e; }
    .confidence-chip--low    { background: #fef2f2; color: #991b1b; }

    .risk-summary__badges { display: flex; gap: 0.75rem; flex-wrap: wrap; }

    .risk-badge {
      display: flex;
      align-items: center;
      gap: 0.375rem;
      padding: 0.375rem 0.75rem;
      border-radius: 8px;
      font-size: 0.8rem;
    }
    .risk-badge__count { font-weight: 700; font-size: 1rem; }
    .risk-badge__label { font-weight: 500; }
    .risk-badge--high   { background: #fef2f2; color: #dc2626; }
    .risk-badge--medium { background: #fffbeb; color: #d97706; }
    .risk-badge--low    { background: #eff6ff; color: #2563eb; }
    .risk-badge--clear  { background: #f0fdf4; color: #16a34a; }

    .high-severity-warning {
      margin-top: 0.75rem;
      padding: 0.625rem 0.875rem;
      background: #fef2f2;
      border: 1px solid #fca5a5;
      border-radius: 6px;
      color: #991b1b;
      font-size: 0.8rem;
      display: flex;
      align-items: flex-start;
      gap: 0.5rem;
    }
    .warning-icon { font-size: 1rem; }

    /* Notes */
    .notes-label { display: block; font-size: 0.8rem; font-weight: 600; color: #374151; margin-bottom: 0.375rem; }
    .notes-input {
      width: 100%;
      padding: 0.5rem 0.75rem;
      border: 1px solid #d1d5db;
      border-radius: 6px;
      font-size: 0.875rem;
      resize: vertical;
      font-family: inherit;
      box-sizing: border-box;
    }
    .notes-input:focus { outline: none; border-color: #3b82f6; box-shadow: 0 0 0 3px rgba(59,130,246,0.15); }

    /* Decision row */
    .decision-row {
      display: flex;
      gap: 1rem;
      align-items: center;
      flex-wrap: wrap;
    }

    .decision-btn {
      display: flex;
      align-items: center;
      gap: 0.5rem;
      padding: 0.625rem 1.5rem;
      border: none;
      border-radius: 8px;
      font-size: 0.9rem;
      font-weight: 600;
      cursor: pointer;
      transition: all 0.15s;
    }
    .decision-btn:disabled { opacity: 0.45; cursor: not-allowed; }

    .decision-btn--approve {
      background: #16a34a;
      color: #fff;
    }
    .decision-btn--approve:hover:not(:disabled) { background: #15803d; transform: translateY(-1px); }

    .decision-btn--reject {
      background: #fff;
      color: #dc2626;
      border: 2px solid #fca5a5;
    }
    .decision-btn--reject:hover:not(:disabled) { background: #fef2f2; }

    .submitting-indicator {
      display: flex;
      align-items: center;
      gap: 0.5rem;
      color: #6b7280;
      font-size: 0.875rem;
    }

    .spinner {
      width: 16px; height: 16px;
      border: 2px solid #d1d5db;
      border-top-color: #3b82f6;
      border-radius: 50%;
      animation: spin 0.7s linear infinite;
      display: inline-block;
    }
    @keyframes spin { to { transform: rotate(360deg); } }

    /* Outcome banner */
    .outcome-banner { margin-top: 0.5rem; }
    .outcome-banner__inner {
      display: flex;
      align-items: center;
      gap: 1rem;
      padding: 1rem 1.25rem;
      border-radius: 8px;
    }
    .outcome-banner--approved,
    .outcome-banner--approved_with_edits {
      background: #f0fdf4;
      border: 1px solid #bbf7d0;
      color: #166534;
    }
    .outcome-banner--rejected { background: #fef2f2; border: 1px solid #fca5a5; color: #991b1b; }
    .outcome-icon { font-size: 1.5rem; }
    .outcome-title { font-weight: 700; font-size: 0.95rem; }
    .outcome-sub { font-size: 0.8rem; margin-top: 0.25rem; opacity: 0.8; }
  `]
})
export class ApprovalPanelComponent {
  @Input() summary: ReviewSummary | null = null;
  @Input() allHighAddressed = false;
  @Input() hasEdits = false;
  @Input() isSubmitting = false;
  @Input() readonly = false;
  @Input() finalStatus: string | null = null;
  @Input() notes = '';

  @Output() approve = new EventEmitter<ApprovalSubmitEvent>();

  get canApprove(): boolean {
    return this.allHighAddressed;
  }

  get outcomeLabel(): string {
    switch (this.finalStatus) {
      case 'APPROVED': return 'Approved  -  data submitted to underwriting';
      case 'APPROVED_WITH_EDITS': return 'Approved with edits  -  corrected data submitted';
      case 'REJECTED': return 'Rejected  -  application queued for manual review';
      default: return '';
    }
  }

  onNotesChange(event: Event) {
    // Bubble notes change to parent so store can be updated
    const value = (event.target as HTMLTextAreaElement).value;
    this.notes = value;
  }

  submit(decision: ApprovalDecision) {
    if (decision === 'APPROVED' && this.hasEdits) {
      decision = 'APPROVED_WITH_EDITS';
    }
    this.approve.emit({ decision, notes: this.notes });
  }
}
