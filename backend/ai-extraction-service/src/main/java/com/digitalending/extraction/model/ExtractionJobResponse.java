package com.digitalending.extraction.model;

import java.time.Instant;
import java.util.List;

/**
 * API response returned after extraction completes (or fails).
 * This is the payload the Angular dashboard consumes to render the review UI.
 */
public record ExtractionJobResponse(
    String jobId,
    String applicationId,
    String documentId,
    JobStatus status,
    ExtractedPayStubData extractedData,
    List<DiscrepancyFlag> discrepancies,
    ReviewSummary reviewSummary,
    Instant createdAt,
    Instant completedAt,
    String errorMessage
) {
    public enum JobStatus {
        QUEUED,
        PROCESSING,
        PENDING_REVIEW,     // Extraction done; waiting for loan officer approval
        APPROVED,           // Approved; underwriting packet built
        APPROVED_WITH_EDITS,
        REJECTED,
        FAILED              // LLM or downstream error
    }

    /**
     * Quick-look summary surfaced in the pipeline list view.
     */
    public record ReviewSummary(
        int totalDiscrepancies,
        int highSeverityCount,
        int mediumSeverityCount,
        int lowSeverityCount,
        boolean requiresImmediateAttention,
        Double overallConfidence
    ) {}
}
