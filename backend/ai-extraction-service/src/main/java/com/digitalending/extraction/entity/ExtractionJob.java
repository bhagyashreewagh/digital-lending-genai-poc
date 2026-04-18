package com.digitalending.extraction.entity;

import com.digitalending.extraction.model.ExtractionJobResponse.JobStatus;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Persisted extraction job record.
 *
 * extractedDataJson  -  the raw LLM output stored as JSONB for auditability and
 *   downstream reprocessing without re-calling the LLM.
 * approvedDataJson   -  the final officer-approved values. This is what gets
 *   forwarded to the Underwriting Service.
 * discrepanciesJson  -  serialised list of DiscrepancyFlag records.
 *
 * NOTE: raw PII is never stored here. The redaction token map is discarded after
 * the extraction pipeline completes (employee name is restored from the map into
 * approvedDataJson only after the officer confirms it).
 */
@Entity
@Table(name = "extraction_jobs", indexes = {
    @Index(name = "idx_extraction_jobs_application", columnList = "application_id"),
    @Index(name = "idx_extraction_jobs_status", columnList = "status"),
    @Index(name = "idx_extraction_jobs_document", columnList = "document_id")
})
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ExtractionJob {

    @Id
    @Column(name = "job_id", updatable = false, nullable = false)
    private String jobId;

    @Column(name = "application_id", nullable = false)
    private String applicationId;

    @Column(name = "document_id", nullable = false)
    private String documentId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private JobStatus status;

    /** Self-reported income captured at job creation time  -  immutable for audit. */
    @Column(name = "self_reported_annual_income", precision = 15, scale = 2)
    private BigDecimal selfReportedAnnualIncome;

    @Column(name = "self_reported_employer_name")
    private String selfReportedEmployerName;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "extracted_data_json", columnDefinition = "jsonb")
    private String extractedDataJson;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "approved_data_json", columnDefinition = "jsonb")
    private String approvedDataJson;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "discrepancies_json", columnDefinition = "jsonb")
    private String discrepanciesJson;

    @Column(name = "initiated_by")
    private String initiatedBy;

    @Column(name = "reviewed_by")
    private String reviewedBy;

    @Column(name = "review_notes", length = 2000)
    private String reviewNotes;

    @Column(name = "error_message")
    private String errorMessage;

    /** Number of PII tokens redacted before the LLM call  -  stored for compliance audit. */
    @Column(name = "redaction_count")
    private Integer redactionCount;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "completed_at")
    private Instant completedAt;
}
