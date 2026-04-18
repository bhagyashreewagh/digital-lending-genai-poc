package com.digitalending.extraction.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

import java.util.Map;

/**
 * Client for the Application Service.
 *
 * Two integration points:
 *
 *   notifyExtractionReady  -  fires a webhook so the Angular dashboard badge
 *     updates without polling. Non-critical; failure is logged, not thrown.
 *
 *   submitApprovedExtractionData  -  delivers the human-approved financial data
 *     to the Application Service, which assembles the underwriting packet and
 *     forwards it to the Underwriting Service. This is the one-way gate:
 *     data only flows downstream AFTER loan officer approval.
 *
 * Both calls are fire-and-forget (@Async) so they don't block the approval
 * response to the loan officer.
 */
@Slf4j
@Service
public class ApplicationServiceClient {

    private final WebClient applicationServiceWebClient;
    private final boolean mockMode;

    public ApplicationServiceClient(
            @Qualifier("applicationServiceWebClient") WebClient applicationServiceWebClient,
            @Value("${llm.provider:mock}") String provider) {
        this.applicationServiceWebClient = applicationServiceWebClient;
        this.mockMode = "mock".equalsIgnoreCase(provider);
    }

    /**
     * Notifies the Application Service that an extraction is ready for review.
     * Updates the pipeline status badge on the loan officer dashboard.
     */
    @Async
    public void notifyExtractionReady(String applicationId, String jobId, int discrepancyCount) {
        if (mockMode) {
            log.info("[APP-CLIENT] MOCK: notifyExtractionReady applicationId={} jobId={} discrepancies={}",
                applicationId, jobId, discrepancyCount);
            return;
        }

        try {
            applicationServiceWebClient.post()
                .uri("/api/v1/applications/{id}/extraction-events", applicationId)
                .bodyValue(Map.of(
                    "jobId", jobId,
                    "event", "EXTRACTION_READY",
                    "discrepancyCount", discrepancyCount
                ))
                .retrieve()
                .toBodilessEntity()
                .block();
            log.info("[APP-CLIENT] Notified Application Service: applicationId={} jobId={}",
                applicationId, jobId);
        } catch (Exception e) {
            // Non-critical  -  dashboard will pick up status on next poll
            log.warn("[APP-CLIENT] Failed to notify Application Service for applicationId={}: {}",
                applicationId, e.getMessage());
        }
    }

    /**
     * Submits the loan-officer-approved extraction data to the Application Service.
     * The Application Service assembles the full underwriting packet and routes it
     * to the Underwriting Service. This is the downstream gate.
     *
     * @param approvedDataJson JSON string of the approved ExtractedPayStubData
     */
    @Async
    public void submitApprovedExtractionData(String applicationId, String jobId, String approvedDataJson) {
        if (mockMode) {
            log.info("[APP-CLIENT] MOCK: submitApprovedExtractionData applicationId={} jobId={}",
                applicationId, jobId);
            return;
        }

        try {
            applicationServiceWebClient.put()
                .uri("/api/v1/applications/{id}/extraction/{jobId}/approve", applicationId, jobId)
                .bodyValue(approvedDataJson)
                .retrieve()
                .toBodilessEntity()
                .block();
            log.info("[APP-CLIENT] Approved extraction data submitted: applicationId={} jobId={}",
                applicationId, jobId);
        } catch (Exception e) {
            log.error("[APP-CLIENT] CRITICAL: Failed to submit approved extraction for applicationId={} jobId={}: {}",
                applicationId, jobId, e.getMessage(), e);
            // In production: push to a dead-letter queue / alert on-call
        }
    }
}
