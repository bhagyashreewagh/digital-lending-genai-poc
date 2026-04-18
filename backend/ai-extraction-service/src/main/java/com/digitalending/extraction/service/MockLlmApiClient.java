package com.digitalending.extraction.service;

import com.digitalending.extraction.model.ExtractedPayStubData;
import com.digitalending.extraction.model.ExtractedPayStubData.PayFrequency;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Deterministic mock LLM client for the POC.
 *
 * Returns realistic pay stub extraction data without calling any external API.
 * Simulates a biweekly salaried employee earning $85k/year  -  chosen because
 * it exercises the discrepancy detection path when the applicant's self-reported
 * income is set to a different value in the test fixture.
 *
 * Active when spring.profiles.active contains "mock" (the default profile).
 * To swap in the real OpenAI client, set LLM_PROVIDER=openai and ensure
 * LLM_API_KEY is populated in the environment.
 */
@Slf4j
@Service
@Profile("mock")
public class MockLlmApiClient implements LlmApiClient {

    // Simulated annual salary: $85,000
    // Biweekly gross pay: 85000 / 26 = ~$3,269.23
    private static final BigDecimal BIWEEKLY_GROSS = new BigDecimal("3269.23");
    private static final BigDecimal BIWEEKLY_NET   = new BigDecimal("2471.15");

    // 14 pay periods elapsed at time of this pay stub (early July)
    private static final BigDecimal YTD_GROSS = BIWEEKLY_GROSS.multiply(new BigDecimal("14"));
    private static final BigDecimal YTD_NET   = BIWEEKLY_NET.multiply(new BigDecimal("14"));

    @Override
    public ExtractedPayStubData extract(String redactedText, String applicationId) {
        log.info("[MOCK-LLM] Returning stubbed extraction for applicationId={}", applicationId);

        // In production this would parse the LLM JSON response.
        // The mock mirrors what a well-formed GPT-4o response would deserialize to.
        return new ExtractedPayStubData(
            "Meridian Financial Group LLC",        // employerName (redaction token restored upstream)
            "47-1234567",                          // employerId (EIN)
            "[PERSON_0]",                          // employeeName  -  token; restored by extraction service
            LocalDate.of(2025, 6, 16),             // payPeriodStart
            LocalDate.of(2025, 6, 29),             // payPeriodEnd
            LocalDate.of(2025, 7, 5),              // payDate
            BIWEEKLY_GROSS,                        // grossPay
            BIWEEKLY_NET,                          // netPay
            YTD_GROSS,                             // ytdGrossEarnings
            YTD_NET,                               // ytdNetEarnings
            null,                                  // regularHours (salaried)
            null,                                  // overtimeHours
            null,                                  // hourlyRate (salaried)
            PayFrequency.BIWEEKLY,
            0.92                                   // confidence
        );
    }
}
