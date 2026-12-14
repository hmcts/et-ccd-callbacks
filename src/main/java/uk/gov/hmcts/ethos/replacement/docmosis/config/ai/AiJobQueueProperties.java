package uk.gov.hmcts.ethos.replacement.docmosis.config.ai;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Data
@Configuration
@ConfigurationProperties(prefix = "ai.queue")
public class AiJobQueueProperties {

    private boolean enabled = true;
    private long pollIntervalMs = 5_000L;
    private int batchSize = 4;
    private int lockDurationMinutes = 10;
    private int maxRetries = 3;
    private int retryDelaySeconds = 60;
    private int retentionDays = 7;
    private long cleanupIntervalMs = 3_600_000L;
    private Executor executor = new Executor();

    @Data
    public static class Executor {
        private int corePoolSize = 4;
        private int maxPoolSize = 4;
        private int queueCapacity = 50;
        private int shutdownWaitSeconds = 30;
    }
}
