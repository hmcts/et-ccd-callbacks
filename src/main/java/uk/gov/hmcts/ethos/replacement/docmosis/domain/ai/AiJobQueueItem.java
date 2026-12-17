package uk.gov.hmcts.ethos.replacement.docmosis.domain.ai;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.messagequeue.QueueMessageStatus;

import java.time.Instant;

@Entity
@Table(name = "ai_job_queue")
@IdClass(AiJobQueueId.class)
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiJobQueueItem {

    @Id
    @Column(name = "case_reference", nullable = false)
    private Long caseReference;

    @Id
    @Enumerated(EnumType.STRING)
    @Column(name = "job_type", nullable = false, length = 100)
    private AiJobType jobType;

    @Column(name = "case_type_id", nullable = false, length = 100)
    private String caseTypeId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 50)
    @Builder.Default
    private QueueMessageStatus status = QueueMessageStatus.PENDING;

    @Column(name = "created_at", nullable = false)
    @Builder.Default
    private Instant createdAt = Instant.now();

    @Column(name = "processed_at")
    private Instant processedAt;

    @Column(name = "retry_count", nullable = false)
    @Builder.Default
    private Integer retryCount = 0;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "locked_until")
    private Instant lockedUntil;

    @Column(name = "locked_by")
    private String lockedBy;
}
