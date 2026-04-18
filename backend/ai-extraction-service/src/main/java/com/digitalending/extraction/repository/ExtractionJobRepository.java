package com.digitalending.extraction.repository;

import com.digitalending.extraction.entity.ExtractionJob;
import com.digitalending.extraction.model.ExtractionJobResponse.JobStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ExtractionJobRepository extends JpaRepository<ExtractionJob, String> {

    List<ExtractionJob> findByApplicationIdOrderByCreatedAtDesc(String applicationId);

    Optional<ExtractionJob> findByJobIdAndApplicationId(String jobId, String applicationId);

    List<ExtractionJob> findByStatusIn(List<JobStatus> statuses);

    @Query("SELECT e FROM ExtractionJob e WHERE e.applicationId = :applicationId AND e.status = 'PENDING_REVIEW'")
    List<ExtractionJob> findPendingReviewByApplication(@Param("applicationId") String applicationId);

    /** Count extractions currently awaiting review  -  used for pipeline dashboard metrics. */
    long countByStatus(JobStatus status);

    @Query("SELECT COUNT(e) > 0 FROM ExtractionJob e WHERE e.documentId = :documentId AND e.status NOT IN ('FAILED', 'REJECTED')")
    boolean existsActiveJobForDocument(@Param("documentId") String documentId);
}
