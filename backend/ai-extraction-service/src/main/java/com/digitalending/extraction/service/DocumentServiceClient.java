package com.digitalending.extraction.service;

import com.digitalending.extraction.exception.ExtractionException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;

/**
 * Client for the Document Service.
 *
 * Responsible for fetching the raw text content of an uploaded document.
 * In production, the Document Service runs AWS Textract on PDF/image uploads
 * and stores the extracted text in S3. This client retrieves that text via
 * the Document Service REST API  -  raw S3 bytes are never fetched directly.
 *
 * The mock profile returns synthetic pay stub text so the POC runs without
 * any live Document Service instance.
 */
@Slf4j
@Service
public class DocumentServiceClient {

    private final WebClient documentServiceWebClient;
    private final boolean mockMode;

    public DocumentServiceClient(
            @Qualifier("documentServiceWebClient") WebClient documentServiceWebClient,
            @org.springframework.beans.factory.annotation.Value("${llm.provider:mock}") String provider) {
        this.documentServiceWebClient = documentServiceWebClient;
        this.mockMode = "mock".equalsIgnoreCase(provider);
    }

    /**
     * Fetches the OCR-extracted text of a document from the Document Service.
     *
     * @param documentId UUID referencing a document record in the Document Service DB
     * @return plaintext content of the document
     */
    public String fetchDocumentText(String documentId) {
        if (mockMode) {
            log.info("[DOC-CLIENT] MOCK: returning synthetic pay stub text for documentId={}", documentId);
            return buildMockPayStubText();
        }

        try {
            log.info("[DOC-CLIENT] Fetching document text for documentId={}", documentId);
            return documentServiceWebClient.get()
                .uri("/api/v1/documents/{id}/text", documentId)
                .retrieve()
                .bodyToMono(String.class)
                .block();
        } catch (WebClientResponseException.NotFound e) {
            throw new ExtractionException("Document not found: " + documentId);
        } catch (WebClientResponseException e) {
            throw new ExtractionException("Document Service error fetching documentId=" + documentId
                + ": HTTP " + e.getStatusCode());
        }
    }

    /**
     * Synthetic pay stub text used in mock/POC mode.
     * Mirrors the format produced by AWS Textract on a standard pay stub PDF.
     * Contains PII that will be redacted by PiiRedactionService before LLM call.
     */
    private String buildMockPayStubText() {
        return """
                MERIDIAN FINANCIAL GROUP LLC
                Pay Stub
                -----------------------------------------------
                Employee: James R. Thornton
                SSN: 542-88-3901
                Employee ID: EMP-00471
                Pay Period: 06/16/2025 - 06/29/2025
                Pay Date: 07/05/2025
                Pay Frequency: Biweekly

                EMPLOYER DETAILS
                Employer: Meridian Financial Group LLC
                EIN: 47-1234567
                Address: 1200 Commerce Blvd, Suite 400, Atlanta, GA 30301

                EARNINGS
                Description          Hours    Rate       Current         YTD
                Regular Salary       -        -          3,269.23        45,769.22
                -----------------------------------------------
                Gross Pay                               3,269.23        45,769.22

                DEDUCTIONS
                Federal Income Tax                        523.08
                State Income Tax                          163.46
                Social Security (6.2%)                    202.69
                Medicare (1.45%)                           47.40
                Health Insurance                           94.15
                401(k) (4%)                               130.77
                -----------------------------------------------
                Total Deductions                          798.08
                Net Pay                                 2,471.15        34,589.80

                PAYMENT DETAILS
                Direct Deposit - Account: ****4892
                Routing: 061000104

                Employee Phone: (404) 555-0147
                Employee Email: j.thornton@email.com
                """;
    }
}
