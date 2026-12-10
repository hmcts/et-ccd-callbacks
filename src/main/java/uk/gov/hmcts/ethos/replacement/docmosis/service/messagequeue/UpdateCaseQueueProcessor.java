package uk.gov.hmcts.ethos.replacement.docmosis.service.messagequeue;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpStatusCodeException;
import uk.gov.hmcts.ecm.common.model.servicebus.UpdateCaseMsg;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.messagequeue.QueueMessageStatus;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.messagequeue.UpdateCaseQueueMessage;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.repository.messagequeue.UpdateCaseQueueRepository;
import uk.gov.hmcts.ethos.replacement.docmosis.helpers.MultipleFailureNoteHelper;
import uk.gov.hmcts.ethos.replacement.docmosis.service.messagehandler.UpdateManagementService;

import java.io.IOException;
import java.net.InetAddress;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Processes messages from the update_case_queue table.
 * Replaces UpdateCaseBusReceiverTask from et-message-handler.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UpdateCaseQueueProcessor {

    private static final int MAX_RETRIES = 10;
    private static final int LOCK_DURATION_MINUTES = 5;

    private final UpdateCaseQueueRepository updateCaseQueueRepository;
    private final ObjectMapper objectMapper;
    private final UpdateManagementService updateManagementService;
    private final ObjectProvider<UpdateCaseQueueProcessor> selfProvider;

    @Value("${queue.update-case.batch-size:10}")
    private int batchSize;

    @Value("${queue.update-case.threads:15}")
    private int threadCount;

    private ExecutorService executor;
    private String processorId;

    public void init() {
        if (executor == null) {
            executor = Executors.newFixedThreadPool(threadCount);
            try {
                processorId = InetAddress.getLocalHost().getHostName() + "-" + UUID.randomUUID();
            } catch (Exception e) {
                processorId = "processor-" + UUID.randomUUID();
            }
        }
    }

    @Scheduled(fixedDelayString = "${queue.update-case.poll-interval:1000}")
    public void processPendingMessages() {
        init();
        
        List<UpdateCaseQueueMessage> messages = updateCaseQueueRepository.findPendingMessages(
                LocalDateTime.now(),
                PageRequest.of(0, batchSize)
        );

        if (messages.isEmpty()) {
            return;
        }

        log.info("Found {} pending update-case messages to process", messages.size());

        // Use self-proxy to ensure @Transactional works
        UpdateCaseQueueProcessor self = selfProvider.getObject();
        messages.forEach(message -> executor.submit(() -> self.processMessage(message)));
    }

    @Transactional
    public void processMessage(UpdateCaseQueueMessage queueMessage) {
        // Try to lock the message
        int locked = updateCaseQueueRepository.lockMessage(
                queueMessage.getMessageId(),
                processorId,
                LocalDateTime.now().plusMinutes(LOCK_DURATION_MINUTES),
                LocalDateTime.now()
        );

        if (locked == 0) {
            log.debug("Message {} already locked by another processor", queueMessage.getMessageId());
            return;
        }

        try {
            UpdateCaseMsg updateCaseMsg = objectMapper.readValue(
                    queueMessage.getMessageBody(),
                    UpdateCaseMsg.class
            );

            log.info("RECEIVED 'Update Case' ------> ethosCaseRef {} - multipleRef {} - multipleRefLinkMarkUp {}",
                    updateCaseMsg.getEthosCaseReference(),
                    updateCaseMsg.getMultipleRef(),
                    updateCaseMsg.getMultipleReferenceLinkMarkUp());

            handleUpdateCaseMessage(queueMessage, updateCaseMsg);
        } catch (Exception e) {
            selfProvider.getObject().handleError(queueMessage, e);
        }
    }

    private void handleUpdateCaseMessage(UpdateCaseQueueMessage queueMessage, UpdateCaseMsg updateCaseMsg) {
        try {
            updateManagementService.updateLogic(updateCaseMsg);

            // Mark as completed
            updateCaseQueueRepository.markAsCompleted(
                    queueMessage.getMessageId(),
                    LocalDateTime.now()
            );

            log.info("COMPLETED RECEIVED 'Update Case' ----> message with ID {}", queueMessage.getMessageId());

        } catch (IOException | javax.naming.NameNotFoundException e) {
            // Unrecoverable error - mark as failed immediately
            log.error("Unrecoverable error occurred when handling 'Update Case' message with ID {}",
                    queueMessage.getMessageId(), e);
            selfProvider.getObject().handleUnrecoverableError(queueMessage, updateCaseMsg, e);
        } catch (InterruptedException interruptedException) {
            Thread.currentThread().interrupt();
        } catch (Exception exception) {
            // Potentially recoverable error - allow retries
            log.error("Potentially recoverable error occurred when handling 'Update Case' message with ID {}",
                    queueMessage.getMessageId(), exception);
            throw exception; // Will trigger retry logic in handleError
        }
    }

    @Transactional
    protected void handleError(UpdateCaseQueueMessage queueMessage, Exception exception) {
        String safeError = sanitizeQueueError(exception);
        logSafeProcessingError(queueMessage.getMessageId(), safeError, exception);

        if (isNonRetryableClientError(exception)) {
            updateCaseQueueRepository.markAsFailed(
                    queueMessage.getMessageId(),
                    safeError,
                    queueMessage.getRetryCount() + 1,
                    QueueMessageStatus.FAILED,
                    LocalDateTime.now()
            );
            handleNonRetryableFailureIfTracked(queueMessage, exception);
            return;
        }

        int newRetryCount = queueMessage.getRetryCount() + 1;
        boolean isLastRetry = newRetryCount >= MAX_RETRIES;

        QueueMessageStatus newStatus = isLastRetry
                ? QueueMessageStatus.FAILED
                : QueueMessageStatus.PENDING;
        LocalDateTime processedAt = isLastRetry ? LocalDateTime.now() : null;

        updateCaseQueueRepository.markAsFailed(
                queueMessage.getMessageId(),
                safeError,
                newRetryCount,
                newStatus,
                processedAt
        );

        // If last retry, check if processing should finish
        if (isLastRetry) {
            log.info("RECOVERABLE FAILURE: Last retry checking if finished for message {}",
                    queueMessage.getMessageId());
            try {
                UpdateCaseMsg updateCaseMsg = objectMapper.readValue(
                        queueMessage.getMessageBody(),
                        UpdateCaseMsg.class
                );
                if (updateCaseMsg != null) {
                    checkIfFinishWhenError(updateCaseMsg, exception);
                }
            } catch (Exception ex) {
                log.error("Error checking if finished after max retries for message {}",
                        queueMessage.getMessageId(), ex);
            }
        }
    }

    @Transactional
    protected void handleUnrecoverableError(UpdateCaseQueueMessage queueMessage,
                                           UpdateCaseMsg updateCaseMsg,
                                           Exception exception) {
        log.info("UNRECOVERABLE FAILURE: Check if finished for message {}", queueMessage.getMessageId());

        // Mark as failed immediately (no retries for unrecoverable errors)
        updateCaseQueueRepository.markAsFailed(
                queueMessage.getMessageId(),
                sanitizeQueueError(exception),
                queueMessage.getRetryCount() + 1,
                QueueMessageStatus.FAILED,
                LocalDateTime.now()
        );

        checkIfFinishWhenError(updateCaseMsg, exception);
    }

    private void handleNonRetryableFailureIfTracked(UpdateCaseQueueMessage queueMessage, Exception exception) {
        try {
            UpdateCaseMsg updateCaseMsg = objectMapper.readValue(
                    queueMessage.getMessageBody(),
                    UpdateCaseMsg.class
            );
            if (updateCaseMsg != null
                    && MultipleFailureNoteHelper.tracksFailureInMultipleNote(updateCaseMsg.getDataModelParent())) {
                checkIfFinishWhenError(updateCaseMsg, exception);
            }
        } catch (Exception ex) {
            log.error("Error recording non-retryable failure for message {}", queueMessage.getMessageId(), ex);
        }
    }

    private String sanitizeQueueError(Exception exception) {
        if (exception == null) {
            return "Unknown error";
        }
        if (exception instanceof HttpStatusCodeException httpException) {
            return exception.getClass().getSimpleName() + " (" + httpException.getStatusCode().value() + ")";
        }
        return exception.getClass().getSimpleName();
    }

    private void logSafeProcessingError(String messageId, String safeError, Exception exception) {
        if (exception instanceof HttpStatusCodeException) {
            IllegalStateException sanitizedTrace = new IllegalStateException(safeError);
            sanitizedTrace.setStackTrace(exception.getStackTrace());
            log.error("Error processing update-case message {}: {}", messageId, safeError, sanitizedTrace);
        } else {
            log.error("Error processing update-case message {}: {}", messageId, safeError, exception);
        }
    }

    private boolean isNonRetryableClientError(Exception ex) {
        return ex instanceof HttpClientErrorException httpException
                && (httpException.getStatusCode().value() == 422
                    || httpException.getStatusCode().value() == 400);
    }

    private void checkIfFinishWhenError(UpdateCaseMsg updateCaseMsg, Exception exception) {
        try {
            log.info("Adding unrecoverable error to database for case {}", updateCaseMsg.getEthosCaseReference());
            if (MultipleFailureNoteHelper.tracksFailureInMultipleNote(updateCaseMsg.getDataModelParent())) {
                updateManagementService.addUnrecoverableErrorToDatabase(updateCaseMsg, exception);
            } else {
                updateManagementService.addUnrecoverableErrorToDatabase(updateCaseMsg);
            }

            log.info("Checking if finished for multiple {}", updateCaseMsg.getMultipleRef());
            updateManagementService.checkIfFinish(updateCaseMsg);
        } catch (InterruptedException interruptedException) {
            log.error("Thread interrupted while checking if finished", interruptedException);
            Thread.currentThread().interrupt();
        } catch (Exception exceptionInCheck) {
            log.error("Error in checkIfFinishWhenError for multiple {}",
                    updateCaseMsg.getMultipleRef(), exceptionInCheck);
        }
    }
}
