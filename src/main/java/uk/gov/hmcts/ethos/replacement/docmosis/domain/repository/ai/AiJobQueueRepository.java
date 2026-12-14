package uk.gov.hmcts.ethos.replacement.docmosis.domain.repository.ai;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.ai.AiJobQueueId;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.ai.AiJobQueueItem;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.ai.AiJobType;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

@Repository
public interface AiJobQueueRepository extends JpaRepository<AiJobQueueItem, AiJobQueueId> {

    @Modifying
    @Transactional
    @Query(value = "INSERT INTO public.ai_job_queue "
                   + "(case_reference, job_type, case_type_id, status, created_at, retry_count) "
                   + "VALUES (:caseReference, :jobType, :caseTypeId, 'PENDING', :createdAt, 0) "
                   + "ON CONFLICT (case_reference, job_type) DO NOTHING",
           nativeQuery = true)
    int enqueueIfAbsent(@Param("caseReference") Long caseReference,
                        @Param("jobType") String jobType,
                        @Param("caseTypeId") String caseTypeId,
                        @Param("createdAt") Instant createdAt);

    @Modifying
    @Transactional
    @Query(value = "INSERT INTO public.ai_job_queue "
                   + "(case_reference, job_type, case_type_id, status, created_at, retry_count) "
                   + "VALUES (:caseReference, :jobType, :caseTypeId, 'PENDING', :createdAt, 0) "
                   + "ON CONFLICT (case_reference, job_type) DO UPDATE SET "
                   + "case_type_id = EXCLUDED.case_type_id, "
                   + "status = 'PENDING', "
                   + "created_at = EXCLUDED.created_at, "
                   + "processed_at = NULL, "
                   + "retry_count = 0, "
                   + "error_message = NULL, "
                   + "locked_until = NULL, "
                   + "locked_by = NULL "
                   + "WHERE public.ai_job_queue.status IN ('COMPLETED', 'FAILED')",
           nativeQuery = true)
    int enqueueOrRequeueTerminal(@Param("caseReference") Long caseReference,
                                 @Param("jobType") String jobType,
                                 @Param("caseTypeId") String caseTypeId,
                                 @Param("createdAt") Instant createdAt);

    @Query("SELECT j FROM AiJobQueueItem j "
           + "WHERE j.jobType IN :jobTypes "
           + "AND ((j.status = "
           + "uk.gov.hmcts.ethos.replacement.docmosis.domain.messagequeue.QueueMessageStatus.PENDING "
           + "AND (j.lockedUntil IS NULL OR j.lockedUntil < :now)) "
           + "OR (j.status = "
           + "uk.gov.hmcts.ethos.replacement.docmosis.domain.messagequeue.QueueMessageStatus.PROCESSING "
           + "AND j.lockedUntil < :now)) "
           + "ORDER BY j.createdAt ASC")
    List<AiJobQueueItem> findClaimableJobs(@Param("jobTypes") Collection<AiJobType> jobTypes,
                                           @Param("now") Instant now,
                                           Pageable pageable);

    @Modifying
    @Transactional
    @Query("UPDATE AiJobQueueItem j "
           + "SET j.status = "
           + "uk.gov.hmcts.ethos.replacement.docmosis.domain.messagequeue.QueueMessageStatus.PROCESSING, "
           + "j.lockedBy = :lockedBy, "
           + "j.lockedUntil = :lockedUntil "
           + "WHERE j.caseReference = :caseReference "
           + "AND j.jobType = :jobType "
           + "AND ((j.status = "
           + "uk.gov.hmcts.ethos.replacement.docmosis.domain.messagequeue.QueueMessageStatus.PENDING "
           + "AND (j.lockedUntil IS NULL OR j.lockedUntil < :now)) "
           + "OR (j.status = "
           + "uk.gov.hmcts.ethos.replacement.docmosis.domain.messagequeue.QueueMessageStatus.PROCESSING "
           + "AND j.lockedUntil < :now))")
    int lockJob(@Param("caseReference") Long caseReference,
                @Param("jobType") AiJobType jobType,
                @Param("lockedBy") String lockedBy,
                @Param("lockedUntil") Instant lockedUntil,
                @Param("now") Instant now);

    @Modifying
    @Transactional
    @Query("UPDATE AiJobQueueItem j "
           + "SET j.status = "
           + "uk.gov.hmcts.ethos.replacement.docmosis.domain.messagequeue.QueueMessageStatus.PENDING, "
           + "j.lockedBy = NULL, "
           + "j.lockedUntil = NULL "
           + "WHERE j.caseReference = :caseReference "
           + "AND j.jobType = :jobType "
           + "AND j.lockedBy = :lockedBy "
           + "AND j.status = "
           + "uk.gov.hmcts.ethos.replacement.docmosis.domain.messagequeue.QueueMessageStatus.PROCESSING")
    int releaseLock(@Param("caseReference") Long caseReference,
                    @Param("jobType") AiJobType jobType,
                    @Param("lockedBy") String lockedBy);

    @Modifying
    @Transactional
    @Query("UPDATE AiJobQueueItem j "
           + "SET j.status = "
           + "uk.gov.hmcts.ethos.replacement.docmosis.domain.messagequeue.QueueMessageStatus.COMPLETED, "
           + "j.processedAt = :processedAt, "
           + "j.errorMessage = NULL, "
           + "j.lockedBy = NULL, "
           + "j.lockedUntil = NULL "
           + "WHERE j.caseReference = :caseReference "
           + "AND j.jobType = :jobType")
    void markAsCompleted(@Param("caseReference") Long caseReference,
                         @Param("jobType") AiJobType jobType,
                         @Param("processedAt") Instant processedAt);

    @Modifying
    @Transactional
    @Query("UPDATE AiJobQueueItem j "
           + "SET j.status = CASE "
           + "WHEN (j.retryCount + 1) >= :maxRetries "
           + "THEN uk.gov.hmcts.ethos.replacement.docmosis.domain.messagequeue.QueueMessageStatus.FAILED "
           + "ELSE uk.gov.hmcts.ethos.replacement.docmosis.domain.messagequeue.QueueMessageStatus.PENDING "
           + "END, "
           + "j.errorMessage = :errorMessage, "
           + "j.retryCount = j.retryCount + 1, "
           + "j.lockedBy = NULL, "
           + "j.lockedUntil = :nextRetryAt, "
           + "j.processedAt = :processedAt "
           + "WHERE j.caseReference = :caseReference "
           + "AND j.jobType = :jobType")
    int incrementRetryAndMarkFailureIfMax(@Param("caseReference") Long caseReference,
                                          @Param("jobType") AiJobType jobType,
                                          @Param("errorMessage") String errorMessage,
                                          @Param("maxRetries") int maxRetries,
                                          @Param("processedAt") Instant processedAt,
                                          @Param("nextRetryAt") Instant nextRetryAt);

    @Modifying
    @Transactional
    @Query("DELETE FROM AiJobQueueItem j "
           + "WHERE j.status IN ("
           + "uk.gov.hmcts.ethos.replacement.docmosis.domain.messagequeue.QueueMessageStatus.COMPLETED, "
           + "uk.gov.hmcts.ethos.replacement.docmosis.domain.messagequeue.QueueMessageStatus.FAILED) "
           + "AND j.processedAt < :cutoff")
    int deleteCompletedOrFailedBefore(@Param("cutoff") Instant cutoff);
}
