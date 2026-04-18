package com.digitalending.extraction.model;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Submitted by the loan officer after reviewing the AI-extracted data.
 *
 * Each field decision represents the loan officer's verdict on one
 * extracted data point. The final approved values (which may differ
 * from the AI extraction if the officer edited them) are persisted
 * and forwarded to the Underwriting Service.
 */
public record ApprovalRequest(

    @NotBlank
    String jobId,

    @NotNull
    ApprovalDecision overallDecision,

    /** Per-field decisions  -  at minimum the loan officer must address all HIGH severity flags. */
    @NotEmpty
    List<FieldDecision> fieldDecisions,

    /** Optional note from the loan officer explaining overrides or rejections. */
    String reviewNotes
) {
    public enum ApprovalDecision {
        APPROVED,           // All fields accepted; ready for underwriting packet
        APPROVED_WITH_EDITS,// Loan officer corrected one or more fields
        REJECTED            // Requires manual document review; will not proceed to underwriting
    }

    /**
     * Loan officer's decision on a single extracted field.
     */
    public record FieldDecision(
        @NotBlank String fieldName,
        @NotNull FieldAction action,
        /** Overridden value if action == EDITED. Null for ACCEPTED/REJECTED. */
        String overriddenValue
    ) {
        public enum FieldAction {
            ACCEPTED,  // LLM extraction is correct
            EDITED,    // Officer corrected the value
            REJECTED   // Field cannot be verified; underwriting service must handle missing data
        }
    }
}
