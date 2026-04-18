package com.digitalending.extraction.model;

import java.math.BigDecimal;

/**
 * Represents a single discrepancy detected between the AI-extracted data
 * and the applicant's self-reported information.
 *
 * Surfaced to the loan officer for human review before any data flows
 * downstream to the Underwriting Service.
 */
public record DiscrepancyFlag(

    /** Machine-readable identifier for the type of discrepancy. */
    DiscrepancyType type,

    /** Human-readable description for the loan officer dashboard. */
    String description,

    /** Severity level to drive UI colour-coding and routing rules. */
    Severity severity,

    /** The extracted value (as a string for display regardless of underlying type). */
    String extractedValue,

    /** The self-reported value from the loan application. */
    String reportedValue,

    /** Absolute difference where applicable (income comparison etc.). */
    BigDecimal absoluteDifference,

    /** Percentage difference where applicable. */
    Double percentageDifference
) {
    public enum DiscrepancyType {
        INCOME_MISMATCH,          // Annualised extracted income vs self-reported income
        EMPLOYER_NAME_MISMATCH,   // Extracted employer doesn't match application
        LOW_CONFIDENCE_EXTRACTION,// LLM confidence below configured threshold
        MISSING_REQUIRED_FIELD,   // A required field could not be extracted
        DATE_RANGE_ANOMALY,       // Pay period dates look inconsistent
        YTD_INCONSISTENCY         // YTD figures inconsistent with period figures
    }

    public enum Severity {
        HIGH,    // Block submission; requires explicit loan officer override
        MEDIUM,  // Flag for review; can be approved after acknowledgement
        LOW      // Informational; auto-clears on approval
    }
}
