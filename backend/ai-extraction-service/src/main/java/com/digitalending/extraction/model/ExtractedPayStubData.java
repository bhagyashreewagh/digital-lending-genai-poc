package com.digitalending.extraction.model;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Structured financial data extracted by the LLM from a pay stub.
 * This is the raw LLM output  -  not yet human-approved.
 *
 * Field names match the underwriting packet schema so approved values
 * can be forwarded to the Underwriting Service without transformation.
 */
public record ExtractedPayStubData(

    @JsonProperty("employerName")
    String employerName,

    @JsonProperty("employerId")
    String employerId,           // EIN if present

    @JsonProperty("employeeName")
    String employeeName,         // WILL be redacted before LLM; restored from redaction map

    @JsonProperty("payPeriodStart")
    LocalDate payPeriodStart,

    @JsonProperty("payPeriodEnd")
    LocalDate payPeriodEnd,

    @JsonProperty("payDate")
    LocalDate payDate,

    /** Gross earnings for this pay period only. */
    @JsonProperty("grossPay")
    BigDecimal grossPay,

    /** Net take-home for this pay period. */
    @JsonProperty("netPay")
    BigDecimal netPay,

    /** Year-to-date gross earnings at time of this pay stub. */
    @JsonProperty("ytdGrossEarnings")
    BigDecimal ytdGrossEarnings,

    /** Year-to-date net earnings. */
    @JsonProperty("ytdNetEarnings")
    BigDecimal ytdNetEarnings,

    @JsonProperty("regularHours")
    Double regularHours,

    @JsonProperty("overtimeHours")
    Double overtimeHours,

    @JsonProperty("hourlyRate")
    BigDecimal hourlyRate,       // null for salaried employees

    @JsonProperty("payFrequency")
    PayFrequency payFrequency,

    /**
     * LLM's self-reported confidence in the extraction (0.0-1.0).
     * Values below the configured threshold trigger a low-confidence discrepancy flag.
     */
    @JsonProperty("confidence")
    Double confidence
) {
    public enum PayFrequency {
        WEEKLY, BIWEEKLY, SEMIMONTHLY, MONTHLY
    }
}
