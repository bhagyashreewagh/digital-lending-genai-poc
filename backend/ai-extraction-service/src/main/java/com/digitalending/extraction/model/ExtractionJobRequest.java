package com.digitalending.extraction.model;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

/**
 * Request payload to initiate a pay stub extraction job.
 * The documentId references a document already persisted in the Document Service.
 * selfReportedAnnualIncome is pulled from the Application Service at request time
 * so that discrepancy detection can compare against it immediately.
 */
public record ExtractionJobRequest(

    @NotBlank(message = "applicationId is required")
    String applicationId,

    @NotBlank(message = "documentId is required")
    String documentId,

    /** The gross annual income the applicant self-declared on their loan application. */
    @NotNull(message = "selfReportedAnnualIncome is required for discrepancy detection")
    BigDecimal selfReportedAnnualIncome,

    /** The applicant's self-reported employer name, for cross-validation. */
    String selfReportedEmployerName,

    /** Loan officer who triggered extraction  -  populated from JWT subject. */
    String initiatedBy
) {}
