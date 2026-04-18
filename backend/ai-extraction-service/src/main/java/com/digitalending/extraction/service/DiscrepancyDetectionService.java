package com.digitalending.extraction.service;

import com.digitalending.extraction.model.DiscrepancyFlag;
import com.digitalending.extraction.model.DiscrepancyFlag.DiscrepancyType;
import com.digitalending.extraction.model.DiscrepancyFlag.Severity;
import com.digitalending.extraction.model.ExtractedPayStubData;
import com.digitalending.extraction.model.ExtractedPayStubData.PayFrequency;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Compares AI-extracted pay stub data against applicant self-reported values
 * and produces a list of DiscrepancyFlags for loan officer review.
 *
 * Key checks performed:
 *   1. Income mismatch  -  annualised extracted gross vs self-reported annual income
 *   2. Employer name mismatch  -  fuzzy string comparison
 *   3. Low extraction confidence  -  LLM's own uncertainty signal
 *   4. Missing required fields  -  fields underwriting requires are null
 *   5. YTD consistency check  -  cross-validates period pay against YTD figures
 */
@Slf4j
@Service
public class DiscrepancyDetectionService {

    @Value("${extraction.discrepancy.income-tolerance-pct:5.0}")
    private double incomeTolerancePct;

    @Value("${extraction.discrepancy.max-confidence-threshold:0.6}")
    private double confidenceThreshold;

    private static final List<String> REQUIRED_FIELDS = List.of(
        "employerName", "payPeriodStart", "payPeriodEnd", "payDate",
        "grossPay", "netPay", "ytdGrossEarnings", "payFrequency"
    );

    /**
     * @param extracted           The LLM's extraction result
     * @param selfReportedIncome  Annual income from the loan application
     * @param selfReportedEmployer Employer name from the loan application
     * @return list of discrepancies, empty if everything checks out
     */
    public List<DiscrepancyFlag> detect(
            ExtractedPayStubData extracted,
            BigDecimal selfReportedIncome,
            String selfReportedEmployer) {

        List<DiscrepancyFlag> flags = new ArrayList<>();

        checkRequiredFields(extracted, flags);
        checkIncomeMismatch(extracted, selfReportedIncome, flags);
        checkEmployerMismatch(extracted, selfReportedEmployer, flags);
        checkLowConfidence(extracted, flags);
        checkYtdConsistency(extracted, flags);

        log.info("[DISCREPANCY] Detection complete: {} flag(s) raised", flags.size());
        return flags;
    }

    // -------------------------------------------------------------------------

    private void checkRequiredFields(ExtractedPayStubData d, List<DiscrepancyFlag> flags) {
        if (d.employerName() == null || d.employerName().isBlank()) {
            flags.add(missingField("employerName", "Employer name could not be extracted from the pay stub"));
        }
        if (d.grossPay() == null) {
            flags.add(missingField("grossPay", "Gross pay for this period could not be extracted"));
        }
        if (d.ytdGrossEarnings() == null) {
            flags.add(missingField("ytdGrossEarnings", "Year-to-date gross earnings could not be extracted"));
        }
        if (d.payFrequency() == null) {
            flags.add(missingField("payFrequency", "Pay frequency could not be determined  -  required for income annualisation"));
        }
        if (d.payPeriodStart() == null || d.payPeriodEnd() == null) {
            flags.add(new DiscrepancyFlag(
                DiscrepancyType.DATE_RANGE_ANOMALY,
                "Pay period start or end date could not be extracted",
                Severity.MEDIUM, null, null, null, null
            ));
        }
    }

