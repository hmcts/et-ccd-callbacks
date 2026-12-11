package uk.gov.hmcts.ethos.replacement.docmosis.config.ai;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Data
@Configuration
@ConfigurationProperties(prefix = "ai.gateway")
public class AiGatewayProperties {

    private boolean enabled;
    private String baseUrl;
    private String apiVersion = "2024-10-21";
    private String model = "gpt-6.2-sol";
    private String gatewayClientId;
    private String subscriptionKey;
    private Double temperature;
    private String reasoningEffort;
    private int connectTimeoutMs = 10_000;
    private int readTimeoutMs = 90_000;
    private int maxRetries = 2;
    private int maxAttachmentBytes = 15 * 1024 * 1024;
    private long maxTotalAttachmentBytes = 25L * 1024 * 1024;
    private int maxAttachmentCount = 10;
    private int maxExtractedCharsPerDocument = 60_000;
    private int executorCorePoolSize = 4;
    private int executorMaxPoolSize = 4;
    private int executorQueueCapacity = 50;
    private int executorShutdownWaitSeconds = 30;
    private boolean queueEnabled = true;
    private long queuePollIntervalMs = 5_000L;
    private int queueBatchSize = 4;
    private int queueLockDurationMinutes = 10;
    private int queueMaxRetries = 3;
    private int queueRetryDelaySeconds = 60;
    private int queueRetentionDays = 7;
    private long cleanupIntervalMs = 3_600_000L;
}
