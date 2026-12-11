package uk.gov.hmcts.ethos.replacement.docmosis.config.ai;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AiVettingExecutorConfigTest {

    @Test
    void applicationTaskExecutor_configuresDefaultPool() {
        AiVettingExecutorConfig config = new AiVettingExecutorConfig();
        ThreadPoolTaskExecutor executor = config.applicationTaskExecutor();
        try {
            assertThat(executor.getCorePoolSize()).isEqualTo(8);
            assertThat(executor.getThreadNamePrefix()).isEqualTo("task-");
        } finally {
            executor.shutdown();
        }
    }

    @Test
    void aiVettingTaskExecutor_configuresBoundedPoolAndRegistersMetrics() {
        AiGatewayProperties properties = new AiGatewayProperties();
        properties.setExecutorCorePoolSize(2);
        properties.setExecutorMaxPoolSize(3);
        properties.setExecutorQueueCapacity(10);
        properties.setExecutorShutdownWaitSeconds(15);

        SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
        AiVettingExecutorConfig config = new AiVettingExecutorConfig();
        ThreadPoolTaskExecutor executor = config.aiVettingTaskExecutor(properties, meterRegistry);

        try {
            assertThat(executor.getCorePoolSize()).isEqualTo(2);
            assertThat(executor.getMaxPoolSize()).isEqualTo(3);
            assertThat(executor.getQueueCapacity()).isEqualTo(10);
            assertThat(executor.getThreadNamePrefix()).isEqualTo("ai-vetting-");

            assertThat(meterRegistry.find("et.ai.vetting.executor.active").gauge()).isNotNull();
            assertThat(meterRegistry.find("et.ai.vetting.executor.pool.size").gauge()).isNotNull();
            assertThat(meterRegistry.find("et.ai.vetting.executor.queued").gauge()).isNotNull();
            assertThat(meterRegistry.find("et.ai.vetting.executor.queue.capacity").gauge()).isNotNull();
            assertThat(meterRegistry.find("et.ai.vetting.executor.queue.capacity").gauge().value()).isEqualTo(10.0);
        } finally {
            executor.shutdown();
        }
    }

    @Test
    void aiVettingTaskExecutor_rejectsWhenQueueFull() throws InterruptedException {
        AiGatewayProperties properties = new AiGatewayProperties();
        properties.setExecutorCorePoolSize(1);
        properties.setExecutorMaxPoolSize(1);
        properties.setExecutorQueueCapacity(0);

        AiVettingExecutorConfig config = new AiVettingExecutorConfig();
        ThreadPoolTaskExecutor executor = config.aiVettingTaskExecutor(properties, null);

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
