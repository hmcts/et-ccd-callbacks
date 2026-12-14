package uk.gov.hmcts.ethos.replacement.docmosis.config.ai;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AiExecutorConfigTest {

    @Test
    void applicationTaskExecutor_configuresDefaultPool() {
        AiExecutorConfig config = new AiExecutorConfig();
        ThreadPoolTaskExecutor executor = config.applicationTaskExecutor();
        try {
            assertThat(executor.getCorePoolSize()).isEqualTo(8);
            assertThat(executor.getThreadNamePrefix()).isEqualTo("task-");
        } finally {
            executor.shutdown();
        }
    }

    @Test
    void aiJobTaskExecutor_configuresBoundedPoolAndRegistersMetrics() {
        AiJobQueueProperties queueProperties = new AiJobQueueProperties();
        queueProperties.getExecutor().setCorePoolSize(2);
        queueProperties.getExecutor().setMaxPoolSize(3);
        queueProperties.getExecutor().setQueueCapacity(10);
        queueProperties.getExecutor().setShutdownWaitSeconds(15);

        SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
        AiExecutorConfig config = new AiExecutorConfig();
        ThreadPoolTaskExecutor executor = config.aiJobTaskExecutor(queueProperties, meterRegistry);

        try {
            assertThat(executor.getCorePoolSize()).isEqualTo(2);
            assertThat(executor.getMaxPoolSize()).isEqualTo(3);
            assertThat(executor.getQueueCapacity()).isEqualTo(10);
            assertThat(executor.getThreadNamePrefix()).isEqualTo("ai-job-");

            assertThat(meterRegistry.find("et.ai.executor.active").gauge()).isNotNull();
            assertThat(meterRegistry.find("et.ai.executor.pool.size").gauge()).isNotNull();
            assertThat(meterRegistry.find("et.ai.executor.queued").gauge()).isNotNull();
            assertThat(meterRegistry.find("et.ai.executor.queue.capacity").gauge()).isNotNull();
            assertThat(meterRegistry.find("et.ai.executor.queue.capacity").gauge().value()).isEqualTo(10.0);
        } finally {
            executor.shutdown();
        }
    }

    @Test
    void aiJobTaskExecutor_rejectsWhenQueueFull() throws InterruptedException {
        AiJobQueueProperties queueProperties = new AiJobQueueProperties();
        queueProperties.getExecutor().setCorePoolSize(1);
        queueProperties.getExecutor().setMaxPoolSize(1);
        queueProperties.getExecutor().setQueueCapacity(0);

        AiExecutorConfig config = new AiExecutorConfig();
        ThreadPoolTaskExecutor executor = config.aiJobTaskExecutor(queueProperties, null);

        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try {
            executor.execute(() -> {
                started.countDown();
                try {
                    release.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
            });
            assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

            assertThatThrownBy(() -> executor.execute(() -> {
            })).isInstanceOf(TaskRejectedException.class);
        } finally {
            release.countDown();
            executor.shutdown();
        }
    }
}
