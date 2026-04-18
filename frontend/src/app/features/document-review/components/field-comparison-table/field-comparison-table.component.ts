import {
  Component, Input, Output, EventEmitter, ChangeDetectionStrategy
} from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { FieldReviewRow, FieldAction } from '../../../../models/extraction.models';

export interface FieldActionEvent {
  fieldName: string;
  action: FieldAction;
  value?: string;
}

/**
 * Renders a comparison table of AI-extracted fields vs self-reported values.
 * Each row shows:
 *   - Field label
 *   - Extracted value (with confidence indicator)
 *   - Self-reported value (if discrepancy exists)
 *   - Discrepancy badge (HIGH / MEDIUM / LOW)
 *   - Action buttons: Accept | Edit | Reject
 *
 * The component is fully presentational (OnPush). All state lives in the store;
 * actions are emitted upward via Output() for the container to dispatch.
 */
@Component({
  selector: 'app-field-comparison-table',
  standalone: true,
  imports: [CommonModule, FormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="table-wrapper">
      <table class="comparison-table" aria-label="AI Extraction Review">
        <thead>
          <tr>
            <th scope="col">Field</th>
            <th scope="col">AI Extracted</th>
            <th scope="col">Self-Reported</th>
            <th scope="col">Discrepancy</th>
            <th scope="col">Officer Action</th>
          </tr>
        </thead>
        <tbody>
          <tr
            *ngFor="let row of rows; trackBy: trackByField"
            [class.row--flagged-high]="row.discrepancy?.severity === 'HIGH'"
            [class.row--flagged-medium]="row.discrepancy?.severity === 'MEDIUM'"
            [class.row--approved]="row.currentAction === 'ACCEPTED'"
            [class.row--edited]="row.currentAction === 'EDITED'"
            [class.row--rejected]="row.currentAction === 'REJECTED'"
          >
            <!-- Field label -->
            <td class="field-label">
              <span>{{ row.displayLabel }}</span>
              <span *ngIf="row.discrepancy?.severity === 'HIGH'" class="required-badge">Required Review</span>
            </td>

            <!-- Extracted value -->
            <td class="extracted-value">
              <ng-container *ngIf="!row.isEditing">
                <span class="value" [class.value--missing]="!row.extractedValue">
                  {{ row.extractedValue ?? ' - ' }}
                </span>
                <span *ngIf="row.currentAction === 'EDITED'" class="edited-indicator">
                  ✎ {{ row.editedValue }}
                </span>
              </ng-container>
              <ng-container *ngIf="row.isEditing">
                <input
                  class="edit-input"
                  [value]="row.editedValue ?? row.extractedValue ?? ''"
                  #editInput
                  (keyup.enter)="confirmEdit(row, editInput.value)"
                  (keyup.escape)="cancelEdit(row)"
                  autofocus
                />
                <div class="edit-actions">
                  <button class="btn btn--confirm" (click)="confirmEdit(row, editInput.value)">✓</button>
                  <button class="btn btn--cancel"  (click)="cancelEdit(row)">✕</button>
                </div>
              </ng-container>
            </td>

            <!-- Self-reported value -->
            <td class="reported-value">
              <span *ngIf="row.reportedValue; else noReported" class="value">
                {{ row.reportedValue }}
              </span>
              <ng-template #noReported><span class="value value--na"> - </span></ng-template>
            </td>

            <!-- Discrepancy badge -->
            <td class="discrepancy-cell">
              <ng-container *ngIf="row.discrepancy; else noFlag">
                <div
                  class="discrepancy-badge"
                  [class.discrepancy-badge--high]="row.discrepancy.severity === 'HIGH'"
                  [class.discrepancy-badge--medium]="row.discrepancy.severity === 'MEDIUM'"
                  [class.discrepancy-badge--low]="row.discrepancy.severity === 'LOW'"
                  [title]="row.discrepancy.description"
                >
                  <span class="badge-severity">{{ row.discrepancy.severity }}</span>
                  <span class="badge-type">{{ row.discrepancy.type | discrepancyLabel }}</span>
                  <span *ngIf="row.discrepancy.percentageDifference" class="badge-pct">
                    {{ row.discrepancy.percentageDifference | number:'1.1-1' }}% off
                  </span>
                </div>
              </ng-container>
              <ng-template #noFlag>
                <span class="no-flag">✓ OK</span>
              </ng-template>
            </td>

            <!-- Action buttons -->
            <td class="action-cell">
              <div class="action-group" *ngIf="!readonly">
                <button
                  class="btn btn--accept"
                  [class.btn--active]="row.currentAction === 'ACCEPTED'"
                  (click)="accept(row)"
                  title="Accept extracted value"
                >Accept</button>
                <button
                  class="btn btn--edit"
                  [class.btn--active]="row.currentAction === 'EDITED'"
                  (click)="startEdit(row)"
                  title="Edit extracted value"
                >Edit</button>
                <button
                  class="btn btn--reject"
                  [class.btn--active]="row.currentAction === 'REJECTED'"
                  (click)="reject(row)"
                  title="Reject  -  field cannot be verified"
                >Reject</button>
              </div>
              <span *ngIf="readonly" class="readonly-action readonly-action--{{ row.currentAction | lowercase }}">
                {{ row.currentAction }}
                <span *ngIf="row.editedValue"> → {{ row.editedValue }}</span>
              </span>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
  `,
  styles: [`
    .table-wrapper { overflow-x: auto; }

    .comparison-table {
      width: 100%;
      border-collapse: collapse;
      font-size: 0.875rem;
    }

    th {
      background: #1a2332;
      color: #e2e8f0;
      padding: 0.75rem 1rem;
      text-align: left;
      font-weight: 600;
      letter-spacing: 0.03em;
      text-transform: uppercase;
      font-size: 0.75rem;
    }

    td {
      padding: 0.75rem 1rem;
      border-bottom: 1px solid #e2e8f0;
      vertical-align: middle;
    }

    tr:hover td { background: #f8fafc; }

    .row--flagged-high td { border-left: 3px solid #ef4444; }
    .row--flagged-medium td { border-left: 3px solid #f59e0b; }
    .row--approved td { background: #f0fdf4; }
    .row--edited td { background: #fffbeb; }
    .row--rejected td { background: #fef2f2; opacity: 0.7; }

    .field-label {
      font-weight: 600;
      color: #374151;
      white-space: nowrap;
    }

    .required-badge {
      display: block;
      font-size: 0.65rem;
      font-weight: 500;
      color: #ef4444;
      text-transform: uppercase;
      letter-spacing: 0.05em;
    }

    .value { color: #111827; }
    .value--missing { color: #9ca3af; font-style: italic; }
    .value--na { color: #d1d5db; }

    .edited-indicator {
      display: block;
      font-size: 0.75rem;
      color: #d97706;
      margin-top: 0.25rem;
    }

    .edit-input {
      width: 100%;
      padding: 0.375rem 0.5rem;
      border: 2px solid #3b82f6;
      border-radius: 4px;
      font-size: 0.875rem;
      outline: none;
    }

    .edit-actions {
      display: flex;
      gap: 0.25rem;
      margin-top: 0.25rem;
    }

    .discrepancy-badge {
      display: inline-flex;
      flex-direction: column;
      gap: 0.1rem;
      padding: 0.25rem 0.5rem;
      border-radius: 6px;
      font-size: 0.7rem;
      font-weight: 600;
      cursor: help;
    }

    .discrepancy-badge--high   { background: #fef2f2; color: #dc2626; border: 1px solid #fca5a5; }
    .discrepancy-badge--medium { background: #fffbeb; color: #d97706; border: 1px solid #fcd34d; }
    .discrepancy-badge--low    { background: #eff6ff; color: #2563eb; border: 1px solid #bfdbfe; }

    .badge-severity { text-transform: uppercase; letter-spacing: 0.05em; }
    .badge-type { font-weight: 400; font-size: 0.65rem; }
    .badge-pct { font-size: 0.65rem; opacity: 0.8; }

    .no-flag { color: #10b981; font-size: 0.8rem; }

    .action-group { display: flex; gap: 0.375rem; }

    .btn {
      padding: 0.25rem 0.625rem;
      border: 1px solid transparent;
      border-radius: 4px;
      font-size: 0.75rem;
      font-weight: 500;
      cursor: pointer;
      transition: all 0.1s;
    }

    .btn--accept {
      background: #f0fdf4; color: #166534; border-color: #bbf7d0;
    }
    .btn--accept:hover, .btn--accept.btn--active {
      background: #16a34a; color: #fff;
    }

    .btn--edit {
      background: #fffbeb; color: #92400e; border-color: #fde68a;
    }
    .btn--edit:hover, .btn--edit.btn--active {
      background: #d97706; color: #fff;
    }

    .btn--reject {
      background: #fef2f2; color: #991b1b; border-color: #fca5a5;
    }
    .btn--reject:hover, .btn--reject.btn--active {
      background: #dc2626; color: #fff;
    }

    .btn--confirm { background: #10b981; color: #fff; border-color: #10b981; }
    .btn--cancel  { background: #6b7280; color: #fff; border-color: #6b7280; }

    .readonly-action {
      font-size: 0.75rem;
      font-weight: 600;
      text-transform: uppercase;
      padding: 0.2rem 0.5rem;
      border-radius: 4px;
    }
    .readonly-action--accepted { background: #f0fdf4; color: #166534; }
    .readonly-action--edited   { background: #fffbeb; color: #92400e; }
    .readonly-action--rejected { background: #fef2f2; color: #991b1b; }
  `]
})
export class FieldComparisonTableComponent {
  @Input() rows: FieldReviewRow[] = [];
  @Input() readonly = false;

  @Output() fieldAction = new EventEmitter<FieldActionEvent>();
  @Output() beginEdit   = new EventEmitter<string>();
  @Output() cancelEdit$ = new EventEmitter<string>();

  trackByField(_: number, row: FieldReviewRow) { return row.fieldName; }

  accept(row: FieldReviewRow) {
    this.fieldAction.emit({ fieldName: row.fieldName, action: 'ACCEPTED' });
  }

  startEdit(row: FieldReviewRow) {
    this.beginEdit.emit(row.fieldName);
  }

  confirmEdit(row: FieldReviewRow, value: string) {
    this.fieldAction.emit({ fieldName: row.fieldName, action: 'EDITED', value });
  }

  cancelEdit(row: FieldReviewRow) {
    this.cancelEdit$.emit(row.fieldName);
  }

  reject(row: FieldReviewRow) {
    this.fieldAction.emit({ fieldName: row.fieldName, action: 'REJECTED' });
  }
}
