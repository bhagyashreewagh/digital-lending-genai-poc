package com.digitalending.extraction.controller;

import com.digitalending.extraction.model.ApprovalRequest;
import com.digitalending.extraction.model.ExtractionJobRequest;
import com.digitalending.extraction.model.ExtractionJobResponse;
import com.digitalending.extraction.service.PayStubExtractionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * REST API for the AI pay stub extraction workflow.
 *
 * Versioned under /api/v1/extractions to match the platform's API conventions.
 *
 * Endpoints:
 *   POST   /api/v1/extractions           -  trigger extraction for a document
 *   GET    /api/v1/extractions/{jobId}   -  poll job status / get results
 *   GET    /api/v1/extractions?applicationId={id}  -  all jobs for an application
 *   POST   /api/v1/extractions/{jobId}/approve  -  loan officer submits decision
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/extractions")
@RequiredArgsConstructor
@Tag(name = "AI Extraction", description = "GenAI pay stub data extraction and human review workflow")
public class ExtractionController {

    private final PayStubExtractionService extractionService;

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    @PreAuthorize("hasAnyRole('LOAN_OFFICER', 'ADMIN')")
    @Operation(summary = "Trigger a new pay stub extraction job")
    public ExtractionJobResponse triggerExtraction(
            @Valid @RequestBody ExtractionJobRequest request,
            @AuthenticationPrincipal Jwt jwt) {

        String userId = jwt != null ? jwt.getSubject() : "system";
        log.info("[CONTROLLER] Extraction triggered applicationId={} documentId={} by={}",
            request.applicationId(), request.documentId(), userId);

        // Inject the authenticated user's ID  -  don't trust the client to supply it
        ExtractionJobRequest enriched = new ExtractionJobRequest(
            request.applicationId(),
            request.documentId(),
            request.selfReportedAnnualIncome(),
            request.selfReportedEmployerName(),
            userId
        );

        return extractionService.initiateExtraction(enriched);
    }

    @GetMapping("/{jobId}")
    @PreAuthorize("hasAnyRole('LOAN_OFFICER', 'UNDERWRITER', 'ADMIN')")
    @Operation(summary = "Get extraction job status and results")
    public ExtractionJobResponse getJob(@PathVariable String jobId) {
        return extractionService.getJob(jobId);
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('LOAN_OFFICER', 'UNDERWRITER', 'ADMIN')")
    @Operation(summary = "List all extraction jobs for an application")
    public List<ExtractionJobResponse> getJobsForApplication(
            @RequestParam String applicationId) {
        return extractionService.getJobsForApplication(applicationId);
    }

    @PostMapping("/{jobId}/approve")
    @PreAuthorize("hasAnyRole('LOAN_OFFICER', 'ADMIN')")
    @Operation(summary = "Submit loan officer approval decision for extracted data")
    public ResponseEntity<ExtractionJobResponse> submitApproval(
            @PathVariable String jobId,
            @Valid @RequestBody ApprovalRequest approval,
            @AuthenticationPrincipal Jwt jwt) {

        String userId = jwt != null ? jwt.getSubject() : "system";
        log.info("[CONTROLLER] Approval submitted jobId={} decision={} by={}",
            jobId, approval.overallDecision(), userId);

        ExtractionJobResponse response = extractionService.submitApproval(jobId, approval, userId);
        return ResponseEntity.ok(response);
    }
}
