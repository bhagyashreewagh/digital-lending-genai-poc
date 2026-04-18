package com.digitalending.extraction.service;

import com.digitalending.extraction.model.DiscrepancyFlag;
import com.digitalending.extraction.model.DiscrepancyFlag.DiscrepancyType;
import com.digitalending.extraction.model.DiscrepancyFlag.Severity;
import com.digitalending.extraction.model.ExtractedPayStubData;
import com.digitalending.extraction.model.ExtractedPayStubData.PayFrequency;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DiscrepancyDetectionServiceTest {

    private DiscrepancyDetectionService service;

    @BeforeEach
    void setUp() {
        service = new DiscrepancyDetectionService();
        ReflectionTestUtils.setField(service, "incomeTolerancePct", 5.0);
        ReflectionTestUtils.setField(service, "confidenceThreshold", 0.6);
    }

    private ExtractedPayStubData validExtraction() {
        return new ExtractedPayStubData(
            "Meridian Financial Group LLC", "47-1234567", "James Thornton",
            LocalDate.of(2025, 6, 16), LocalDate.of(2025, 6, 29), LocalDate.of(2025, 7, 5),
            new BigDecimal("3269.23"), new BigDecimal("2471.15"),
            new BigDecimal("45769.22"), new BigDecimal("34589.80"),
            null, null, null,
            PayFrequency.BIWEEKLY, 0.92
        );
    }

    @Nested
    @DisplayName("Income mismatch detection")
    class IncomeMismatch {

        @Test
        void no_flag_when_income_within_tolerance() {
            // Annualised: 3269.23 * 26 = 85,000 (approx)
            BigDecimal selfReported = new BigDecimal("85000.00");
            List<DiscrepancyFlag> flags = service.detect(validExtraction(), selfReported, "Meridian Financial Group");
            assertThat(flags).noneMatch(f -> f.type() == DiscrepancyType.INCOME_MISMATCH);
        }

        @Test
        void medium_severity_flag_when_income_differs_by_10_percent() {
            BigDecimal selfReported = new BigDecimal("95000.00");
            List<DiscrepancyFlag> flags = service.detect(validExtraction(), selfReported, "Meridian Financial Group");
            assertThat(flags)
                .filteredOn(f -> f.type() == DiscrepancyType.INCOME_MISMATCH)
                .hasSize(1)
                .first()
                .satisfies(f -> assertThat(f.severity()).isEqualTo(Severity.MEDIUM));
        }

        @Test
        void high_severity_flag_when_income_differs_by_more_than_20_percent() {
            BigDecimal selfReported = new BigDecimal("120000.00");
            List<DiscrepancyFlag> flags = service.detect(validExtraction(), selfReported, "Meridian Financial Group");
            assertThat(flags)
                .filteredOn(f -> f.type() == DiscrepancyType.INCOME_MISMATCH)
                .hasSize(1)
                .first()
                .satisfies(f -> assertThat(f.severity()).isEqualTo(Severity.HIGH));
        }

        @Test
        void no_flag_when_self_reported_income_is_null() {
            List<DiscrepancyFlag> flags = service.detect(validExtraction(), null, "Meridian");
            assertThat(flags).noneMatch(f -> f.type() == DiscrepancyType.INCOME_MISMATCH);
        }
    }

    @Nested
    @DisplayName("Employer mismatch detection")
    class EmployerMismatch {

        @Test
        void no_flag_when_employer_names_match_loosely() {
            // "Meridian Financial Group LLC" vs "Meridian Financial Group"  -  partial match
            List<DiscrepancyFlag> flags = service.detect(
                validExtraction(), new BigDecimal("85000"), "Meridian Financial Group");
            assertThat(flags).noneMatch(f -> f.type() == DiscrepancyType.EMPLOYER_NAME_MISMATCH);
        }

        @Test
        void high_severity_flag_when_employer_names_completely_differ() {
            List<DiscrepancyFlag> flags = service.detect(
                validExtraction(), new BigDecimal("85000"), "Apex Technology Inc");
            assertThat(flags)
                .filteredOn(f -> f.type() == DiscrepancyType.EMPLOYER_NAME_MISMATCH)
                .hasSize(1)
                .first()
                .satisfies(f -> assertThat(f.severity()).isEqualTo(Severity.HIGH));
        }
    }

    @Nested
    @DisplayName("Low confidence detection")
    class LowConfidence {

        @Test
        void flags_low_confidence_extraction() {
            ExtractedPayStubData lowConfidence = new ExtractedPayStubData(
                "Meridian Financial Group LLC", null, "James Thornton",
                LocalDate.of(2025, 6, 16), LocalDate.of(2025, 6, 29), LocalDate.of(2025, 7, 5),
                new BigDecimal("3269.23"), new BigDecimal("2471.15"),
                new BigDecimal("45769.22"), new BigDecimal("34589.80"),
                null, null, null, PayFrequency.BIWEEKLY,
                0.45   // Below threshold of 0.6
            );
            List<DiscrepancyFlag> flags = service.detect(lowConfidence, new BigDecimal("85000"), "Meridian");
            assertThat(flags)
                .anyMatch(f -> f.type() == DiscrepancyType.LOW_CONFIDENCE_EXTRACTION);
        }

        @Test
        void no_flag_when_confidence_above_threshold() {
            List<DiscrepancyFlag> flags = service.detect(validExtraction(), new BigDecimal("85000"), "Meridian");
            assertThat(flags).noneMatch(f -> f.type() == DiscrepancyType.LOW_CONFIDENCE_EXTRACTION);
        }
    }

    @Nested
    @DisplayName("YTD consistency check")
    class YtdConsistency {

        @Test
        void flags_ytd_less_than_period_gross() {
            ExtractedPayStubData badYtd = new ExtractedPayStubData(
                "Meridian Financial Group LLC", null, "James Thornton",
                LocalDate.of(2025, 6, 16), LocalDate.of(2025, 6, 29), LocalDate.of(2025, 7, 5),
                new BigDecimal("3269.23"), new BigDecimal("2471.15"),
                new BigDecimal("1000.00"),  // YTD < gross pay  -  invalid
                new BigDecimal("800.00"),
                null, null, null, PayFrequency.BIWEEKLY, 0.92
            );
            List<DiscrepancyFlag> flags = service.detect(badYtd, new BigDecimal("85000"), "Meridian");
            assertThat(flags)
                .anyMatch(f -> f.type() == DiscrepancyType.YTD_INCONSISTENCY
                    && f.severity() == Severity.HIGH);
        }
    }

    @Nested
    @DisplayName("Missing required field detection")
    class MissingFields {

        @Test
        void flags_missing_gross_pay() {
            ExtractedPayStubData missingPay = new ExtractedPayStubData(
                "Meridian Financial Group LLC", null, "James Thornton",
                LocalDate.of(2025, 6, 16), LocalDate.of(2025, 6, 29), LocalDate.of(2025, 7, 5),
                null,   // missing
                new BigDecimal("2471.15"), new BigDecimal("45769.22"), new BigDecimal("34589.80"),
                null, null, null, PayFrequency.BIWEEKLY, 0.92
            );
            List<DiscrepancyFlag> flags = service.detect(missingPay, new BigDecimal("85000"), "Meridian");
            assertThat(flags)
                .anyMatch(f -> f.type() == DiscrepancyType.MISSING_REQUIRED_FIELD
                    && f.severity() == Severity.HIGH);
        }

        @Test
        void flags_missing_employer_name() {
            ExtractedPayStubData missingEmployer = new ExtractedPayStubData(
                null, null, "James Thornton",
                LocalDate.of(2025, 6, 16), LocalDate.of(2025, 6, 29), LocalDate.of(2025, 7, 5),
                new BigDecimal("3269.23"), new BigDecimal("2471.15"),
                new BigDecimal("45769.22"), new BigDecimal("34589.80"),
                null, null, null, PayFrequency.BIWEEKLY, 0.92
            );
            List<DiscrepancyFlag> flags = service.detect(missingEmployer, new BigDecimal("85000"), null);
            assertThat(flags)
                .anyMatch(f -> f.type() == DiscrepancyType.MISSING_REQUIRED_FIELD);
        }
    }

    @Test
    @DisplayName("Clean extraction produces no flags")
    void clean_extraction_produces_no_flags() {
        List<DiscrepancyFlag> flags = service.detect(
            validExtraction(),
            new BigDecimal("85000.00"),
            "Meridian Financial Group"
        );
        assertThat(flags).isEmpty();
    }
}
