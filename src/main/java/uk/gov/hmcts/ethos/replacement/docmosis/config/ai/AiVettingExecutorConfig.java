package uk.gov.hmcts.ethos.replacement.docmosis.config.ai;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

@Configuration
public class AiVettingExecutorConfig {

    public static final String AI_VETTING_TASK_EXECUTOR = "aiVettingTaskExecutor";
    public static final String APPLICATION_TASK_EXECUTOR = "applicationTaskExecutor";
    private static final int DEFAULT_APPLICATION_CORE_POOL_SIZE = 8;

    /**
     * Retains Spring Boot's default {@code applicationTaskExecutor} bean, which
     * {@code TaskExecutionAutoConfiguration} backs off from creating once any custom
     * {@link java.util.concurrent.Executor} bean (such as {@link #aiVettingTaskExecutor}) is registered.
     */
    @Primary
    @Bean(name = APPLICATION_TASK_EXECUTOR)
    public ThreadPoolTaskExecutor applicationTaskExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(DEFAULT_APPLICATION_CORE_POOL_SIZE);
        executor.setThreadNamePrefix("task-");
        executor.initialize();
        return executor;
    }

    @Bean(name = AI_VETTING_TASK_EXECUTOR)
    public ThreadPoolTaskExecutor aiVettingTaskExecutor(
            AiGatewayProperties properties,
            @Autowired(required = false) MeterRegistry meterRegistry) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(Math.max(1, properties.getExecutorCorePoolSize()));
        executor.setMaxPoolSize(Math.max(executor.getCorePoolSize(), properties.getExecutorMaxPoolSize()));
        executor.setQueueCapacity(Math.max(0, properties.getExecutorQueueCapacity()));
        executor.setThreadNamePrefix("ai-vetting-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(Math.max(0, properties.getExecutorShutdownWaitSeconds()));
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.initialize();

        if (meterRegistry != null) {
            Gauge.builder("et.ai.vetting.executor.active", executor, ThreadPoolTaskExecutor::getActiveCount)
                    .description("Number of active AI ET1 vetting worker threads")
                    .register(meterRegistry);
            Gauge.builder("et.ai.vetting.executor.pool.size", executor, ThreadPoolTaskExecutor::getPoolSize)
                    .description("Current pool size of the AI ET1 vetting executor")
                    .register(meterRegistry);
            Gauge.builder("et.ai.vetting.executor.queued", executor, ThreadPoolTaskExecutor::getQueueSize)
                    .description("Number of queued AI ET1 vetting tasks")
                    .register(meterRegistry);
            Gauge.builder("et.ai.vetting.executor.queue.capacity", executor, ThreadPoolTaskExecutor::getQueueCapacity)
                    .description("Configured queue capacity of the AI ET1 vetting executor")
                    .register(meterRegistry);
        }
        return executor;
    }
}
