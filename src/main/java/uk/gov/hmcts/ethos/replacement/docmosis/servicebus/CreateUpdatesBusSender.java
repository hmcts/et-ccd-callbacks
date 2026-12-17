package uk.gov.hmcts.ethos.replacement.docmosis.servicebus;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import uk.gov.hmcts.ecm.common.helpers.CreateUpdatesHelper;
import uk.gov.hmcts.ecm.common.model.servicebus.CreateUpdatesDto;
import uk.gov.hmcts.ecm.common.model.servicebus.CreateUpdatesMsg;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.DataModelParent;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.messagequeue.CreateUpdatesQueueMessage;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.messagequeue.QueueMessageStatus;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.repository.messagequeue.CreateUpdatesQueueRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Sends create updates messages to database queue (replaces Azure Service Bus).
 */
@Slf4j
@Component
public class CreateUpdatesBusSender {

    private static final String ERROR_MESSAGE = "Failed to send the message to the queue";
    private final CreateUpdatesQueueRepository createUpdatesQueueRepository;
    private final ObjectMapper objectMapper;

    public CreateUpdatesBusSender(
        CreateUpdatesQueueRepository createUpdatesQueueRepository,
        ObjectMapper objectMapper
    ) {
        this.createUpdatesQueueRepository = createUpdatesQueueRepository;
        this.objectMapper = objectMapper;
    }

    /**
     * Enqueues a single pre-built {@link CreateUpdatesMsg} directly, bypassing the batch-splitting
     * logic in {@link #sendUpdatesToQueue}.  Use this when the caller has already constructed
     * the message (e.g. for multiple-creation triggers where one message is sent per claimant).
     *
     * @param msg    the message to enqueue
     * @param errors list to which any serialisation or persistence errors are appended
     */
    @Transactional
    public void sendSingleMessage(CreateUpdatesMsg msg, List<String> errors) {
        saveQueueMessage(msg.getMsgId(), msg, errors, false);
    }

    @Transactional
    public void sendUpdatesToQueue(CreateUpdatesDto createUpdatesDto, DataModelParent dataModelParent,
                                   List<String> errors, String updateSize) {
        log.info("Started sending messages to create-updates queue");

        List<CreateUpdatesMsg> createUpdatesMsgList =
                CreateUpdatesHelper.getCreateUpdatesMessagesCollection(
                        createUpdatesDto,
                        dataModelParent,
                        500,
                        updateSize);

        int successCount = 0;
        for (CreateUpdatesMsg msg : createUpdatesMsgList) {
            if (saveQueueMessage(UUID.randomUUID().toString(), msg, errors, false)) {
                successCount++;
            }
        }

        log.info(
                "Finished sending messages to create-updates queue. Successful: {}. Failures {}.",
                successCount,
                createUpdatesMsgList.size() - successCount
        );
    }

    public void sendUpdatesToQueueIdempotently(CreateUpdatesDto createUpdatesDto,
                                               DataModelParent dataModelParent,
                                               String idempotencyKeyPrefix,
                                               List<String> errors,
                                               String updateSize) {
        List<CreateUpdatesMsg> createUpdatesMsgList =
                CreateUpdatesHelper.getCreateUpdatesMessagesCollection(
                        createUpdatesDto,
                        dataModelParent,
                        500,
                        updateSize);

        for (int idx = 0; idx < createUpdatesMsgList.size(); idx++) {
            String messageId = idempotencyKeyPrefix + ":" + idx;
            if (createUpdatesQueueRepository.existsByMessageId(messageId)) {
                log.info("Queue message {} already exists; skipping duplicate enqueue", messageId);
                continue;
            }
            saveQueueMessage(messageId, createUpdatesMsgList.get(idx), errors, true);
        }
    }

    private boolean saveQueueMessage(String messageId, CreateUpdatesMsg msg,
                                     List<String> errors, boolean ignoreDuplicate) {
        try {
            String messageBody = objectMapper.writeValueAsString(msg);
            CreateUpdatesQueueMessage queueMessage = CreateUpdatesQueueMessage.builder()
                    .messageId(messageId)
                    .messageBody(messageBody)
                    .status(QueueMessageStatus.PENDING)
                    .createdAt(LocalDateTime.now())
                    .retryCount(0)
                    .build();
            createUpdatesQueueRepository.save(queueMessage);
            log.info("SENT message to create-updates queue -----> {}", messageId);
            return true;
        } catch (DataIntegrityViolationException ex) {
            if (ignoreDuplicate) {
                log.info("Queue message {} was concurrently enqueued; skipping duplicate", messageId);
                return true;
            }
            log.error("Error sending message {} to create-updates queue", messageId, ex);
            errors.add(ERROR_MESSAGE);
            return false;
        } catch (Exception ex) {
            log.error("Error sending message {} to create-updates queue", messageId, ex);
            errors.add(ERROR_MESSAGE);
            return false;
        }
    }

}
