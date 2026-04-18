package com.digitalending.extraction.service;

import com.digitalending.extraction.model.RedactionResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PiiRedactionServiceTest {

    private PiiRedactionService service;

    @BeforeEach
    void setUp() {
        service = new PiiRedactionService();
    }

    @Nested
    @DisplayName("SSN redaction")
    class SsnRedaction {

        @Test
        void redacts_hyphenated_ssn() {
            RedactionResult result = service.redact("SSN: 123-45-6789");
            assertThat(result.redactedText()).doesNotContain("123-45-6789");
            assertThat(result.redactedText()).contains("[SSN_0]");
            assertThat(result.tokenMap()).containsValue("123-45-6789");
            assertThat(result.redactionCount()).isEqualTo(1);
        }

        @Test
        void redacts_ssn_without_hyphens() {
            RedactionResult result = service.redact("Social Security: 542883901");
            assertThat(result.redactedText()).doesNotContain("542883901");
            assertThat(result.redactionCount()).isGreaterThanOrEqualTo(1);
        }

        @Test
        void assigns_same_token_for_duplicate_ssn() {
            RedactionResult result = service.redact("SSN: 123-45-6789 and again SSN: 123-45-6789");
            long tokenCount = result.tokenMap().values().stream()
                .filter("123-45-6789"::equals).count();
            assertThat(tokenCount).isEqualTo(1);
        }
    }

    @Nested
    @DisplayName("Account number redaction")
    class AccountRedaction {

        @Test
        void redacts_account_number_with_label() {
            RedactionResult result = service.redact("Account: 12345678901");
            assertThat(result.redactedText()).doesNotContain("12345678901");
            assertThat(result.tokenMap()).containsValue("12345678901");
        }

        @Test
        void redacts_partially_masked_account() {
            RedactionResult result = service.redact("Account: ****4892");
            assertThat(result.redactedText()).doesNotContain("****4892");
        }
    }

    @Nested
    @DisplayName("Phone and email redaction")
    class ContactRedaction {

        @Test
        void redacts_us_phone_number() {
            RedactionResult result = service.redact("Phone: (404) 555-0147");
            assertThat(result.redactedText()).doesNotContain("555-0147");
            assertThat(result.tokenMap()).containsValue("(404) 555-0147");
        }

        @Test
        void redacts_email_address() {
            RedactionResult result = service.redact("Email: j.thornton@email.com");
            assertThat(result.redactedText()).doesNotContain("j.thornton@email.com");
        }
    }

    @Nested
    @DisplayName("Employee name redaction")
    class NameRedaction {

        @Test
        void redacts_labeled_employee_name() {
            RedactionResult result = service.redact("Employee: James R. Thornton\nPay Date: 07/05/2025");
            assertThat(result.redactedText()).doesNotContain("James");
            assertThat(result.redactedText()).contains("[PERSON_0]");
            // Non-PII content preserved
            assertThat(result.redactedText()).contains("Pay Date: 07/05/2025");
        }

        @Test
        void redacts_name_with_name_label() {
            RedactionResult result = service.redact("Name: Sarah J. Mitchell");
            assertThat(result.redactedText()).doesNotContain("Sarah");
            assertThat(result.tokenMap()).containsValue("Sarah J. Mitchell");
        }
    }

    @Nested
    @DisplayName("Full pay stub redaction")
    class FullPayStubRedaction {

        @Test
        void redacts_all_pii_from_realistic_pay_stub() {
            String payStub = """
                Employee: James R. Thornton
                SSN: 542-88-3901
                Account: ****4892
                Routing: 061000104
                Phone: (404) 555-0147
                Email: j.thornton@email.com
                Gross Pay: 3,269.23
                Employer: Meridian Financial Group LLC
                """;

            RedactionResult result = service.redact(payStub);

            assertThat(result.redactedText())
                .doesNotContain("James")
                .doesNotContain("542-88-3901")
                .doesNotContain("061000104")
                .doesNotContain("555-0147")
                .doesNotContain("j.thornton@email.com");

            // Non-PII financial data MUST be preserved for LLM extraction
            assertThat(result.redactedText()).contains("3,269.23");
            assertThat(result.redactedText()).contains("Meridian Financial Group LLC");

            assertThat(result.redactionCount()).isGreaterThanOrEqualTo(4);
        }
    }

    @Nested
    @DisplayName("Edge cases")
    class EdgeCases {

        @Test
        void handles_null_input_gracefully() {
            RedactionResult result = service.redact(null);
            assertThat(result.redactedText()).isEmpty();
            assertThat(result.tokenMap()).isEmpty();
            assertThat(result.redactionCount()).isZero();
        }

        @Test
        void handles_blank_input_gracefully() {
            RedactionResult result = service.redact("   ");
            assertThat(result.redactedText()).isBlank();
            assertThat(result.redactionCount()).isZero();
        }

        @Test
        void preserves_non_pii_financial_figures() {
            RedactionResult result = service.redact("Gross Pay: 3,269.23  YTD: 45,769.22");
            assertThat(result.redactedText()).contains("3,269.23");
            assertThat(result.redactedText()).contains("45,769.22");
        }
    }
}