    private void checkIncomeMismatch(
            ExtractedPayStubData d, BigDecimal selfReportedIncome, List<DiscrepancyFlag> flags) {

        if (d.grossPay() == null || d.payFrequency() == null || selfReportedIncome == null) return;

        BigDecimal annualisedExtracted = annualise(d.grossPay(), d.payFrequency());
        BigDecimal diff = annualisedExtracted.subtract(selfReportedIncome).abs();

        if (selfReportedIncome.compareTo(BigDecimal.ZERO) == 0) return;

        double pctDiff = diff.divide(selfReportedIncome, 6, RoundingMode.HALF_UP)
                             .multiply(BigDecimal.valueOf(100))
                             .doubleValue();

        if (pctDiff > incomeTolerancePct) {
            Severity sev = pctDiff > 20 ? Severity.HIGH : Severity.MEDIUM;
            flags.add(new DiscrepancyFlag(
                DiscrepancyType.INCOME_MISMATCH,
                String.format(
                    "Annualised extracted income ($%.2f) differs from self-reported income ($%.2f) by %.1f%%",
                    annualisedExtracted, selfReportedIncome, pctDiff),
                sev,
                "$" + annualisedExtracted.setScale(2, RoundingMode.HALF_UP),
                "$" + selfReportedIncome.setScale(2, RoundingMode.HALF_UP),
                diff.setScale(2, RoundingMode.HALF_UP),
                pctDiff
            ));
        }
    }

    private void checkEmployerMismatch(
            ExtractedPayStubData d, String selfReportedEmployer, List<DiscrepancyFlag> flags) {

        if (d.employerName() == null || selfReportedEmployer == null) return;
        // Simple normalised comparison  -  production would use fuzzy matching (e.g., Levenshtein)
        String extracted = normalise(d.employerName());
        String reported  = normalise(selfReportedEmployer);

        if (!extracted.contains(reported) && !reported.contains(extracted)) {
            flags.add(new DiscrepancyFlag(
                DiscrepancyType.EMPLOYER_NAME_MISMATCH,
                String.format(
                    "Extracted employer name '%s' does not match self-reported employer '%s'",
                    d.employerName(), selfReportedEmployer),
                Severity.HIGH,
                d.employerName(),
                selfReportedEmployer,
                null, null
            ));
        }
    }

    private void checkLowConfidence(ExtractedPayStubData d, List<DiscrepancyFlag> flags) {
        if (d.confidence() == null) return;
        if (d.confidence() < confidenceThreshold) {
            flags.add(new DiscrepancyFlag(
                DiscrepancyType.LOW_CONFIDENCE_EXTRACTION,
                String.format(
                    "AI extraction confidence is %.0f%%  -  below the %.0f%% threshold. "
                    + "Manual verification recommended.",
                    d.confidence() * 100, confidenceThreshold * 100),
                Severity.MEDIUM,
                String.format("%.2f", d.confidence()),
                String.format(">= %.2f", confidenceThreshold),
                null, null
            ));
        }
    }

    private void checkYtdConsistency(ExtractedPayStubData d, List<DiscrepancyFlag> flags) {
        if (d.grossPay() == null || d.ytdGrossEarnings() == null || d.payFrequency() == null) return;

        // YTD should always be >= single period gross pay
        if (d.ytdGrossEarnings().compareTo(d.grossPay()) < 0) {
            flags.add(new DiscrepancyFlag(
                DiscrepancyType.YTD_INCONSISTENCY,
                String.format(
                    "YTD gross ($%.2f) is less than single period gross ($%.2f)  -  document may be invalid",
                    d.ytdGrossEarnings(), d.grossPay()),
                Severity.HIGH,
                "$" + d.ytdGrossEarnings(),
                "Must be >= $" + d.grossPay(),
                null, null
            ));
        }
    }

    // -------------------------------------------------------------------------

    private BigDecimal annualise(BigDecimal periodAmount, PayFrequency freq) {
        int multiplier = switch (freq) {
            case WEEKLY      -> 52;
            case BIWEEKLY    -> 26;
            case SEMIMONTHLY -> 24;
            case MONTHLY     -> 12;
        };
        return periodAmount.multiply(BigDecimal.valueOf(multiplier)).setScale(2, RoundingMode.HALF_UP);
    }

    private String normalise(String s) {
        return s.toLowerCase()
                .replaceAll("\\b(inc|llc|ltd|corp|co|company|group)\\b", "")
                .replaceAll("[^a-z0-9 ]", "")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private DiscrepancyFlag missingField(String fieldName, String description) {
        return new DiscrepancyFlag(
            DiscrepancyType.MISSING_REQUIRED_FIELD,
            description, Severity.HIGH,
            null, "Required", null, null
        );
    }
}
