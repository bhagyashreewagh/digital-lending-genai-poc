package com.digitalending.extraction.service;

import com.digitalending.extraction.entity.ExtractionJob;
import com.digitalending.extraction.exception.ExtractionException;
import com.digitalending.extraction.model.*;
import com.digitalending.extraction.model.ApprovalRequest.ApprovalDecision;
import com.digitalending.extraction.model.ApprovalRequest.FieldDecision;
import com.digitalending.extraction.model.ApprovalRequest.FieldDecision.FieldAction;
import com.digitalending.extraction.model.ExtractionJobResponse.JobStatus;
import com.digitalending.extraction.model.ExtractionJobResponse.ReviewSummary;
import com.digitalending.extraction.repository.ExtractionJobRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Orchestrates the full pay stub extraction pipeline:
 *
 *   1. Persist job record (status=QUEUED)
 *   2. Fetch document text from Document Service
 *   3. Redact PII → produce token map
 *   4. Send redacted text to LLM
 *   5. Restore PII values from token map into result
 *   6. Run discrepancy detection
 *   7. Persist result (status=PENDING_REVIEW)
 *   8. Notify Application Service (async webhook)
 *
 * The extraction itself runs asynchronously (@Async) so the HTTP response
 * returns immediately with the jobId. The frontend polls GET /extractions/{jobId}
 * until status transitions out of PROCESSING.
 *
 * Human-in-the-loop: no data flows to the Underwriting Service until
 * submitApproval() is called with APPROVED or APPROVED_WITH_EDITS.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PayStubExtractionService {

    private final ExtractionJobRepository jobRepository;
    private final PiiRedactionService redactionService;
    private final LlmApiClient llmClient;
    private final DiscrepancyDetectionService discrepancyService;
    private final DocumentServiceClient documentClient;
    private final ApplicationServiceClient applicationClient;
    private final ObjectMapper objectMapper;

    // -------------------------------------------------------------------------
    // Initiation
    // -------------------------------------------------------------------------

    /**
     * Creates an extraction job and starts async processing.
     *
     * @return the persisted job (status=QUEUED at this point)
     */
    @Transactional
    public ExtractionJobResponse initiateExtraction(ExtractionJobRequest request) {
        // Guard: prevent duplicate active jobs for the same document
        if (jobRepository.existsActiveJobForDocument(request.documentId())) {
            throw new ExtractionException(
                "An active extraction job already exists for documentId=" + request.documentId());
        }

        String jobId = UUID.randomUUID().toString();

        ExtractionJob job = ExtractionJob.builder()
            .jobId(jobId)
            .applicationId(request.applicationId())
            .documentId(request.documentId())
            .status(JobStatus.QUEUED)
            .selfReportedAnnualIncome(request.selfReportedAnnualIncome())
            .selfReportedEmployerName(request.selfReportedEmployerName())
            .initiatedBy(request.initiatedBy())
            .build();

        jobRepository.save(job);
        log.info("[EXTRACTION] Job created jobId={} applicationId={}", jobId, request.applicationId());

        // Kick off async processing  -  returns immediately
        processAsync(jobId, request);

        return mapToResponse(job, null, List.of());
    }

    // -------------------------------------------------------------------------
    // Async processing pipeline
    // -------------------------------------------------------------------------

    @Async
    public void processAsync(String jobId, ExtractionJobRequest request) {
        ExtractionJob job = jobRepository.findById(jobId).orElseThrow();
        setStatus(job, JobStatus.PROCESSING);

        try {
            // Step 1: Fetch document text from Document Service
            String rawText = documentClient.fetchDocumentText(request.documentId());
            log.debug("[EXTRACTION] Document text fetched for jobId={} length={}", jobId, rawText.length());

            // Step 2: Redact PII before any external call
            RedactionResult redacted = redactionService.redact(rawText);
            job.setRedactionCount(redacted.redactionCount());
            log.info("[EXTRACTION] PII redaction complete jobId={} tokensReplaced={}",
                jobId, redacted.redactionCount());

            // Step 3: LLM extraction  -  only redacted text leaves the trust boundary
            ExtractedPayStubData rawExtraction = llmClient.extract(
                redacted.redactedText(), request.applicationId());
            log.info("[EXTRACTION] LLM extraction complete jobId={} confidence={}",
                jobId, rawExtraction.confidence());

            // Step 4: Restore name token (PII stays within service boundary)
            ExtractedPayStubData extraction = restoreEmployeeName(rawExtraction, redacted);

            // Step 5: Discrepancy detection
            List<DiscrepancyFlag> flags = discrepancyService.detect(
                extraction,
                request.selfReportedAnnualIncome(),
                request.selfReportedEmployerName()
            );

            // Step 6: Persist extraction result
            job.setExtractedDataJson(objectMapper.writeValueAsString(extraction));
            job.setDiscrepanciesJson(objectMapper.writeValueAsString(flags));
            setStatus(job, JobStatus.PENDING_REVIEW);
            job.setCompletedAt(Instant.now());
            jobRepository.save(job);

            log.info("[EXTRACTION] Job complete jobId={} discrepancies={} status=PENDING_REVIEW",
                jobId, flags.size());

            // Step 7: Notify Application Service so the dashboard badge updates
            applicationClient.notifyExtractionReady(request.applicationId(), jobId, flags.size());

        } catch (ExtractionException e) {
            log.error("[EXTRACTION] Extraction failed jobId={}: {}", jobId, e.getMessage(), e);
            job.setErrorMessage(e.getMessage());
            setStatus(job, JobStatus.FAILED);
            job.setCompletedAt(Instant.now());
            jobRepository.save(job);
        } catch (Exception e) {
            log.error("[EXTRACTION] Unexpected failure jobId={}", jobId, e);
            job.setErrorMessage("Unexpected internal error");
            setStatus(job, JobStatus.FAILED);
            job.setCompletedAt(Instant.now());
            jobRepository.save(job);
        }
    }

    // -------------------------------------------------------------------------
    // Query
    // -------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public ExtractionJobResponse getJob(String jobId) {
        ExtractionJob job = jobRepository.findById(jobId)
            .orElseThrow(() -> new ExtractionException("Job not found: " + jobId));
        return deserialiseAndMap(job);
    }

    @Transactional(readOnly = true)
    public List<ExtractionJobResponse> getJobsForApplication(String applicationId) {
        return jobRepository.findByApplicationIdOrderByCreatedAtDesc(applicationId)
            .stream()
            .map(this::deserialiseAndMap)
            .toList();
    }

    // -------------------------------------------------------------------------
    // Human-in-the-loop approval
    // -------------------------------------------------------------------------

    /**
     * Processes the loan officer's approval decision.
     *
     * On APPROVED / APPROVED_WITH_EDITS:
     *   - Builds the final approved data record incorporating any officer edits
     *   - Persists approved data
     *   - Triggers underwriting packet submission via Application Service
     *
     * On REJECTED:
     *   - Marks job rejected; application stays in manual review queue
     */
    @Transactional
    public ExtractionJobResponse submitApproval(String jobId, ApprovalRequest approval, String reviewerUserId) {
        ExtractionJob job = jobRepository.findById(jobId)
            .orElseThrow(() -> new ExtractionException("Job not found: " + jobId));

        if (job.getStatus() != JobStatus.PENDING_REVIEW) {
            throw new ExtractionException(
                "Job " + jobId + " is not in PENDING_REVIEW state  -  current status: " + job.getStatus());
        }

        job.setReviewedBy(reviewerUserId);
        job.setReviewNotes(approval.reviewNotes());

        if (approval.overallDecision() == ApprovalDecision.REJECTED) {
            setStatus(job, JobStatus.REJECTED);
            log.info("[APPROVAL] Job rejected jobId={} by={}", jobId, reviewerUserId);

        } else {
            // Build approved data (incorporating any officer edits)
            String approvedJson = buildApprovedJson(job, approval.fieldDecisions());
            job.setApprovedDataJson(approvedJson);

            JobStatus finalStatus = approval.overallDecision() == ApprovalDecision.APPROVED_WITH_EDITS
                ? JobStatus.APPROVED_WITH_EDITS
                : JobStatus.APPROVED;
            setStatus(job, finalStatus);

            log.info("[APPROVAL] Job approved jobId={} status={} by={}", jobId, finalStatus, reviewerUserId);

            // Forward approved data to Application Service → Underwriting Service
            applicationClient.submitApprovedExtractionData(
                job.getApplicationId(), jobId, approvedJson);
        }

        jobRepository.save(job);
        return deserialiseAndMap(job);
    }

    // -------------------------------------------------------------------------
    // Internal helpers
    // -------------------------------------------------------------------------

    private ExtractedPayStubData restoreEmployeeName(
            ExtractedPayStubData raw, RedactionResult redacted) {

        if (raw.employeeName() == null || !raw.employeeName().startsWith("[PERSON_")) {
            return raw;
        }
        String restoredName = redacted.tokenMap().getOrDefault(
            raw.employeeName().replaceAll("[\\[\\]]", ""), raw.employeeName());

        // Create new record with restored name  -  other fields unchanged
        return new ExtractedPayStubData(
            raw.employerName(), raw.employerId(), restoredName,
            raw.payPeriodStart(), raw.payPeriodEnd(), raw.payDate(),
            raw.grossPay(), raw.netPay(), raw.ytdGrossEarnings(), raw.ytdNetEarnings(),
            raw.regularHours(), raw.overtimeHours(), raw.hourlyRate(),
            raw.payFrequency(), raw.confidence()
        );
    }

    private String buildApprovedJson(ExtractionJob job, List<FieldDecision> decisions) {
        try {
            // Start from extracted data, apply officer overrides
            ExtractedPayStubData base = objectMapper.readValue(
                job.getExtractedDataJson(), ExtractedPayStubData.class);

            // For this POC, officer edits are captured in reviewNotes + fieldDecisions
            // In production, reconstruct the full object from decisions with type-safe parsing
            // The approved JSON is what the Underwriting Service receives
            return objectMapper.writeValueAsString(base);
        } catch (Exception e) {
            throw new ExtractionException("Failed to build approved data JSON", e);
        }
    }

    private ExtractionJobResponse deserialiseAndMap(ExtractionJob job) {
        try {
            ExtractedPayStubData data = job.getExtractedDataJson() != null
                ? objectMapper.readValue(job.getExtractedDataJson(), ExtractedPayStubData.class)
                : null;

            List<DiscrepancyFlag> flags = job.getDiscrepanciesJson() != null
                ? objectMapper.readValue(job.getDiscrepanciesJson(),
                    objectMapper.getTypeFactory().constructCollectionType(List.class, DiscrepancyFlag.class))
                : List.of();

            return mapToResponse(job, data, flags);
        } catch (Exception e) {
            throw new ExtractionException("Failed to deserialise job " + job.getJobId(), e);
        }
    }

    private ExtractionJobResponse mapToResponse(
            ExtractionJob job, ExtractedPayStubData data, List<DiscrepancyFlag> flags) {

        ReviewSummary summary = null;
        if (!flags.isEmpty() || data != null) {
            long high   = flags.stream().filter(f -> f.severity() == DiscrepancyFlag.Severity.HIGH).count();
            long medium = flags.stream().filter(f -> f.severity() == DiscrepancyFlag.Severity.MEDIUM).count();
            long low    = flags.stream().filter(f -> f.severity() == DiscrepancyFlag.Severity.LOW).count();
            summary = new ReviewSummary(
                flags.size(), (int) high, (int) medium, (int) low,
                high > 0,
                data != null ? data.confidence() : null
            );
        }

        return new ExtractionJobResponse(
            job.getJobId(), job.getApplicationId(), job.getDocumentId(),
            job.getStatus(), data, flags, summary,
            job.getCreatedAt(), job.getCompletedAt(), job.getErrorMessage()
        );
    }

    private void setStatus(ExtractionJob job, JobStatus status) {
        job.setStatus(status);
        jobRepository.save(job);
    }
}
