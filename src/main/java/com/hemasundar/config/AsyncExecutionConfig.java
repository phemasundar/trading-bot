package com.hemasundar.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.core.task.SimpleAsyncTaskExecutor;

/**
 * Configures Spring's managed virtual-thread {@link AsyncTaskExecutor} with graceful shutdown
 * wait for asynchronous strategy, screener, and earnings-refresh execution tasks.
 */
@Configuration
public class AsyncExecutionConfig {

    private static final long TASK_TERMINATION_TIMEOUT_MS = 30_000L;

    /**
     * Provides the primary virtual-thread executor used by background execution endpoints.
     *
     * @return configured virtual-thread {@link AsyncTaskExecutor}
     */
    @Bean(name = "applicationTaskExecutor")
    @Primary
    public AsyncTaskExecutor applicationTaskExecutor() {
        SimpleAsyncTaskExecutor executor = new SimpleAsyncTaskExecutor("trading-exec-");
        executor.setVirtualThreads(true);
        executor.setTaskTerminationTimeout(TASK_TERMINATION_TIMEOUT_MS);
        return executor;
    }
}
